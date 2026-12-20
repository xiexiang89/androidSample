package com.matt.blurTab

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import eightbitlab.com.blurview.BlurTarget

class SampleListActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_sample_list)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        val root = findViewById<View>(R.id.sample_list_root)
        val blurTarget = findViewById<BlurTarget>(R.id.sample_blur_target)
        val title = findViewById<View>(R.id.sample_list_title)
        val list = findViewById<RecyclerView>(R.id.sample_list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = SampleAdapter(
            listOf(
                SampleItem(
                    getString(R.string.sample_view_blur_title),
                    getString(R.string.sample_view_blur_description),
                    getString(R.string.sample_view_blur_api),
                    ViewBackgroundBlurActivity::class.java
                ),
                SampleItem(
                    getString(R.string.sample_window_blur_title),
                    getString(R.string.sample_window_blur_description),
                    getString(R.string.sample_window_blur_api),
                    WindowBackgroundBlurActivity::class.java
                ),
                SampleItem(
                    getString(R.string.sample_video_blur_title),
                    getString(R.string.sample_video_blur_description),
                    getString(R.string.sample_video_blur_api),
                    VideoFrostedGlassActivity::class.java
                ),
                SampleItem(
                    getString(R.string.sample_ime_title),
                    getString(R.string.sample_ime_description),
                    getString(R.string.sample_ime_api),
                    ImeViewMoveActivity::class.java
                )
            ),
            blurTarget
        ) { item ->
            startActivity(Intent(this, item.destination))
        }

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            title.updatePadding(top = bars.top + dp(18))
            list.updatePadding(
                left = dp(20) + bars.left,
                right = dp(20) + bars.right,
                bottom = dp(20) + bars.bottom
            )
            insets
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
