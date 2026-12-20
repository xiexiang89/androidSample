package com.matt.blurTab

import android.media.MediaPlayer
import android.os.Bundle
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import eightbitlab.com.blurview.BlurTarget
import eightbitlab.com.blurview.BlurView

class VideoFrostedGlassActivity : AppCompatActivity() {

    private lateinit var videoView: TextureVideoView
    private lateinit var playPauseButton: TextView
    private lateinit var blurView: BlurView
    private var shouldPlayWhenReady = true
    private var activityResumed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_video_frosted_glass)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        val root = findViewById<View>(R.id.video_demo_root)
        val target = findViewById<BlurTarget>(R.id.video_blur_target)
        blurView = findViewById(R.id.frosted_panel)
        val backButton = findViewById<View>(R.id.video_demo_back)
        videoView = findViewById(R.id.video_texture)
        playPauseButton = findViewById(R.id.video_play_pause)

        blurView.setupWith(target, BLUR_SCALE_FACTOR, false)
            .setBlurRadius(dp(BLUR_RADIUS_DP).toFloat())
            .setBlurAutoUpdate(false)
        blurView.outlineProvider = ViewOutlineProvider.BACKGROUND
        blurView.clipToOutline = true

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            backButton.updateLayoutParams<FrameLayout.LayoutParams> {
                topMargin = systemBars.top + dp(12)
                leftMargin = systemBars.left + dp(16)
            }
            blurView.updateLayoutParams<FrameLayout.LayoutParams> {
                leftMargin = systemBars.left + dp(16)
                rightMargin = systemBars.right + dp(16)
                bottomMargin = systemBars.bottom + dp(18)
            }
            insets
        }

        backButton.setOnClickListener { finish() }
        playPauseButton.setOnClickListener { togglePlayback() }
        videoView.setOnPreparedListener(MediaPlayer.OnPreparedListener {
            renderPlaybackButton()
        })
        videoView.setOnErrorListener(MediaPlayer.OnErrorListener { _, _, _ ->
            Toast.makeText(this, R.string.video_demo_error, Toast.LENGTH_LONG).show()
            true
        })
        videoView.setLooping(true)
        videoView.setVideoResource(R.raw.test2)
    }

    override fun onPause() {
        activityResumed = false
        blurView.setBlurAutoUpdate(false)
        if (videoView.isPlaying) {
            shouldPlayWhenReady = true
            videoView.pause()
        }
        renderPlaybackButton()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        startVideoIfReady()
    }

    override fun onDestroy() {
        videoView.stopPlayback()
        super.onDestroy()
    }

    private fun startVideoIfReady() {
        if (activityResumed && shouldPlayWhenReady) {
            blurView.setBlurAutoUpdate(true)
            videoView.start()
        } else {
            blurView.setBlurAutoUpdate(false)
        }
        renderPlaybackButton()
    }

    private fun togglePlayback() {
        if (shouldPlayWhenReady) {
            shouldPlayWhenReady = false
            videoView.pause()
            blurView.setBlurAutoUpdate(false)
        } else {
            shouldPlayWhenReady = true
            startVideoIfReady()
        }
        renderPlaybackButton()
    }

    private fun renderPlaybackButton() {
        val playingOrPending = shouldPlayWhenReady && activityResumed
        playPauseButton.setText(
            if (playingOrPending) R.string.video_demo_play else R.string.video_demo_pause
        )
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val BLUR_RADIUS_DP = 18
        private const val BLUR_SCALE_FACTOR = 1f
    }
}
