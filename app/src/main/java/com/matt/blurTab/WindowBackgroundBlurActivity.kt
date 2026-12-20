package com.matt.blurTab

import android.os.Build
import android.os.Bundle
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewRootImpl
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.updatePadding
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import org.lsposed.hiddenapibypass.HiddenApiBypass

class WindowBackgroundBlurActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_window_background_blur)

        val root = findViewById<View>(R.id.window_blur_root)
        val blurPanel = findViewById<View>(R.id.window_blur_panel)
        findViewById<View>(R.id.window_blur_back).setOnClickListener { finish() }
        val status = findViewById<TextView>(R.id.window_blur_status)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(top = bars.top, bottom = bars.bottom)
            insets
        }
        blurPanel.doOnLayout {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                status.setText(R.string.window_blur_status_unsupported)
                return@doOnLayout
            }

            try {
                blurPanel.background = createBackgroundBlurDrawable(blurPanel)
                status.setText(R.string.window_blur_status_supported)
            } catch (error: ReflectiveOperationException) {
                applyWindowBlurFallback(status, error)
            } catch (error: RuntimeException) {
                applyWindowBlurFallback(status, error)
            }
        }
    }

    private fun applyWindowBlurFallback(status: TextView, cause: Exception) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            status.text = getString(
                R.string.window_blur_status_error,
                cause.message ?: cause.javaClass.simpleName
            )
            return
        }

        try {
            window.setBackgroundBlurRadius(dp(WINDOW_BACKGROUND_BLUR_RADIUS_DP))
            status.setText(R.string.window_blur_status_fallback)
        } catch (fallbackError: RuntimeException) {
            status.text = getString(
                R.string.window_blur_status_fallback_error,
                cause.message ?: cause.javaClass.simpleName,
                fallbackError.message ?: fallbackError.javaClass.simpleName
            )
        }
    }

    private fun createBackgroundBlurDrawable(view: View): Drawable {
        val viewRoot = HiddenApiBypass.invoke(View::class.java, view, "getViewRootImpl")
            as? ViewRootImpl?: error("ViewRootImpl is unavailable")
        val blurDrawable = HiddenApiBypass.invoke(
            ViewRootImpl::class.java,
            viewRoot,
            "createBackgroundBlurDrawable"
        ) as? Drawable ?: error("ViewRootImpl did not create a blur drawable")
        if (blurDrawable is BackgroundBlurDrawable) {
            HiddenApiBypass.invoke(
                BackgroundBlurDrawable::class.java,
                blurDrawable,
                "setBlurRadius",
                BACKGROUND_BLUR_RADIUS_DP
            )
            HiddenApiBypass.invoke(BackgroundBlurDrawable::class.java, blurDrawable, "setColor", BLUR_TINT_COLOR)
            HiddenApiBypass.invoke(
                BackgroundBlurDrawable::class.java,
                blurDrawable,
                "setCornerRadius",
                dp(BACKGROUND_BLUR_CORNER_RADIUS_DP).toFloat()
            )
        }
        return blurDrawable
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val BACKGROUND_BLUR_RADIUS_DP = 48
        private const val BACKGROUND_BLUR_CORNER_RADIUS_DP = 24
        private const val BLUR_TINT_COLOR = 0xAA242B35.toInt()
        private const val WINDOW_BACKGROUND_BLUR_RADIUS_DP = 48
    }
}
