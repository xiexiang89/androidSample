package com.matt.blurTab

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

class ImeViewMoveActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_ime_view_move)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val movableContainer = findViewById<View>(R.id.ime_demo_movable_container)
        findViewById<View>(R.id.ime_demo_back).setOnClickListener { finish() }
        findViewById<EditText>(R.id.ime_demo_input).requestFocus()

        movableContainer.keepFocusedInputVisibleOnIme(
            extraSpacingPx = dp(12),
            bottomReferenceView = findViewById(R.id.ime_demo_button_three)
        ) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(top = systemBars.top, bottom = systemBars.bottom)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
