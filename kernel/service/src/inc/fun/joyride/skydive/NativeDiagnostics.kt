package inc.`fun`.joyride.skydive

import android.os.Handler
import android.os.Looper
import inc.`fun`.joyride.Compat
import inc.`fun`.joyride.agent.JoySettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One-tap live proof for the Engine / Tools screens. Uses a temporary pass-through
 * accessibility overlay (FLAG_NOT_TOUCHABLE) so it works even with no AI task running.
 */
internal object NativeDiagnostics {
    private val main = Handler(Looper.getMainLooper())
    private var testOverlay: SkydiveOverlays? = null
    private val dismiss = Runnable { closeOverlay() }

    /** Runs window/View work on the main thread even when called from the QuickJS worker. */
    private fun <T> onMain(action: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return action()
        val done = CompletableDeferred<T>()
        main.post {
            runCatching { done.complete(action()) }.onFailure { done.completeExceptionally(it) }
        }
        return runBlocking { withTimeoutOrNull(3_000) { done.await() } }
    }

    private fun overlay(): SkydiveOverlays? {
        val ax = SkydiveWindows.instance ?: return null
        return testOverlay ?: runCatching {
            SkydiveOverlays(ax, 0L).also {
                testOverlay = it
                main.removeCallbacks(dismiss)
                main.postDelayed(dismiss, 9_000L)
            }
        }.getOrNull()
    }

    fun closeOverlay() {
        main.removeCallbacks(dismiss)
        testOverlay?.close()
        testOverlay = null
    }

    fun testDrawLines(): String = onMain {
        val ax = SkydiveWindows.instance
        val ov = overlay()
        if (ax == null || ov == null) return@onMain "Draw test failed: accessibility overlay unavailable"
        val result = ov.testDrawLines() + " · visible for 9s"
        JoySettings(ax).saveFact("last_draw_test", result)
        result
    } ?: "Draw test failed: timed out waiting for main thread"

    /** Draws F1-F10 labeled rings and dispatches two staggered waves of 5 short strokes. */
    fun testTenFinger(onResult: (String) -> Unit) {
        onMain<Unit> {
            val ax = SkydiveWindows.instance
            val ov = overlay()
            if (ax == null || ov == null) {
                onResult("Touch test failed: accessibility service unavailable")
            } else {
                val gesture = SkydiveGesture(ax, Compat.screenBounds(ax), ov, 2_000L)
                gesture.testTenFinger(onResult)
            }
        } ?: onResult("Touch test failed: timed out waiting for main thread")
    }

    fun overlayStatus(): String =
        if (testOverlay != null) "Test overlay active" else "No test overlay"
}
