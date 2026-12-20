package com.matt.blurTab

import android.Manifest
import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.view.animation.DecelerateInterpolator
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding

/**
 * Light-theme WeChat chat page with a hold-to-talk voice overlay.
 *
 * The reference is the 590 x 1280 "文件传输助手" recording:
 *  - white chat page + "按住 说话" pill
 *  - hold -> dark scrim, bright #05A3F2 speech bubble and white waveform
 *  - real microphone RMS + FFT detail drive the bars; a small centered pulse
 *    swells and recedes while waiting in silence
 *  - release over 取消 / 转文字 triggers the corresponding demo action
 */
class VoiceRippleActivity : AppCompatActivity() {

    private lateinit var waveform: VoiceWaveformView
    private lateinit var recorder: VoiceAudioRecorder
    private lateinit var overlay: View
    private lateinit var chatHeader: View
    private lateinit var inputBar: View
    private lateinit var cancelTarget: View
    private lateinit var textTarget: View
    private lateinit var releaseHint: TextView

    private var sessionActive = false
    private var cancelVisual = false
    private var bubbleWidthAnimator: ValueAnimator? = null
    private var permissionRequested = false
    private var micErrorShown = false
    private var micDeniedShown = false
    private var lastRawX = 0f
    private var lastRawY = 0f

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                if (sessionActive) startMicrophone()
            } else {
                waveform.useBreathingOnly()
                if (!micDeniedShown) {
                    micDeniedShown = true
                    Toast.makeText(
                        this,
                        "未授权麦克风，使用呼吸演示波形",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_voice_ripple)
        setChatSystemBars()

        val root = findViewById<View>(R.id.voice_root)
        chatHeader = findViewById(R.id.voice_chat_header)
        inputBar = findViewById(R.id.voice_input_bar)
        overlay = findViewById(R.id.voice_recording_overlay)
        waveform = findViewById(R.id.voice_waveform)
        cancelTarget = findViewById(R.id.voice_cancel_target)
        textTarget = findViewById(R.id.voice_to_text_target)
        releaseHint = findViewById(R.id.voice_release_hint)

        overlay.alpha = 0f
        overlay.visibility = View.GONE

        recorder = VoiceAudioRecorder(
            context = this,
            onLevel = { level, active -> waveform.pushVolume(level, active) },
            onError = { message ->
                runOnUiThread {
                    waveform.useBreathingOnly()
                    if (!micErrorShown) {
                        micErrorShown = true
                        Toast.makeText(
                            this,
                            "$message，使用呼吸演示波形",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            // Some Android 10 / OEM builds report a zero navigation inset while
            // still drawing the nav bar over the app. Fall back to the platform
            // navigation_bar_height dimen so the hold button is not under it.
            val navResource = resources.getIdentifier(
                "navigation_bar_height",
                "dimen",
                "android"
            )
            val navFallback = if (navResource > 0) {
                resources.getDimensionPixelSize(navResource)
            } else {
                0
            }
            val bottomInset = if (bars.bottom > 0 || navBars.bottom > 0) {
                maxOf(bars.bottom, navBars.bottom)
            } else {
                navFallback
            }
            chatHeader.updateLayoutParams<LinearLayout.LayoutParams> {
                topMargin = bars.top
            }
            inputBar.updateLayoutParams<LinearLayout.LayoutParams> {
                height = dp(56) + bottomInset
            }
            inputBar.updatePadding(bottom = bottomInset)
            insets
        }

        val holdButton = findViewById<View>(R.id.voice_hold_button)
        holdButton.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    beginSession()
                    setCancelVisual(false)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    if (sessionActive) {
                        setCancelVisual(isInside(cancelTarget))
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    endSession(cancelled = false)
                    view.performClick()
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    endSession(cancelled = true)
                    true
                }

                else -> false
            }
        }
        holdButton.setOnClickListener { }

        findViewById<View>(R.id.voice_back).setOnClickListener { finish() }
        findViewById<View>(R.id.voice_more).setOnClickListener {
            Toast.makeText(this, R.string.voice_more, Toast.LENGTH_SHORT).show()
        }

        ensureMicrophonePermission()
    }

    private fun beginSession() {
        if (sessionActive) return
        sessionActive = true
        resetCancelVisual()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        overlay.animate().cancel()
        overlay.visibility = View.VISIBLE
        overlay.animate().alpha(1f).setDuration(120L).start()
        setOverlaySystemBars()
        waveform.startAnimation()

        if (hasMicrophonePermission()) {
            startMicrophone()
        } else {
            waveform.useBreathingOnly()
            ensureMicrophonePermission()
        }
    }

    private fun endSession(cancelled: Boolean) {
        if (!sessionActive) return
        sessionActive = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        recorder.stop()
        waveform.stopAnimation()
        setChatSystemBars()

        val action = when {
            cancelled -> Action.NONE
            isInside(cancelTarget) -> Action.CANCEL
            isInside(textTarget) -> Action.TEXT
            else -> Action.SEND
        }
        setCancelVisual(false)

        overlay.animate().cancel()
        overlay.animate()
            .alpha(0f)
            .setDuration(100L)
            .withEndAction {
                overlay.visibility = View.GONE
            }
            .start()

        when (action) {
            Action.CANCEL -> Toast.makeText(this, R.string.voice_cancelled, Toast.LENGTH_SHORT).show()
            Action.TEXT -> Toast.makeText(this, R.string.voice_to_text_done, Toast.LENGTH_SHORT).show()
            Action.SEND -> Toast.makeText(this, R.string.voice_sent, Toast.LENGTH_SHORT).show()
            Action.NONE -> Unit
        }
    }

    /** 滑入/离开取消区时切换红色稀疏气泡，并过渡气泡宽度。 */
    private fun setCancelVisual(cancel: Boolean) {
        if (cancelVisual == cancel) return
        cancelVisual = cancel
        releaseHint.text = getString(
            if (cancel) R.string.voice_release_to_cancel
            else R.string.voice_release_to_send
        )
        waveform.setCancelMode(cancel)
        animateBubbleWidth(if (cancel) dp(CANCEL_BUBBLE_WIDTH_DP) else dp(BUBBLE_WIDTH_DP))
    }

    private fun resetCancelVisual() {
        bubbleWidthAnimator?.cancel()
        bubbleWidthAnimator = null
        cancelVisual = false
        releaseHint.text = getString(R.string.voice_release_to_send)
        waveform.setCancelMode(false)
        waveform.updateLayoutParams<androidx.constraintlayout.widget.ConstraintLayout.LayoutParams> {
            width = dp(BUBBLE_WIDTH_DP)
        }
    }

    private fun animateBubbleWidth(targetPx: Int) {
        bubbleWidthAnimator?.cancel()
        val currentPx = waveform.layoutParams?.width ?: targetPx
        if (currentPx == targetPx) return
        bubbleWidthAnimator = ValueAnimator.ofInt(currentPx, targetPx).apply {
            duration = 140L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                waveform.updateLayoutParams<androidx.constraintlayout.widget.ConstraintLayout.LayoutParams> {
                    width = animator.animatedValue as Int
                }
            }
            start()
        }
    }

    private fun isInside(target: View): Boolean {
        val location = IntArray(2)
        target.getLocationOnScreen(location)
        return lastRawX >= location[0] &&
                lastRawX <= location[0] + target.width &&
                lastRawY >= location[1] &&
                lastRawY <= location[1] + target.height
    }

    private fun ensureMicrophonePermission() {
        if (hasMicrophonePermission()) return
        if (permissionRequested) {
            waveform.useBreathingOnly()
            return
        }
        permissionRequested = true
        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun startMicrophone() {
        if (!sessionActive) return
        if (!hasMicrophonePermission()) {
            waveform.useBreathingOnly()
            return
        }
        if (!recorder.start()) {
            waveform.useBreathingOnly()
        }
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    private fun setChatSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
    }

    private fun setOverlaySystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = true
        }
    }

    override fun onResume() {
        super.onResume()
        setChatSystemBars()
    }

    override fun onPause() {
        if (sessionActive) endSession(cancelled = true)
        recorder.stop()
        waveform.stopAnimation()
        super.onPause()
    }

    override fun onDestroy() {
        recorder.stop()
        waveform.stopAnimation()
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        private const val BUBBLE_WIDTH_DP = 170
        private const val CANCEL_BUBBLE_WIDTH_DP = 150
    }

    private enum class Action { NONE, CANCEL, TEXT, SEND }
}
