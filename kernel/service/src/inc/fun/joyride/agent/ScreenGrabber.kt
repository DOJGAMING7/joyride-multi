package inc.`fun`.joyride.agent

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Holds the newest frame of the shared screen and encodes it only when asked. */
internal class ScreenGrabber(context: Context, permission: Intent, size: Pair<Int, Int>, stopped: () -> Unit) : AutoCloseable {
    class Shot(val jpeg: String, val width: Int, val height: Int)

    private val thread = HandlerThread("Joyride-screen").apply { start() }
    private val handler = Handler(thread.looper)
    private val density = context.resources.displayMetrics.densityDpi
    private val lock = Any()
    private var latest: Image? = null
    private var closed = false
    private var reader = reader(size)
    private val projection: MediaProjection
    private val display: VirtualDisplay

    init {
        val manager = context.getSystemService(MediaProjectionManager::class.java)!!
        projection = checkNotNull(manager.getMediaProjection(Activity.RESULT_OK, permission))
        // Android 14 requires the callback before the display exists.
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = stopped()
        }, handler)
        display = checkNotNull(projection.createVirtualDisplay("Joyride", size.first, size.second, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, handler))
    }

    private fun reader(size: Pair<Int, Int>) =
        ImageReader.newInstance(size.first, size.second, PixelFormat.RGBA_8888, 3).apply {
            setOnImageAvailableListener({ source ->
                synchronized(lock) {
                    val next = if (closed) null else runCatching { source.acquireLatestImage() }.getOrNull()
                    if (next != null) {
                        latest?.close()
                        latest = next
                    }
                }
            }, handler)
        }

    fun resize(size: Pair<Int, Int>) {
        synchronized(lock) {
            if (closed || (reader.width == size.first && reader.height == size.second)) return
            val old = reader
            latest?.close()
            latest = null
            reader = reader(size)
            display.resize(size.first, size.second, density)
            display.surface = reader.surface
            old.close()
        }
    }

    /** Null until the first frame arrives, or while the screen is being resized. */
    fun shot(): Shot? {
        val bitmap = synchronized(lock) { latest?.let(::copy) } ?: return null
        try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
            return Shot(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), bitmap.width, bitmap.height)
        } finally { bitmap.recycle() }
    }

    private fun copy(image: Image): Bitmap {
        val plane = image.planes[0]
        // Rows are often padded, and some phones leave the padding off the last row.
        val stride = plane.rowStride / plane.pixelStride
        val pixels = ByteBuffer.allocate(plane.rowStride * image.height)
        plane.buffer.rewind()
        pixels.put(plane.buffer)
        pixels.rewind()
        val padded = Bitmap.createBitmap(stride, image.height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(pixels)
        if (stride == image.width) return padded
        return Bitmap.createBitmap(padded, 0, 0, image.width, image.height).also { padded.recycle() }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            latest?.close()
            latest = null
        }
        display.release()
        projection.stop()
        reader.close()
        thread.quitSafely()
    }
}
