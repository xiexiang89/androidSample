package com.matt.blurTab

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import kotlin.math.ceil

class BlurTabContainerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private class BlurRegion {
        var height = 0
        var overlayDrawable: Drawable? = null
        var enabled = false

        fun visibleHeight(containerHeight: Int): Int {
            return if (enabled) height.coerceIn(0, containerHeight) else 0
        }
    }

    private val topRegion = BlurRegion()
    private val bottomRegion = BlurRegion()
    private val renderBackend = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Api31BlurRenderer(DEFAULT_BLUR_RADIUS_PX)
    } else {
        null
    }

    private var blurRadiusPx = DEFAULT_BLUR_RADIUS_PX
    private var nativeBackdropEnabled = false

    /**
     * Enables the platform backdrop path. The target views must be drawn after
     * this container in the same window so the platform can blur their backdrop.
     */
    fun setNativeBackdropEnabled(enabled: Boolean) {
        if (nativeBackdropEnabled == enabled) return
        nativeBackdropEnabled = enabled
        invalidate()
    }

    fun setupTopBlur(height: Int, overlayDrawable: Drawable? = null) {
        setupRegion(topRegion, height, overlayDrawable)
    }

    fun setupBottomBlur(height: Int, overlayDrawable: Drawable? = null) {
        setupRegion(bottomRegion, height, overlayDrawable)
    }

    fun setTopBlurHeight(height: Int) {
        setRegionHeight(topRegion, height)
    }

    fun setBottomBlurHeight(height: Int) {
        setRegionHeight(bottomRegion, height)
    }

    fun setBlurRadius(radius: Float) {
        require(radius.isFinite()) { "Blur radius must be finite" }
        val newRadius = radius.coerceAtLeast(MIN_BLUR_RADIUS_PX)
        if (blurRadiusPx == newRadius) return

        blurRadiusPx = newRadius
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            renderBackend?.setBlurRadius(newRadius)
        }
        invalidate()
    }

    fun setTopBlurEnabled(enabled: Boolean) {
        setRegionEnabled(topRegion, enabled)
    }

    fun setBottomBlurEnabled(enabled: Boolean) {
        setRegionEnabled(bottomRegion, enabled)
    }

    fun setTopOverlayDrawable(drawable: Drawable?) {
        replaceOverlay(topRegion, drawable)
    }

    fun setBottomOverlayDrawable(drawable: Drawable?) {
        replaceOverlay(bottomRegion, drawable)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (nativeBackdropEnabled) {
            super.dispatchDraw(canvas)
            return
        }

        val topBottom = topRegion.visibleHeight(height)
        val bottomTop = height - bottomRegion.visibleHeight(height)
        val nonOverlappingTopBottom = topBottom.coerceAtMost(bottomTop)
        val hasTopRegion = nonOverlappingTopBottom > 0
        val hasBottomRegion = bottomTop < height

        if (!hasTopRegion && !hasBottomRegion) {
            super.dispatchDraw(canvas)
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !canvas.isHardwareAccelerated || width <= 0 || height <= 0
        ) {
            super.dispatchDraw(canvas)
            drawOverlay(canvas, topRegion, 0, nonOverlappingTopBottom)
            drawOverlay(canvas, bottomRegion, bottomTop.coerceAtLeast(0), height)
            return
        }

        val backend = renderBackend ?: run {
            super.dispatchDraw(canvas)
            return
        }

        val recordingCanvas = backend.beginContentRecording(width, height)
        try {
            super.dispatchDraw(recordingCanvas)
        } finally {
            backend.endContentRecording()
        }

        if (nonOverlappingTopBottom < bottomTop) {
            canvas.withClip(0, nonOverlappingTopBottom, width, bottomTop) {
                backend.drawUnblurredContent(this)
            }
        }
        if (hasTopRegion) {
            backend.drawBlurredRegion(canvas, height, 0, nonOverlappingTopBottom, true)
            drawOverlay(canvas, topRegion, 0, nonOverlappingTopBottom)
        }

        if (hasBottomRegion) {
            backend.drawBlurredRegion(canvas, height, bottomTop.coerceAtLeast(0), height, false)
            drawOverlay(canvas, bottomRegion, bottomTop.coerceAtLeast(0), height)
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        updateDrawableState(topRegion.overlayDrawable)
        updateDrawableState(bottomRegion.overlayDrawable)
    }

    override fun jumpDrawablesToCurrentState() {
        super.jumpDrawablesToCurrentState()
        topRegion.overlayDrawable?.jumpToCurrentState()
        bottomRegion.overlayDrawable?.jumpToCurrentState()
    }

    override fun drawableHotspotChanged(x: Float, y: Float) {
        super.drawableHotspotChanged(x, y)
        topRegion.overlayDrawable?.setHotspot(x, y)
        bottomRegion.overlayDrawable?.setHotspot(x, y)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        topRegion.overlayDrawable?.callback = this
        bottomRegion.overlayDrawable?.callback = this
    }

    override fun onDetachedFromWindow() {
        topRegion.overlayDrawable?.callback = null
        bottomRegion.overlayDrawable?.callback = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            renderBackend?.discardDisplayLists()
        }
        super.onDetachedFromWindow()
    }

    override fun verifyDrawable(who: Drawable): Boolean {
        return who === topRegion.overlayDrawable ||
            who === bottomRegion.overlayDrawable ||
            super.verifyDrawable(who)
    }

    private fun setupRegion(region: BlurRegion, height: Int, drawable: Drawable?) {
        val newHeight = height.coerceAtLeast(0)
        val newEnabled = newHeight > 0
        val changed = region.height != newHeight ||
            region.overlayDrawable !== drawable ||
            region.enabled != newEnabled

        region.height = newHeight
        region.enabled = newEnabled
        replaceOverlay(region, drawable, invalidateView = false)
        if (changed) invalidate()
    }

    private fun setRegionHeight(region: BlurRegion, height: Int) {
        val newHeight = height.coerceAtLeast(0)
        if (region.height == newHeight) return
        region.height = newHeight
        invalidate()
    }

    private fun setRegionEnabled(region: BlurRegion, enabled: Boolean) {
        if (region.enabled == enabled) return
        region.enabled = enabled
        invalidate()
    }

    private fun replaceOverlay(region: BlurRegion, drawable: Drawable?, invalidateView: Boolean = true) {
        val oldDrawable = region.overlayDrawable
        if (oldDrawable === drawable) return

        oldDrawable?.callback = null
        region.overlayDrawable = drawable
        drawable?.callback = this
        updateDrawableState(drawable)
        if (invalidateView) invalidate()
    }

    private fun updateDrawableState(drawable: Drawable?) {
        if (drawable?.isStateful == true) drawable.state = drawableState
    }

    private fun drawOverlay(canvas: Canvas, region: BlurRegion, regionTop: Int, regionBottom: Int) {
        val drawable = region.overlayDrawable ?: return
        if (regionTop >= regionBottom) return

        val regionHeight = regionBottom - regionTop
        if (drawable.bounds.width() != width || drawable.bounds.height() != regionHeight) {
            drawable.setBounds(0, 0, width, regionHeight)
        }
        canvas.withTranslation(0f, regionTop.toFloat()) { drawable.draw(this) }
    }

    private inline fun Canvas.withClip(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        block: Canvas.() -> Unit
    ) {
        val saveCount = save()
        try {
            clipRect(left, top, right, bottom)
            block()
        } finally {
            restoreToCount(saveCount)
        }
    }

    private inline fun Canvas.withTranslation(dx: Float, dy: Float, block: Canvas.() -> Unit) {
        val saveCount = save()
        try {
            translate(dx, dy)
            block()
        } finally {
            restoreToCount(saveCount)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private class Api31BlurRenderer(initialBlurRadius: Float) {
        private val contentNode = RenderNode("BlurTabContent")
        private val topBlurNode = RenderNode("BlurTabTop")
        private val bottomBlurNode = RenderNode("BlurTabBottom")

        private var blurRadiusPx = initialBlurRadius
        private var backdropEffect: RenderEffect? = null

        fun setBlurRadius(radius: Float) {
            if (blurRadiusPx == radius) return
            blurRadiusPx = radius
            backdropEffect = null
        }

        fun beginContentRecording(width: Int, height: Int): Canvas {
            contentNode.setPosition(0, 0, width, height)
            return contentNode.beginRecording()
        }

        fun endContentRecording() {
            contentNode.endRecording()
        }

        fun drawUnblurredContent(canvas: Canvas) {
            canvas.drawRenderNode(contentNode)
        }

        fun drawBlurredRegion(
            canvas: Canvas,
            containerHeight: Int,
            regionTop: Int,
            regionBottom: Int,
            isTopRegion: Boolean
        ) {
            if (regionTop >= regionBottom) return

            val samplePadding = ceil(blurRadiusPx * BLUR_SAMPLE_RADIUS_MULTIPLIER).toInt()
            val sampleTop = (regionTop - samplePadding).coerceAtLeast(0)
            val sampleBottom = (regionBottom + samplePadding).coerceAtMost(containerHeight)
            val sampleHeight = sampleBottom - sampleTop
            val blurNode = if (isTopRegion) topBlurNode else bottomBlurNode

            blurNode.setPosition(0, 0, contentNode.width, sampleHeight)
            blurNode.setRenderEffect(getBackdropEffect())
            val recordingCanvas = blurNode.beginRecording()
            recordingCanvas.translate(0f, -sampleTop.toFloat())
            recordingCanvas.drawRenderNode(contentNode)
            blurNode.endRecording()

            val saveCount = canvas.save()
            try {
                canvas.clipRect(0, regionTop, contentNode.width, regionBottom)
                canvas.translate(0f, sampleTop.toFloat())
                canvas.drawRenderNode(blurNode)
            } finally {
                canvas.restoreToCount(saveCount)
            }
        }

        fun discardDisplayLists() {
            contentNode.discardDisplayList()
            topBlurNode.discardDisplayList()
            bottomBlurNode.discardDisplayList()
        }

        /**
         * Plain blur only. The translucent overlay drawable supplies the tint;
         * avoiding a chained color filter keeps API 31–36 devices from
         * rendering a washed-out or blank glass surface.
         */
        private fun getBackdropEffect(): RenderEffect {
            // The custom path uses the same plain blur + translucent tint as the
            // native path. Keep this effect chain free of color filters: some
            // devices ignore a chained ColorFilter and render a washed-out or
            // blank glass surface.
            return backdropEffect ?: RenderEffect.createBlurEffect(
                blurRadiusPx,
                blurRadiusPx,
                Shader.TileMode.MIRROR
            ).also { backdropEffect = it }
        }

    }

    companion object {
        private const val DEFAULT_BLUR_RADIUS_PX = 16f
        private const val MIN_BLUR_RADIUS_PX = 0.1f
        private const val BLUR_SAMPLE_RADIUS_MULTIPLIER = 2f
        // COLMO: native backdrop 色晕（37.2+ 走这条路径）
        private const val NATIVE_BLUR_RADIUS_SCALE = 1.2f
        private const val NATIVE_SATURATION = 1.35f
        private const val NATIVE_LIFT = 24f

        /**
         * Native backdrop effects were added in Android 17 QPR2 (37.2), not
         * in the Android 17.0 API. Use SDK_INT_FULL for this minor release.
         */
        @JvmStatic
        val isNativeBackdropBlurSupported: Boolean
            get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
                // SDK_INT_FULL was added in API 36 and distinguishes Android
                // 17.0 from the 37.2 minor release.
                Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2
            } else {
                false
            }

        @JvmStatic
        @SuppressLint("NewApi")
        fun applyNativeBackdropBlur(view: View, radiusPx: Float): Boolean {
            if (!isNativeBackdropBlurSupported) return false
            require(radiusPx.isFinite() && radiusPx > 0f) {
                "Backdrop blur radius must be finite and greater than zero"
            }
            val radius = radiusPx * NATIVE_BLUR_RADIUS_SCALE
            val blur = RenderEffect.createBlurEffect(
                radius,
                radius,
                Shader.TileMode.MIRROR
            )
            // COLMO: native 路径会跳过自定义色晕层，先在 backdrop 上做
            // 饱和度/提亮，再叠半透明 drawable。
            val boost = RenderEffect.createColorFilterEffect(
                ColorMatrixColorFilter(createNativeBackdropMatrix())
            )
            view.setBackdropRenderEffect(RenderEffect.createChainEffect(boost, blur))
            return true
        }

        private fun createNativeBackdropMatrix(): ColorMatrix {
            val saturation = NATIVE_SATURATION
            val inverseSaturation = 1f - saturation
            val r = 0.213f * inverseSaturation
            val g = 0.715f * inverseSaturation
            val b = 0.072f * inverseSaturation
            val lift = NATIVE_LIFT

            return ColorMatrix(
                floatArrayOf(
                    r + saturation, g, b, 0f, lift,
                    r, g + saturation, b, 0f, lift,
                    r, g, b + saturation, 0f, lift,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }
    }
}
