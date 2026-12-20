package com.matt.blurTab

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** 微信风格语音波形，动画和音量都由 pushVolume 驱动。 */
class VoiceWaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val barGapPx = context.obtainStyledAttributes(
        attrs,
        R.styleable.VoiceWaveformView,
        defStyleAttr,
        0
    ).let { typedArray ->
        val gap = typedArray.getDimension(
            R.styleable.VoiceWaveformView_voiceBarGap,
            dp(BAR_GAP_DP)
        )
        typedArray.recycle()
        gap
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.voice_bubble)
        style = Paint.Style.FILL
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.voice_wave)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(BAR_WIDTH_DP)
    }
    private val bubblePath = Path()
    private val bubbleRect = RectF()

    private val normalBarCount = context.obtainStyledAttributes(
        attrs,
        R.styleable.VoiceWaveformView,
        defStyleAttr,
        0
    ).let { typedArray ->
        val count = typedArray.getInt(
            R.styleable.VoiceWaveformView_voiceBarCount,
            DEFAULT_BAR_COUNT
        )
        typedArray.recycle()
        count.coerceIn(MIN_BAR_COUNT, MAX_BAR_COUNT)
    }
    private var barCount = normalBarCount
    private var cancelMode = false
    private val bars = FloatArray(MAX_BAR_COUNT)
    private val highBarLevels = FloatArray(MAX_BAR_COUNT) { 0.82f }
    private val highBarTargets = FloatArray(MAX_BAR_COUNT) { 0.82f }
    private val nextHighBarChangeMs = LongArray(MAX_BAR_COUNT)
    private var highBarRandomSeed = 0x4D3A21L

    @Volatile
    private var inputLevel = 0f

    @Volatile
    private var inputVoiceActive = false

    private var smoothedLevel = 0f
    private var volumeDisplayLevel = 0f
    private var previousTargetLevel = 0f
    private var beatEnergy = 0f
    private var volumeAccent = 0f
    private var motionAcceleration = 0f
    private var previousSmoothedLevel = 0f
    private var lastFrameMs = 0L
    private var progressAnimator: ValueAnimator? = null

    private var progress = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            computeBars(field)
            invalidate()
        }

    init {
        contentDescription = context.getString(R.string.voice_waveform_description)
    }

    fun setCancelMode(cancel: Boolean) {
        if (cancelMode == cancel) return
        cancelMode = cancel
        bubblePaint.color = context.getColor(
            if (cancel) R.color.voice_cancel_bubble else R.color.voice_bubble
        )
        wavePaint.color = context.getColor(
            if (cancel) R.color.voice_cancel_wave else R.color.voice_wave
        )
        applyBarCount(if (cancel) CANCEL_BAR_COUNT else normalBarCount)
    }

    private fun applyBarCount(count: Int) {
        val nextCount = count.coerceIn(MIN_BAR_COUNT, MAX_BAR_COUNT)
        if (nextCount == barCount) return
        barCount = nextCount
        bars.fill(0f)
        highBarLevels.fill(0.82f)
        highBarTargets.fill(0.82f)
        nextHighBarChangeMs.fill(0L)
        lastFrameMs = SystemClock.uptimeMillis()
        computeBars(progress)
        invalidate()
    }

    /** 输入归一化音量；active=false 时仍以静音扫描波纹演示。 */
    fun pushVolume(level: Float?, active: Boolean) {
        val nextLevel = level?.coerceIn(0f, 1f) ?: 0f
        inputLevel = nextLevel
        inputVoiceActive = active
        if (isAttachedToWindow) postInvalidateOnAnimation()
    }

    fun useBreathingOnly() {
        inputLevel = 0f
        inputVoiceActive = false
        if (isAttachedToWindow) postInvalidateOnAnimation()
    }

    fun startAnimation() {
        stopAnimation()
        inputLevel = 0f
        inputVoiceActive = false
        smoothedLevel = 0f
        volumeDisplayLevel = 0f
        previousTargetLevel = 0f
        beatEnergy = 0f
        volumeAccent = 0f
        motionAcceleration = 0f
        previousSmoothedLevel = 0f
        highBarLevels.fill(0.82f)
        highBarTargets.fill(0.82f)
        nextHighBarChangeMs.fill(0L)
        highBarRandomSeed = 0x4D3A21L
        lastFrameMs = SystemClock.uptimeMillis()
        progress = 0f
        progressAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = MOTION_PERIOD_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                progress = animator.animatedValue as Float
            }
            start()
        }
    }

    fun stopAnimation() {
        progressAnimator?.cancel()
        progressAnimator = null
        inputLevel = 0f
        inputVoiceActive = false
        smoothedLevel = 0f
        volumeDisplayLevel = 0f
        previousTargetLevel = 0f
        beatEnergy = 0f
        volumeAccent = 0f
        motionAcceleration = 0f
        previousSmoothedLevel = 0f
        highBarLevels.fill(0.82f)
        highBarTargets.fill(0.82f)
        nextHighBarChangeMs.fill(0L)
        highBarRandomSeed = 0x4D3A21L
        lastFrameMs = SystemClock.uptimeMillis()
        computeBars(progress)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredWidth = dp(BUBBLE_WIDTH_DP).toInt()
        val desiredHeight = dp(BUBBLE_HEIGHT_DP + TAIL_HEIGHT_DP).toInt()
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    private fun computeBars(value: Float) {
        val now = SystemClock.uptimeMillis()
        val deltaMs = if (lastFrameMs == 0L) FRAME_INTERVAL_MS
        else (now - lastFrameMs).coerceIn(1L, MAX_FRAME_DELTA_MS)
        lastFrameMs = now

        val target = if (inputVoiceActive) inputLevel else 0f
        val responseMs = if (target > smoothedLevel) ATTACK_MS else RELEASE_MS
        smoothedLevel += (target - smoothedLevel) *
            (1f - exp(-deltaMs / responseMs))
        val smoothedRisePerSecond =
            ((smoothedLevel - previousSmoothedLevel) * 1000f / deltaMs)
                .coerceAtLeast(0f)
        previousSmoothedLevel = smoothedLevel
        val accentTarget = if (
            inputVoiceActive && smoothedLevel >= ACCENT_MIN_VOLUME
        ) {
            ((smoothedRisePerSecond - ACCENT_RISE_THRESHOLD) / ACCENT_RISE_RANGE)
                .coerceIn(0f, 1f)
        } else {
            0f
        }
        val accentResponseMs = if (accentTarget > volumeAccent) {
            VOLUME_ACCENT_ATTACK_MS
        } else {
            VOLUME_ACCENT_RELEASE_MS
        }
        volumeAccent += (accentTarget - volumeAccent) *
            (1f - exp(-deltaMs / accentResponseMs))
        val accelerationTarget = if (inputVoiceActive) 1f else 0f
        val accelerationResponse =
            if (accelerationTarget > motionAcceleration) MOTION_ACCELERATION_MS
            else MOTION_DECELERATION_MS
        motionAcceleration += (accelerationTarget - motionAcceleration) *
            (1f - exp(-deltaMs / accelerationResponse))
        val normalizedVoice = ((smoothedLevel - VOICE_GATE) / (1f - VOICE_GATE))
            .coerceIn(0f, 1f)
        val voice = normalizedVoice.pow(0.52f)
        val phaseSpeed = if (cancelMode) CANCEL_WAVE_SPEED else VOICE_WAVE_SPEED
        val phase = value.coerceIn(0f, 1f) * TWO_PI * phaseSpeed
        val lowZone = 1f - smootherStep(((voice - LOW_ZONE_START) / ZONE_BLEND_WIDTH).coerceIn(0f, 1f))
        val highZone = smootherStep(((voice - HIGH_ZONE_START) / ZONE_BLEND_WIDTH).coerceIn(0f, 1f))
        val midZone = (1f - lowZone - highZone).coerceIn(0f, 1f)

        val gate = smootherStep((voice / 0.025f).coerceIn(0f, 1f))
        val speakingLevel = (0.14f + 0.58f * voice)
            .coerceIn(0f, MAX_DISPLAY_LEVEL) * gate
        val breathing = if (inputVoiceActive) 0f else {
            val breath = 0.5f + 0.5f * sin(phase)
            0.025f + 0.018f * breath
        }
        val targetLevel = maxOf(speakingLevel, breathing).coerceAtMost(MAX_DISPLAY_LEVEL)
        val displayRate = if (targetLevel > volumeDisplayLevel) 0.10f else 0.16f
        volumeDisplayLevel += (targetLevel - volumeDisplayLevel) * displayRate

        val rise = targetLevel - previousTargetLevel
        if (rise > 0.012f) {
            beatEnergy = (beatEnergy + rise * 2.2f).coerceIn(0f, 0.55f)
        }
        previousTargetLevel = targetLevel
        beatEnergy *= exp(-deltaMs / BEAT_DECAY_MS)
        val displayLevel =
            (volumeDisplayLevel + beatEnergy * 0.08f).coerceIn(0f, MAX_DISPLAY_LEVEL)
        val motionStrength = 0.38f + 0.38f * midZone + 0.72f * highZone
        val pulseCycles = if (cancelMode) CANCEL_PULSE_CYCLES else IDLE_PULSE_CYCLES
        val pulsePhase = (value * pulseCycles) % 1f
        val pulseEnvelope = sin(PI.toFloat() * pulsePhase).let { it * it }
        val pulseCenter = PULSE_START_X +
            (PULSE_END_X - PULSE_START_X) * smootherStep(pulsePhase)

        for (index in 0 until barCount) {
            val x = index / (barCount - 1f)
            val boundaryIndex = minOf(index, barCount - 1 - index)
            val shape = if (barCount <= 11) {
                0.10f + 0.90f * maxOf(
                    gaussian(x, 0.25f, 0.13f),
                    0.82f * gaussian(x, 0.50f, 0.16f),
                    gaussian(x, 0.75f, 0.13f)
                )
            } else {
                val peakPhase = phase * VOICE_PEAK_MOTION_SPEED *
                    (0.72f + 0.08f * highZone)
                val lowProfile = lowNoteProfile(x, peakPhase)
                val midProfile = scatteredPeakProfile(x, peakPhase)
                val highProfile = highNoteProfile(x, peakPhase) * 0.28f +
                    updateHighBarLevel(index, now, deltaMs) * 0.72f
                lowZone * lowProfile + midZone * midProfile + highZone * highProfile
            }

            val boundaryFade = if (barCount <= 11) 1f else when (boundaryIndex) {
                0 -> 0.64f
                1 -> 0.80f
                2 -> 0.92f
                else -> 1f
            }
            val spatialEnvelope = 0.72f + 0.28f *
                sin(PI.toFloat() * x).let { it * it }
            val ripple = 1f +
                motionStrength * (
                    0.12f * sin(phase * (10f + (index % 4) * 2f) + index * 0.67f) +
                        0.04f * sin(phase * 3f + index * 1.31f)
                    )
            val edgeSway = if (boundaryIndex <= 2) {
                1f + motionStrength * 0.30f * sin(
                    phase * (16f + index % 5) - index * 0.72f
                )
            } else {
                1f
            }
            val individualMotionCycles =
                (14 + index * 7 % 19) * (1f - 0.38f * highZone)
            val edgeMotionFactor = when (boundaryIndex) {
                0 -> 1.3f
                1 -> 1.05f
                else -> 1f
            }
            val individualMotionAmplitude = motionStrength * edgeMotionFactor *
                (LOW_MOTION_AMPLITUDE * lowZone +
                    MID_MOTION_AMPLITUDE * midZone +
                    HIGH_MOTION_AMPLITUDE * highZone)
            val acceleration = 0.55f + 0.45f *
                smootherStep(motionAcceleration.coerceIn(0f, 1f))
            val individualMotion = 1f + individualMotionAmplitude * sin(
                phase * individualMotionCycles * acceleration + index * 0.91f
            )
            val accentPattern = (0.5f + 0.5f *
                sin(index * 1.73f + phase * 0.7f)).let { it * it }
            val accentLift = volumeAccent * VOLUME_ACCENT_LIFT * accentPattern
            val zoneNoteLift = (MID_NOTE_LIFT * midZone +
                HIGH_NOTE_LIFT * highZone) * accentPattern
            val idlePulse = if (!inputVoiceActive) {
                IDLE_PULSE_HEIGHT * pulseEnvelope * gaussian(x, pulseCenter, PULSE_WIDTH)
            } else {
                0f
            }
            bars[index] = (
                displayLevel * shape * ripple * spatialEnvelope * boundaryFade *
                    edgeSway * individualMotion *
                    (1f + accentLift + zoneNoteLift) + idlePulse
                ).coerceIn(0f, MAX_BAR_LEVEL)
        }
    }

    private fun updateHighBarLevel(index: Int, now: Long, deltaMs: Long): Float {
        if (now >= nextHighBarChangeMs[index]) {
            highBarRandomSeed = highBarRandomSeed * 1664525L + 1013904223L
            val random = ((highBarRandomSeed ushr 8) and 0xFFFF).toFloat() / 65535f
            highBarTargets[index] = 0.38f + random * 0.82f
            nextHighBarChangeMs[index] = now +
                HIGH_BAR_CHANGE_MIN_MS +
                (random * HIGH_BAR_CHANGE_RANGE_MS).toLong()
        }
        val target = highBarTargets[index]
        val responseMs = if (target > highBarLevels[index]) {
            HIGH_BAR_RISE_MS
        } else {
            HIGH_BAR_FALL_MS
        }
        val blend = 1f - exp(-deltaMs / responseMs)
        highBarLevels[index] += (target - highBarLevels[index]) * blend
        return highBarLevels[index]
    }

    private fun lowNoteProfile(x: Float, phase: Float): Float {
        val leftCenter = 0.29f + 0.035f * sin(phase * 1.6f + 0.7f)
        val rightCenter = 0.71f + 0.035f * sin(phase * 1.8f + 2.4f)
        val hills = maxOf(
            0.72f * gaussian(x, leftCenter, 0.17f),
            0.68f * gaussian(x, rightCenter, 0.17f)
        )
        return (0.24f + 0.76f * hills).coerceIn(0f, 1f)
    }

    private fun highNoteProfile(x: Float, phase: Float): Float {
        val firstCenter = 0.10f + 0.035f * sin(phase * 2f)
        val secondCenter = 0.29f + 0.035f * sin(phase * 3f + 1.7f)
        val thirdCenter = 0.49f + 0.035f * sin(phase * 2f + 3.4f)
        val fourthCenter = 0.70f + 0.035f * sin(phase * 3f + 5.1f)
        val fifthCenter = 0.90f + 0.035f * sin(phase * 2f + 6.8f)
        val firstNote = 0.68f + 0.28f * (0.5f + 0.5f * sin(phase * 3f))
        val secondNote = 0.68f + 0.28f * (0.5f + 0.5f * sin(phase * 4f + 2.1f))
        val thirdNote = 0.68f + 0.28f * (0.5f + 0.5f * sin(phase * 5f + 4.2f))
        val fourthNote = 0.68f + 0.28f * (0.5f + 0.5f * sin(phase * 3f + 6.3f))
        val fifthNote = 0.68f + 0.28f * (0.5f + 0.5f * sin(phase * 4f + 8.4f))
        val peak = maxOf(
            firstNote * gaussian(x, firstCenter, 0.055f),
            secondNote * gaussian(x, secondCenter, 0.055f),
            thirdNote * gaussian(x, thirdCenter, 0.055f),
            fourthNote * gaussian(x, fourthCenter, 0.055f),
            fifthNote * gaussian(x, fifthCenter, 0.055f)
        )
        return (0.10f + 0.90f * peak).coerceIn(0f, 1f)
    }

    private fun scatteredPeakProfile(x: Float, phase: Float): Float {
        val leftEdgeCenter = 0.12f + 0.025f * sin(phase * 2f + 2.6f)
        val leftTipHeight = 0.78f + 0.16f * (0.5f + 0.5f * sin(phase * 3f + 2.1f))
        val firstCenter = 0.16f + 0.045f * sin(phase * 2f + 0.4f)
        val secondCenter = 0.39f + 0.055f * sin(phase * 3f + 1.7f)
        val thirdCenter = 0.66f + 0.050f * sin(phase * 2f + 3.1f)
        val fourthCenter = 0.86f + 0.045f * sin(phase * 3f + 4.4f)
        val rightEdgeCenter = 0.88f + 0.025f * sin(phase * 3f + 0.9f)
        val rightTipHeight = 0.78f + 0.16f * (0.5f + 0.5f * sin(phase * 2f + 4.8f))
        val leftEdgeHeight = 0.72f + 0.20f * (0.5f + 0.5f * sin(phase * 3f + 1.4f))
        val firstHeight = 0.48f + 0.34f * (0.5f + 0.5f * sin(phase * 3f + 0.8f))
        val secondHeight = 0.48f + 0.34f * (0.5f + 0.5f * sin(phase * 2f + 2.2f))
        val thirdHeight = 0.48f + 0.34f * (0.5f + 0.5f * sin(phase * 3f + 3.5f))
        val fourthHeight = 0.48f + 0.34f * (0.5f + 0.5f * sin(phase * 2f + 5.0f))
        val rightEdgeHeight = 0.72f + 0.20f * (0.5f + 0.5f * sin(phase * 2f + 4.1f))
        val peak = maxOf(
            leftTipHeight * gaussian(x, 0.01f, 0.095f),
            leftEdgeHeight * gaussian(x, leftEdgeCenter, 0.078f),
            firstHeight * gaussian(x, firstCenter, 0.085f),
            secondHeight * gaussian(x, secondCenter, 0.095f),
            thirdHeight * gaussian(x, thirdCenter, 0.090f),
            fourthHeight * gaussian(x, fourthCenter, 0.075f),
            rightTipHeight * gaussian(x, 0.99f, 0.095f),
            rightEdgeHeight * gaussian(x, rightEdgeCenter, 0.078f)
        )
        return (0.16f + 0.84f * peak).coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val tailH = minOf(dp(TAIL_HEIGHT_DP), height.toFloat())
        val bubbleH = (height - tailH).coerceAtLeast(0f)
        val radius = dp(BUBBLE_RADIUS_DP)
        bubbleRect.set(0f, 0f, width.toFloat(), bubbleH)

        bubblePath.reset()
        bubblePath.addRoundRect(bubbleRect, radius, radius, Path.Direction.CW)
        val cx = width / 2f
        val tailW = dp(TAIL_WIDTH_DP)
        bubblePath.moveTo(cx - tailW / 2f, bubbleH - 1f)
        bubblePath.lineTo(cx, height - 1f)
        bubblePath.lineTo(cx + tailW / 2f, bubbleH - 1f)
        bubblePath.close()
        canvas.drawPath(bubblePath, bubblePaint)

        val nominalBarW = dp(BAR_WIDTH_DP)
        val nominalGap = barGapPx
        val nominalTotalW = barCount * nominalBarW + (barCount - 1) * nominalGap
        val horizontalScale = if (nominalTotalW > width) width / nominalTotalW else 1f
        val barW = nominalBarW * horizontalScale
        val gap = nominalGap * horizontalScale
        val totalW = barCount * barW + (barCount - 1) * gap
        val startX = (width - totalW) / 2f + barW / 2f
        val centerY = bubbleH / 2f
        val maxBarH = minOf(bubbleH * MAX_BAR_HEIGHT_RATIO, dp(MAX_BAR_HEIGHT_DP))
        val minBarH = dp(2f)

        for (i in 0 until barCount) {
            val barH = minBarH + bars[i] * (maxBarH - minBarH)
            val x = startX + i * (barW + gap)
            val edgeDistance = abs(i / (barCount - 1f) - 0.5f) * 2f
            val alphaFade = smootherStep(
                ((edgeDistance - WAVE_ALPHA_FADE_START) /
                    (1f - WAVE_ALPHA_FADE_START)).coerceIn(0f, 1f)
            )
            wavePaint.alpha = (WAVE_CENTER_ALPHA +
                (WAVE_EDGE_ALPHA - WAVE_CENTER_ALPHA) * alphaFade).toInt()
            canvas.drawLine(x, centerY - barH / 2f, x, centerY + barH / 2f, wavePaint)
        }
        wavePaint.alpha = WAVE_CENTER_ALPHA
    }

    private fun gaussian(x: Float, center: Float, width: Float): Float {
        val distance = (x - center) / width
        return exp(-0.5f * distance * distance)
    }

    private fun smootherStep(value: Float): Float =
        value * value * value * (value * (value * 6f - 15f) + 10f)

    private fun dp(value: Float): Float = value * density

    private fun dp(value: Int): Float = value * density

    companion object {
        private const val DEFAULT_BAR_COUNT = 25
        private const val MIN_BAR_COUNT = 5
        private const val MAX_BAR_COUNT = 61
        private const val CANCEL_BAR_COUNT = 10
        private const val BAR_WIDTH_DP = 1.65f
        private const val BAR_GAP_DP = 1.95f
        private const val WAVE_CENTER_ALPHA = 255
        private const val WAVE_EDGE_ALPHA = 90
        private const val WAVE_ALPHA_FADE_START = 0.55f
        private const val BUBBLE_WIDTH_DP = 170
        private const val BUBBLE_HEIGHT_DP = 72
        private const val BUBBLE_RADIUS_DP = 20
        private const val TAIL_WIDTH_DP = 14
        private const val TAIL_HEIGHT_DP = 8
        private const val MOTION_PERIOD_MS = 5_600L
        private const val FRAME_INTERVAL_MS = 16L
        private const val MAX_FRAME_DELTA_MS = 100L
        private const val ATTACK_MS = 120f
        private const val RELEASE_MS = 160f
        private const val VOICE_GATE = 0.015f
        private const val MAX_DISPLAY_LEVEL = 0.66f
        private const val MAX_BAR_LEVEL = 0.82f
        private const val LOW_ZONE_START = 0.16f
        private const val HIGH_ZONE_START = 0.50f
        private const val ZONE_BLEND_WIDTH = 0.28f
        private const val LOW_MOTION_AMPLITUDE = 0.06f
        private const val MID_MOTION_AMPLITUDE = 0.12f
        private const val HIGH_MOTION_AMPLITUDE = 0.20f
        private const val MID_NOTE_LIFT = 0.08f
        private const val HIGH_NOTE_LIFT = 0.26f
        private const val HIGH_BAR_CHANGE_MIN_MS = 180L
        private const val HIGH_BAR_CHANGE_RANGE_MS = 240L
        private const val HIGH_BAR_RISE_MS = 145f
        private const val HIGH_BAR_FALL_MS = 190f
        private const val BEAT_DECAY_MS = 140f
        private const val ACCENT_MIN_VOLUME = 0.12f
        private const val ACCENT_RISE_THRESHOLD = 0.42f
        private const val ACCENT_RISE_RANGE = 1.5f
        private const val VOLUME_ACCENT_ATTACK_MS = 65f
        private const val VOLUME_ACCENT_RELEASE_MS = 155f
        private const val VOLUME_ACCENT_LIFT = 0.78f
        private const val MOTION_ACCELERATION_MS = 520f
        private const val MOTION_DECELERATION_MS = 180f
        private const val IDLE_PULSE_CYCLES = 1f
        private const val CANCEL_PULSE_CYCLES = 10f
        private const val CANCEL_WAVE_SPEED = 2f
        private const val VOICE_WAVE_SPEED = 1f
        private const val VOICE_PEAK_MOTION_SPEED = 2.3f
        private const val IDLE_PULSE_HEIGHT = 0.20f
        private const val PULSE_WIDTH = 0.15f
        private const val PULSE_START_X = 1.16f
        private const val PULSE_END_X = -0.16f
        private const val MAX_BAR_HEIGHT_RATIO = 0.44f
        private const val MAX_BAR_HEIGHT_DP = 32f
        private const val TWO_PI = (PI * 2.0).toFloat()
    }
}
