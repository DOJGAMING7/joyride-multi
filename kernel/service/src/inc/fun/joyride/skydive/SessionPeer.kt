package inc.`fun`.joyride.skydive

/** Whatever drives a session: OpenAI's Skydive over WebRTC, or a direct API agent. */
internal interface SessionPeer : AutoCloseable {
    fun start()
    fun interrupt()
    fun setRecording(enabled: Boolean, applied: () -> Unit)
    fun resize(next: Pair<Int, Int>)
    /** Mid-task user steer from the floating PiP bar. */
    fun steer(text: String) {}
    /** Vision-capable main model call from the local script bridge. */
    suspend fun askVision(prompt: String): String = "No active vision session."
    /** Parallel text-only sub-agent calls from the local script bridge. */
    suspend fun askTextParallel(prompts: List<String>): String = "[]"
}
