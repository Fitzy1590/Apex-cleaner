package com.fitzy.apexcleaner.voice

import android.view.KeyEvent
import kotlin.math.abs

/** The decisions behind voice typing, kept free of Android services so they are unit-tested. */
object VoiceRules {
    /** A swipe from the right edge: moved left far enough, and more sideways than up or down. */
    fun isInwardSwipe(dx: Float, dy: Float, minPx: Float) = -dx >= minPx && -dx > abs(dy)

    /** Adds a space before [spoken] when it would otherwise run into the text before the cursor. */
    fun spaced(before: CharSequence?, spoken: String): String {
        val last = before?.lastOrNull() ?: return spoken
        if (spoken.firstOrNull()?.let { it in ".,?!\n" } == true) return spoken
        return if (last.isWhitespace() || last in "([{\"'/@#") spoken else " $spoken"
    }

    private val MARKS = listOf("new paragraph" to "\n\n", "new line" to "\n", "full stop" to ".", "question mark" to "?", "exclamation mark" to "!", "comma" to ",")
    private val MARK = Regex("\\s*\\b(${MARKS.joinToString("|") { it.first }})\\b", RegexOption.IGNORE_CASE)

    /** Turns spoken punctuation ("comma", "full stop", "new line") into the mark, with a capital after a sentence or line. */
    fun punctuate(spoken: String): String = MARK.replace(spoken) { m -> MARKS.first { it.first.equals(m.groupValues[1], true) }.second }
        .replace(Regex("\n[ \t]+"), "\n")
        .replace(Regex("([.?!]\\s+|\n)(\\p{Ll})")) { it.groupValues[1] + it.groupValues[2].uppercase() }

    /** The box's new text and cursor position after typing [spoken] over the selection (end of text if there is none). */
    fun insert(current: String, selStart: Int, selEnd: Int, spoken: String): Pair<String, Int> {
        val known = selStart in 0..current.length && selEnd in 0..current.length
        val from = if (known) minOf(selStart, selEnd) else current.length
        val to = if (known) maxOf(selStart, selEnd) else current.length
        val add = spaced(current.substring(0, from), spoken)
        return current.substring(0, from) + add + current.substring(to) to from + add.length
    }

    /** Keys that must keep working, so they can never be taken over as the talk button. */
    private val NEEDED = setOf(
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
    )
    private val MIC = setOf(KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST)

    /** A remote button as one number: its key code, or minus its scan code when Android has no name for it. 0 = unusable. */
    fun keyId(keyCode: Int, scanCode: Int) = if (keyCode != KeyEvent.KEYCODE_UNKNOWN) keyCode else -scanCode
    fun canAssign(id: Int) = id != 0 && id !in NEEDED

    /** True for the chosen button, or for the microphone keys when none has been chosen. */
    fun isTalkKey(id: Int, chosen: Int) = if (chosen != 0) id == chosen else id in MIC
}
