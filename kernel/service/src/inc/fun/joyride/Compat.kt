package inc.`fun`.joyride

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.roundToInt

/** Stand-ins for calls that Android 8 to 12 do not have. Newer releases keep the originals. */
internal object Compat {
    fun screenBounds(context: Context): Rect {
        val manager = context.getSystemService(WindowManager::class.java)!!
        if (Build.VERSION.SDK_INT >= 30) return Rect(manager.maximumWindowMetrics.bounds)
        val size = Point()
        @Suppress("DEPRECATION") manager.defaultDisplay.getRealSize(size)
        return Rect(0, 0, size.x, size.y)
    }

    fun topInset(context: Context): Int {
        if (Build.VERSION.SDK_INT >= 30) {
            val manager = context.getSystemService(WindowManager::class.java)!!
            return manager.maximumWindowMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()).top
        }
        val resources = context.resources
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id != 0) resources.getDimensionPixelSize(id)
            else (24 * resources.displayMetrics.density).roundToInt()
    }

    /** System bars, cutout and keyboard, as the distances they cover on each side. */
    fun safeInsets(insets: WindowInsets): Rect {
        if (Build.VERSION.SDK_INT >= 30) {
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or
                WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            return Rect(safe.left, safe.top, safe.right, safe.bottom)
        }
        @Suppress("DEPRECATION")
        return Rect(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
            insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
    }

    fun windowWidth(activity: Activity) =
        if (Build.VERSION.SDK_INT >= 30) activity.windowManager.currentWindowMetrics.bounds.width()
        else activity.resources.displayMetrics.widthPixels

    fun typeface(weight: Int): Typeface = when {
        Build.VERSION.SDK_INT >= 28 -> Typeface.create(Typeface.DEFAULT, weight, false)
        weight >= 600 -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        else -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    fun night(configuration: Configuration) =
        configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** InputStream.readNBytes only exists from Android 13. */
    @JvmStatic fun readUpTo(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (out.size() < limit) {
            val count = input.read(chunk, 0, minOf(chunk.size, limit - out.size()))
            if (count < 0) break
            out.write(chunk, 0, count)
        }
        return out.toByteArray()
    }
}
