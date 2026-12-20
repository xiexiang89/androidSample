package com.matt.blurTab

import android.content.Context
import android.net.Uri
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import androidx.annotation.DrawableRes
import androidx.appcompat.widget.AppCompatImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.FutureTarget
import com.github.penfeizhou.animation.apng.APNGDrawable
import com.github.penfeizhou.animation.loader.ByteBufferLoader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An ImageView that loads APNG bytes through Glide and manages animation visibility. */
class ApngImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    fun interface LoadListener {
        /** Receives the downloaded bytes on success, or the error on failure. */
        fun onComplete(view: ApngImageView, bytes: ByteArray?, error: Throwable?)
    }

    var autoPlay: Boolean = true
        set(value) {
            field = value
            playbackRequested = value
            updatePlaybackState()
        }

    /** Positive values override the loop count contained in the APNG. */
    var loopLimit: Int = -1
        set(value) {
            field = value
            if (value > 0) apngDrawable?.setLoopLimit(value)
        }

    val apngDrawable: APNGDrawable?
        get() = drawable as? APNGDrawable

    /** App-owned cache directory, separate from Glide's cache. */
    val apngCacheDirectory: File
        get() = File(context.cacheDir, CACHE_DIRECTORY)

    @Volatile
    private var requestGeneration = 0L
    private var currentModel: Any? = null
    private var currentPlaceholder: Int = 0
    private var currentError: Int = 0
    private var currentListener: LoadListener? = null
    @Volatile
    private var currentTarget: FutureTarget<ByteArray>? = null
    private var requestJob: Job? = null
    private var playbackRequested = true

    /** Loads through Glide without writing to its disk or memory cache. */
    @JvmOverloads
    fun load(
        url: String?,
        @DrawableRes placeholderRes: Int = 0,
        @DrawableRes errorRes: Int = 0,
        listener: LoadListener? = null
    ) {
        loadModel(url, placeholderRes, errorRes, listener)
    }

    /** Also accepts Glide models such as File, Uri, resource IDs, and URLs. */
    @JvmOverloads
    fun loadModel(
        model: Any?,
        @DrawableRes placeholderRes: Int = 0,
        @DrawableRes errorRes: Int = 0,
        listener: LoadListener? = null
    ) {
        if (model == null || model is String && model.isBlank()) {
            clear()
            if (placeholderRes != 0) setImageResource(placeholderRes)
            return
        }

        currentModel = model
        currentPlaceholder = placeholderRes
        currentError = errorRes
        currentListener = listener
        apngDrawable?.stop()
        playbackRequested = autoPlay
        val generation = ++requestGeneration
        requestJob?.cancel()
        clearTarget()

        if (placeholderRes != 0) setImageResource(placeholderRes) else setImageDrawable(null)
        val downloadUrl = getDownloadUrl(model)
        val cacheModel = downloadUrl ?: model
        val cacheFile = getCacheFile(cacheModel)
        val localRequest = if (downloadUrl == null) {
            var request = Glide.with(this)
                .`as`(ByteArray::class.java)
                .load(model)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .skipMemoryCache(true)
            if (placeholderRes != 0) request = request.placeholder(placeholderRes)
            if (errorRes != 0) request = request.error(errorRes)
            request
        } else {
            null
        }

        requestJob = viewScope.launch {
            try {
                val bytesAndCacheError = withContext(IO_DISPATCHER) {
                    val cachedBytes =
                    try {
                        if (cacheFile.isFile && cacheFile.length() > 0L) cacheFile.readBytes() else null
                    } catch (_: IOException) {
                        null
                    }

                    val result = cachedBytes ?: run {
                        if (downloadUrl != null) {
                            download(downloadUrl)
                        } else {
                            val target = checkNotNull(localRequest).submit()
                            currentTarget = target
                            try {
                                target.get()
                            } finally {
                                withContext(NonCancellable + Dispatchers.Main.immediate) {
                                    Glide.with(this@ApngImageView).clear(target)
                                    if (currentTarget === target) currentTarget = null
                                }
                            }
                        }
                    }

                    val writeError = if (cachedBytes == null) {
                        persistBytes(cacheModel, result)
                    } else {
                        null
                    }
                    result to writeError
                }
                if (generation != requestGeneration) return@launch

                val (bytes, cacheError) = bytesAndCacheError
                displayBytes(bytes)
                if (generation == requestGeneration) {
                    listener?.onComplete(this@ApngImageView, bytes, cacheError)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (generation == requestGeneration) {
                    if (errorRes != 0) setImageResource(errorRes)
                    listener?.onComplete(this@ApngImageView, null, error)
                }
            }
        }
    }

    private suspend fun download(url: String): ByteArray {
        val connection = URL(url).openConnection() as? HttpURLConnection
            ?: throw IOException("Only HTTP(S) URLs are supported")
        try {
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            connection.setRequestProperty("Accept", "image/apng,image/png,image/*")
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IOException("HTTP $responseCode while downloading APNG")
            }

            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
            }
            if (output.size() == 0) throw IOException("Empty APNG response")
            return output.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    private fun getDownloadUrl(model: Any): String? {
        val value = when (model) {
            is String -> model
            is URL -> model.toString()
            is Uri -> model.takeIf {
                it.scheme.equals("http", ignoreCase = true) ||
                    it.scheme.equals("https", ignoreCase = true)
            }?.toString()
            else -> null
        } ?: return null

        return value.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        }
    }

    private fun displayBytes(bytes: ByteArray) {
        val apng = APNGDrawable(object : ByteBufferLoader() {
            override fun getByteBuffer(): ByteBuffer = ByteBuffer.wrap(bytes)
        })
        if (loopLimit > 0) apng.setLoopLimit(loopLimit)
        setImageDrawable(apng)
        updatePlaybackState()
    }

    fun start() {
        playbackRequested = true
        updatePlaybackState()
    }

    fun stop() {
        playbackRequested = false
        apngDrawable?.stop()
    }

    fun isRunning(): Boolean = apngDrawable?.isRunning == true

    /** Cancels the Glide request and removes the displayed image. */
    fun clear() {
        ++requestGeneration
        requestJob?.cancel()
        requestJob = null
        currentModel = null
        currentListener = null
        clearTarget()
        stop()
        setImageDrawable(null)
    }

    /** Retries the last model through Glide. */
    fun retry() {
        currentModel?.let {
            loadModel(it, currentPlaceholder, currentError, currentListener)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updatePlaybackState()
    }

    override fun onDetachedFromWindow() {
        pauseAnimation()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        updatePlaybackState()
    }

    private fun clearTarget() {
        currentTarget?.let { Glide.with(this).clear(it) }
        currentTarget = null
    }

    private fun persistBytes(
        model: Any,
        bytes: ByteArray
    ): IOException? {
        val targetFile = getCacheFile(model)
        return try {
            val parent = targetFile.parentFile
                ?: throw IOException("APNG cache directory is unavailable")
            if (!parent.isDirectory && !parent.mkdirs()) {
                throw IOException("Unable to create APNG cache directory")
            }
            val tempFile = File(parent, "${targetFile.name}.${UUID.randomUUID()}.tmp")
            try {
                FileOutputStream(tempFile).use { output ->
                    output.write(bytes)
                    output.fd.sync()
                }
                try {
                    Files.move(
                        tempFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(
                        tempFile.toPath(),
                        targetFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )
                }
                null
            } finally {
                if (tempFile.exists() && !tempFile.delete()) {
                    throw IOException("Unable to remove temporary APNG cache file")
                }
            }
        } catch (error: IOException) {
            error
        }
    }

    /** Returns the app-owned cache file associated with a Glide model. */
    fun getCacheFile(model: Any): File {
        val key = "${model.javaClass.name}:$model"
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(apngCacheDirectory, "$hash.apng")
    }

    private fun pauseAnimation() {
        val apng = apngDrawable ?: return
        if (apng.isRunning) apng.pause()
    }

    private fun updatePlaybackState() {
        val apng = apngDrawable ?: return
        val visible = isAttachedToWindow && visibility == View.VISIBLE &&
            windowVisibility == View.VISIBLE && isShown
        if (!playbackRequested || !visible) {
            if (apng.isRunning) apng.pause()
        } else if (apng.isPaused) {
            apng.resume()
        } else if (!apng.isRunning) {
            apng.start()
        }
    }

    companion object {
        private const val CACHE_DIRECTORY = "apng_image_cache"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private val IO_DISPATCHER = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    }

    private val viewScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
}
