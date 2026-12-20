package com.matt.blurTab

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Recording core ported from AudioRecordHelperV2 + SpeechUtil:
 *
 *  - VOICE_RECOGNITION, 16 kHz mono PCM16
 *  - fixed 20 ms frames (320 samples)
 *  - software AGC (target RMS 2320, max 8x)
 *  - RMS envelope with 40 ms attack / 260 ms release
 *
 * No FFT/spectrum is produced. The normalized volume is the only signal
 * sent to the waveform; the view owns the per-bar motion model.
 */
class VoiceAudioRecorder(
    private val context: Context,
    private val onLevel: (Float, Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null

    private var rmsEnvelope = 0.0
    private var agcGain = 1.0
    private var lastFrameAtMs = 0L
    private var lastVoiceAtMs = 0L
    private var voiceActive = false

    @Volatile
    private var running = false

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            onError("未授权麦克风")
            return false
        }

        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_MASK, ENCODING)
        if (minBuffer <= 0) {
            onError("麦克风不可用")
            return false
        }
        val bufferSize = max(minBuffer, FRAME_BYTES * 4)

        val record = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(ENCODING)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_MASK)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .build()
        } catch (error: Exception) {
            onError("麦克风初始化失败")
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError("麦克风未就绪")
            return false
        }

        audioRecord = record
        rmsEnvelope = 0.0
        agcGain = 1.0
        lastFrameAtMs = 0L
        lastVoiceAtMs = 0L
        voiceActive = false
        running = true

        try {
            record.startRecording()
        } catch (error: Exception) {
            running = false
            record.release()
            audioRecord = null
            onError("麦克风启动失败")
            return false
        }

        captureThread = Thread({ readLoop(record) }, "VoiceAudioRecorder").also { it.start() }
        return true
    }

    private fun readLoop(record: AudioRecord) {
        val pcm = ShortArray(FRAME_SAMPLES)
        while (running) {
            val read = try {
                record.read(pcm, 0, pcm.size)
            } catch (error: Exception) {
                if (running) onError("麦克风读取失败")
                break
            }
            if (read <= 0) continue

            val volume = volumeForFrame(pcm, read)
            val now = SystemClock.uptimeMillis()
            if (volume >= VOICE_ON_LEVEL) {
                voiceActive = true
                lastVoiceAtMs = now
            } else if (voiceActive && now - lastVoiceAtMs >= VOICE_HANGOVER_MS) {
                voiceActive = false
            }
            onLevel(volume, voiceActive)
        }
    }

    private fun volumeForFrame(buffer: ShortArray, sampleCount: Int): Float {
        if (sampleCount <= 0) {
            return min(1.0, rmsEnvelope / RMS_FULL_SCALE * RMS_GAIN).toFloat()
        }

        var sumSquares = 0.0
        for (i in 0 until sampleCount) {
            val sample = buffer[i].toInt()
            sumSquares += sample.toDouble() * sample
        }
        val rms = sqrt(sumSquares / sampleCount)

        // Software AGC from AudioRecordHelperV2.
        if (rms >= AGC_RMS_FLOOR) {
            val targetGain = (AGC_TARGET_RMS / rms)
                .coerceIn(AGC_MIN_GAIN, AGC_MAX_GAIN)
            val alpha = if (targetGain > agcGain) AGC_ATTACK else AGC_RELEASE
            agcGain += alpha * (targetGain - agcGain)
        } else {
            agcGain += (AGC_RELEASE * 0.2) * (1.0 - agcGain)
        }
        val normalizedRms = rms * agcGain

        val now = SystemClock.uptimeMillis()
        val frameMs = if (lastFrameAtMs == 0L) {
            20.0
        } else {
            (now - lastFrameAtMs).toDouble().coerceIn(1.0, 200.0)
        }
        lastFrameAtMs = now

        val tauMs = if (normalizedRms > rmsEnvelope) {
            RMS_ATTACK_TAU_MS
        } else {
            RMS_RELEASE_TAU_MS
        }
        rmsEnvelope += (normalizedRms - rmsEnvelope) *
            (1.0 - exp(-frameMs / tauMs))
        return min(1.0, rmsEnvelope / RMS_FULL_SCALE * RMS_GAIN).toFloat()
    }

    fun stop() {
        running = false
        val record = audioRecord
        audioRecord = null
        try {
            record?.stop()
        } catch (_: Exception) {
        }
        record?.release()
        captureThread?.join(400)
        captureThread = null
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val CHANNEL_MASK = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val FRAME_SAMPLES = 320
        private const val FRAME_BYTES = FRAME_SAMPLES * 2

        private const val RMS_ATTACK_TAU_MS = 40.0
        private const val RMS_RELEASE_TAU_MS = 260.0
        private const val RMS_GAIN = 5.0
        private const val RMS_FULL_SCALE = 32768.0

        private const val AGC_TARGET_RMS = 2320.0
        private const val AGC_MAX_GAIN = 8.0
        private const val AGC_MIN_GAIN = 0.316
        private const val AGC_ATTACK = 0.40
        private const val AGC_RELEASE = 0.06
        private const val AGC_RMS_FLOOR = 10.0

        private const val VOICE_ON_LEVEL = 0.045f
        private const val VOICE_HANGOVER_MS = 180L
    }
}
