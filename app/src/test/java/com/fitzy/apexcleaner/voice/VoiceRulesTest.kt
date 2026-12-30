package com.fitzy.apexcleaner.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRulesTest {
    @Test fun swipeMustGoInwardAndSideways() {
        assertTrue(VoiceRules.isInwardSwipe(-60f, 10f, 40f))
        assertFalse(VoiceRules.isInwardSwipe(-20f, 0f, 40f))
        assertFalse(VoiceRules.isInwardSwipe(-60f, 90f, 40f))
        assertFalse(VoiceRules.isInwardSwipe(60f, 0f, 40f))
    }

    @Test fun insertsAtCursorWithSpacing() {
        assertEquals("hello world" to 11, VoiceRules.insert("hello", 5, 5, "world"))
        assertEquals("say hi now" to 6, VoiceRules.insert("say yo now", 4, 6, "hi"))
        assertEquals("hi" to 2, VoiceRules.insert("", -1, -1, "hi"))
        assertEquals("a b" to 3, VoiceRules.insert("a ", -1, -1, "b"))
    }

    @Test fun talkKeys() {
        assertTrue(VoiceRules.isTalkKey(84, 0)) // search
        assertTrue(VoiceRules.isTalkKey(231, 0)) // voice assist
        assertFalse(VoiceRules.isTalkKey(84, 191))
        assertTrue(VoiceRules.isTalkKey(191, 191))
        assertFalse(VoiceRules.canAssign(4)) // back
        assertFalse(VoiceRules.canAssign(VoiceRules.keyId(0, 0)))
        assertTrue(VoiceRules.canAssign(VoiceRules.keyId(0, 240)))
    }

    @Test fun spokenPunctuationBecomesMarks() {
        assertEquals("Hi, are you there? Yes.", VoiceRules.punctuate("Hi comma are you there question mark yes full stop"))
        assertEquals("one\nTwo\n\nThree!", VoiceRules.punctuate("one new line two new paragraph three exclamation mark"))
        assertEquals("the commander ate a newline", VoiceRules.punctuate("the commander ate a newline"))
    }

    @Test fun noSpaceBeforeAMark() {
        assertEquals(", and", VoiceRules.spaced("word", ", and"))
        assertEquals("\nNext", VoiceRules.spaced("word", "\nNext"))
    }
}
