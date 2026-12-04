package com.mlbb.plus.tts

/**
 * One guide step reduced to what the coach may say.
 *
 * The widget builds this from its own file-private step model, so the tts
 * package never depends on overlay internals. [key] must be stable for a given
 * step: it is what makes auto-speak fire exactly once per step change.
 * [fragments] are ordered by importance - phase, callout, then the instruction -
 * and [TtsTextNormalizer] keeps as many as fit the 8-18 word budget.
 */
data class SpokenStep(
    val key: String,
    val startSeconds: Int,
    val fragments: List<String>
)

/**
 * The coach's decision table, extracted from [VoiceGuideManager] so it can be
 * unit-tested on the JVM with no Context, no engine and no coroutines.
 *
 * Everything here is pure: same inputs, same answer, no side effects. The
 * manager and the overlay widget both call it, which is what keeps the
 * notification label, the on-screen button label and the auto-speak gate in
 * agreement.
 */
object VoiceGuideTransitions {

    /**
     * Builds the line the coach says: an optional game-clock prefix plus as many
     * fragments as fit the remaining word budget.
     *
     * `startSeconds = 0` produces no prefix ("At now" is not a sentence), and the
     * budget is reduced by the prefix length so the whole line still lands in the
     * 8-18 word window from the feature spec.
     */
    fun spokenLine(fragments: List<String>, startSeconds: Int): String {
        val prefix = if (startSeconds > 0) {
            "At " + TtsTextNormalizer.spokenTime(startSeconds)
        } else {
            ""
        }
        val budget = (TtsTextNormalizer.MAX_WORDS - TtsTextNormalizer.countWords(prefix))
            .coerceAtLeast(TtsTextNormalizer.MIN_WORDS)
        val body = TtsTextNormalizer.spoken(fragments, budget)
        return when {
            body.isBlank() -> prefix
            prefix.isBlank() -> body
            else -> "$prefix. $body"
        }
    }

    /**
     * Auto-speak fires once per step change and never while the player has asked
     * for silence. A repeated key with unchanged fragments means the guide has
     * not actually moved (a recomposition or a 1 Hz clock tick), so it is
     * ignored; the same key with different fragments means the plan or role
     * changed underneath us, which IS worth saying.
     */
    fun shouldAutoSpeak(
        autoSpeakEnabled: Boolean,
        newKey: String,
        lastKey: String,
        fragmentsChanged: Boolean
    ): Boolean {
        if (!autoSpeakEnabled) return false
        if (newKey.isBlank()) return false
        if (newKey != lastKey) return true
        return fragmentsChanged
    }

    /** Label for the overlay's primary voice button. */
    fun primaryLabel(
        phase: VoiceGuideManager.Phase,
        downloading: Boolean,
        preparing: Boolean
    ): String = when {
        downloading -> "Cancel"
        preparing -> "Loading"
        phase == VoiceGuideManager.Phase.SPEAKING -> "Pause"
        phase == VoiceGuideManager.Phase.PAUSED -> "Resume"
        else -> "Speak"
    }

    /** What tapping that button does. */
    fun primaryAction(
        phase: VoiceGuideManager.Phase,
        downloading: Boolean,
        preparing: Boolean
    ): PrimaryAction = when {
        downloading -> PrimaryAction.CANCEL_DOWNLOAD
        preparing -> PrimaryAction.NONE
        phase == VoiceGuideManager.Phase.SPEAKING -> PrimaryAction.PAUSE
        phase == VoiceGuideManager.Phase.PAUSED -> PrimaryAction.RESUME
        else -> PrimaryAction.SPEAK
    }

    /** Primary-button outcomes, so the widget never re-derives them. */
    enum class PrimaryAction { SPEAK, PAUSE, RESUME, CANCEL_DOWNLOAD, NONE }

    /**
     * Phase after a Pause tap. Engines without a real pause (`android.speech.tts`)
     * still report PAUSED - the difference is only that Repeat restarts the line
     * instead of continuing it, which the UI says in a hint.
     */
    fun phaseAfterPause(current: VoiceGuideManager.Phase): VoiceGuideManager.Phase = if (current == VoiceGuideManager.Phase.SPEAKING) VoiceGuideManager.Phase.PAUSED else current

    /** Phase after a Resume tap. */
    fun phaseAfterResume(current: VoiceGuideManager.Phase): VoiceGuideManager.Phase = if (current == VoiceGuideManager.Phase.PAUSED) VoiceGuideManager.Phase.SPEAKING else current
}
