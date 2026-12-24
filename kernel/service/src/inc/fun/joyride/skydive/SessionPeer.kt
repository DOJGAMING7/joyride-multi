package inc.`fun`.joyride.skydive

/** Whatever drives a session: OpenAI's Skydive over WebRTC, or a direct API agent. */
internal interface SessionPeer : AutoCloseable {
    fun start()
    fun interrupt()
    fun setRecording(enabled: Boolean, applied: () -> Unit)
    fun resize(next: Pair<Int, Int>)
}
