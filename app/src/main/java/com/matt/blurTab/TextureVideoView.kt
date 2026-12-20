package com.matt.blurTab

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.util.AttributeSet
import android.util.Log
import android.view.Surface
import android.view.TextureView
import java.io.File
import java.io.IOException

class TextureVideoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : TextureView(context, attrs, defStyleAttr), TextureView.SurfaceTextureListener {

    private sealed interface VideoSource {
        data class Resource(val resourceId: Int) : VideoSource
        data class UriSource(val uri: Uri) : VideoSource
    }

    private var videoSource: VideoSource? = null
    private var mediaPlayer: MediaPlayer? = null
    private var outputSurface: Surface? = null
    private var prepared = false
    private var playWhenReady = false
    private var looping = false
    private var videoWidth = 0
    private var videoHeight = 0

    private var preparedListener: MediaPlayer.OnPreparedListener? = null
    private var completionListener: MediaPlayer.OnCompletionListener? = null
    private var errorListener: MediaPlayer.OnErrorListener? = null

    init {
        surfaceTextureListener = this
    }

    val isPlaying: Boolean
        get() = mediaPlayer?.isPlaying == true

    val isPrepared: Boolean
        get() = prepared

    val duration: Int
        get() = if (prepared) mediaPlayer?.duration ?: 0 else 0

    val currentPosition: Int
        get() = if (prepared) mediaPlayer?.currentPosition ?: 0 else 0

    fun setVideoResource(resourceId: Int) {
        require(resourceId != 0) { "Video resource ID must not be zero" }
        videoSource = VideoSource.Resource(resourceId)
        playWhenReady = false
        createPlayerIfReady()
    }

    fun setVideoURI(uri: Uri) {
        videoSource = VideoSource.UriSource(uri)
        playWhenReady = false
        createPlayerIfReady()
    }

    fun setVideoPath(path: String) {
        setVideoURI(Uri.fromFile(File(path)))
    }

    fun setOnPreparedListener(listener: MediaPlayer.OnPreparedListener?) {
        preparedListener = listener
    }

    fun setOnCompletionListener(listener: MediaPlayer.OnCompletionListener?) {
        completionListener = listener
    }

    fun setOnErrorListener(listener: MediaPlayer.OnErrorListener?) {
        errorListener = listener
    }

    fun setLooping(looping: Boolean) {
        this.looping = looping
        mediaPlayer?.isLooping = looping
    }

    fun start() {
        playWhenReady = true
        startIfReady()
    }

    fun pause() {
        playWhenReady = false
        if (isPlaying) mediaPlayer?.pause()
    }

    fun seekTo(milliseconds: Int) {
        if (prepared) mediaPlayer?.seekTo(milliseconds)
    }

    fun stopPlayback() {
        playWhenReady = false
        videoSource = null
        releasePlayer()
    }

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        createPlayerIfReady()
    }

    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        updateVideoTransform()
    }

    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        releasePlayer()
        return true
    }

    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit

    override fun onDetachedFromWindow() {
        releasePlayer()
        super.onDetachedFromWindow()
    }

    private fun createPlayerIfReady() {
        val surfaceTexture = surfaceTexture ?: return
        val source = videoSource ?: return
        releasePlayer()

        val player = MediaPlayer()
        val surface = Surface(surfaceTexture)
        mediaPlayer = player
        outputSurface = surface
        player.isLooping = looping
        player.setSurface(surface)
        player.setOnPreparedListener { preparedPlayer ->
            if (mediaPlayer !== preparedPlayer) return@setOnPreparedListener
            prepared = true
            videoWidth = preparedPlayer.videoWidth
            videoHeight = preparedPlayer.videoHeight
            updateVideoTransform()
            preparedListener?.onPrepared(preparedPlayer)
            startIfReady()
        }
        player.setOnCompletionListener { completedPlayer ->
            if (mediaPlayer === completedPlayer) {
                playWhenReady = false
                completionListener?.onCompletion(completedPlayer)
            }
        }
        player.setOnErrorListener { failedPlayer, what, extra ->
            if (mediaPlayer !== failedPlayer) return@setOnErrorListener true
            prepared = false
            Log.e(TAG, "Video playback failed (what=$what, extra=$extra)")
            errorListener?.onError(failedPlayer, what, extra) ?: false
        }

        try {
            when (source) {
                is VideoSource.Resource -> {
                    context.resources.openRawResourceFd(source.resourceId).use { descriptor ->
                        player.setDataSource(
                            descriptor.fileDescriptor,
                            descriptor.startOffset,
                            descriptor.length
                        )
                    }
                }
                is VideoSource.UriSource -> player.setDataSource(context, source.uri)
            }
            player.prepareAsync()
        } catch (error: IOException) {
            failPlayer(player, error)
        } catch (error: IllegalArgumentException) {
            failPlayer(player, error)
        } catch (error: SecurityException) {
            failPlayer(player, error)
        }
    }

    private fun failPlayer(player: MediaPlayer, error: Exception) {
        if (mediaPlayer !== player) return
        Log.e(TAG, "Could not prepare video", error)
        val handled = errorListener?.onError(player, 0, 0) ?: false
        releasePlayer()
        if (!handled) {
            throw IllegalStateException("Could not prepare video source", error)
        }
    }

    private fun startIfReady() {
        val player = mediaPlayer
        if (playWhenReady && prepared && player != null && !player.isPlaying) {
            player.start()
        }
    }

    private fun updateVideoTransform() {
        if (videoWidth <= 0 || videoHeight <= 0 || width <= 0 || height <= 0) return

        val videoAspect = videoWidth.toFloat() / videoHeight
        val viewAspect = width.toFloat() / height
        val transform = Matrix()
        if (videoAspect > viewAspect) {
            transform.setScale(1f, viewAspect / videoAspect, width / 2f, height / 2f)
        } else {
            transform.setScale(videoAspect / viewAspect, 1f, width / 2f, height / 2f)
        }
        setTransform(transform)
    }

    private fun releasePlayer() {
        prepared = false
        mediaPlayer?.setOnPreparedListener(null)
        mediaPlayer?.setOnCompletionListener(null)
        mediaPlayer?.setOnErrorListener(null)
        mediaPlayer?.release()
        mediaPlayer = null
        outputSurface?.release()
        outputSurface = null
        videoWidth = 0
        videoHeight = 0
    }

    companion object {
        private const val TAG = "TextureVideoView"
    }
}
