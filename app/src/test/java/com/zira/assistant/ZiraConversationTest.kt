package com.zira.assistant

import org.junit.Assert.*
import org.junit.Test

class ZiraConversationTest {
    @Test fun wholeRecentTurnsAndOrder() {
        val turns = listOf(ZiraChatTurn("My project is a clamp","Good, sir"), ZiraChatTurn("What is my project?","A clamp, sir"))
        val context = ZiraConversation.context(turns,200)
        assertTrue(context.contains("My project is a clamp"))
        assertTrue(context.endsWith("A clamp, sir"))
        assertEquals("User: What is my project?\nZira: A clamp, sir", ZiraConversation.context(turns,55))
    }
    @Test fun privateAndActionCommandsNeverIncluded() {
        val turns=listOf(ZiraChatTurn("read WhatsApp","No"),ZiraChatTurn("call 07123456789","Review call"), ZiraChatTurn("hello","Hello, sir"))
        assertEquals(listOf(ZiraChatTurn("hello","Hello, sir")),ZiraConversation.safeTurns(turns))
    }
    @Test fun historyIsBounded() {
        val turns=(1..30).map { ZiraChatTurn("Question $it","Answer $it, sir") }
        assertEquals(24,ZiraConversation.safeTurns(turns).size)
        assertTrue(ZiraConversation.context(turns,100).length<=100)
        assertEquals("Sir, Hello",ZiraPolicy.cleanReply("Hello"))
    }
}
