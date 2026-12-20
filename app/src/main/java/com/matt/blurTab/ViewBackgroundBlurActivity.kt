package com.matt.blurTab

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import eightbitlab.com.blurview.BlurTarget
import eightbitlab.com.blurview.SystemBlurView

class ViewBackgroundBlurActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_view_background_blur)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val root = findViewById<View>(R.id.view_blur_root)
        val blurTarget = findViewById<BlurTarget>(R.id.view_blur_target)
        val blurView = findViewById<SystemBlurView>(R.id.view_blur_system_view)
        findViewById<View>(R.id.view_blur_back).setOnClickListener { finish() }
        val status = findViewById<TextView>(R.id.view_blur_status)
        val usesSystemBlur = blurView.setupAdaptiveBlur(
            target = blurTarget,
            radiusPx = dp(BACKDROP_BLUR_RADIUS_DP).toFloat(),
            overlayColor = BLUR_OVERLAY_COLOR
        )
        status.setText(
            if (usesSystemBlur) R.string.view_blur_status_supported
            else R.string.view_blur_status_fallback
        )

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(top = bars.top, bottom = bars.bottom)
            insets
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val BACKDROP_BLUR_RADIUS_DP = 24
        private const val BLUR_OVERLAY_COLOR = 0xB3222B35.toInt()
    }
}
