package eightbitlab.com.blurview

import android.content.Context
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import androidx.annotation.ColorInt

class SystemBlurView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : BlurView(context, attrs, defStyleAttr) {

    fun setupAdaptiveBlur(
        target: BlurTarget,
        radiusPx: Float,
        @ColorInt overlayColor: Int,
        scaleFactor: Float = 0.5f
    ): Boolean {
        require(radiusPx.isFinite() && radiusPx > 0f) {
            "Blur radius must be finite and greater than zero"
        }
        require(scaleFactor.isFinite() && scaleFactor > 0f) {
            "Scale factor must be finite and greater than zero"
        }

        if (isSystemBackdropBlurSupported()) {
            setBackgroundColor(overlayColor)
            setBackdropRenderEffect(
                RenderEffect.createBlurEffect(
                    radiusPx,
                    radiusPx,
                    Shader.TileMode.MIRROR
                )
            )
            setBlurEnabled(false)
            setBlurAutoUpdate(false)
            return true
        }
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        setupWith(target, scaleFactor, false)
            .setBlurRadius(radiusPx)
            .setOverlayColor(overlayColor)
            .setBlurAutoUpdate(true)
        return false
    }

    private fun isSystemBackdropBlurSupported(): Boolean =
            Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2
}
