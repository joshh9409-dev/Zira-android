package com.zira.assistant

import org.junit.Assert.*
import org.junit.Test

class ZiraPersonalizationTest {
    @Test fun relevantOlderNoteWinsEvenWhenBudgetIsShort() {
        val notes = listOf("The clamp project uses a hinged saddle", "A different unrelated design", "Recent shopping preferences")
        val result = ZiraPersonalization.relevantNotes("How is the clamp saddle designed?", notes, 48)
        assertTrue(result.contains("hinged saddle"))
        assertFalse(result.contains("shopping"))
    }
    @Test fun privateExcludedAndMemoryBounded() {
        val notes = listOf("email account", "Use electric blue", "A".repeat(500))
        val result = ZiraPersonalization.relevantNotes("blue", notes, 30)
        assertEquals("Use electric blue", result)
        assertNull(ZiraPersonalization.correction("read notifications"))
    }
}
