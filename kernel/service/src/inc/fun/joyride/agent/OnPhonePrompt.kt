package inc.`fun`.joyride.agent

/** Cuts a conversation down to what a small on-phone model can hold and read quickly. */
internal object OnPhonePrompt {
    /** Room for the instructions, a picture, the text below and the answer. */
    const val TOKENS = 6144
    private const val HISTORY = 6
    private const val LONGEST = 7000

    fun fit(messages: List<Message>): List<Message> {
        var recent = messages.takeLast(HISTORY + 1)
        // Chat templates expect the user to speak first.
        while (recent.size > 1 && recent.first().role != Role.USER) recent = recent.drop(1)
        return recent.mapIndexed { i, message ->
            if (i < recent.lastIndex) Message(message.role, message.text.take(400))
            else Message(message.role, trim(message.text), message.image)
        }
    }

    // Drop whole lines, so the model never sees half an item or half a number.
    private fun trim(text: String) = if (text.length <= LONGEST) text
        else text.take(LONGEST).substringBeforeLast('\n') + "\n(More items exist. Scroll to see them.)"
}
