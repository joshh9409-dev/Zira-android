package com.zira.assistant

import org.junit.Assert.*
import org.junit.Test

class ZiraPolicyTest {
    @Test fun privateAreasDenied() {
        for(query in listOf("read notifications","open my calendar","check email","read WhatsApp","open TikTok",
            "show my Snapchat","open Messenger","open Telegram","search my Facebook","add to basket","buy now","unlock my phone",
            "purchase this","text 07123456789: Open WhatsApp")) {
            assertEquals(query,ZiraCommand.Blocked,ZiraPolicy.parse(query))
        }
    }
    @Test fun publicLookupRequiresExplicitPublicPrefix() {
        assertEquals(ActionType.PUBLIC_PROFILE,(ZiraPolicy.parse("find public profile Jane Doe") as ZiraCommand.Action).type)
        assertEquals(ZiraCommand.Blocked,ZiraPolicy.parse("find public profile private messages"))
        assertEquals(ZiraCommand.Blocked,ZiraPolicy.parse("open my Instagram"))
    }
    @Test fun callAndSmsRequireExactRecipientAndMessage() {
        assertEquals(ZiraCommand.Action(ActionType.DIAL,"+447123456789"),ZiraPolicy.parse("call +44 7123 456789"))
        assertTrue(ZiraPolicy.parse("call Alex") is ZiraCommand.Clarify)
        assertEquals(ZiraCommand.Action(ActionType.SMS,"07123456789","On my way"),ZiraPolicy.parse("text 07123456789: On my way"))
        assertTrue(ZiraPolicy.parse("text Alex hello") is ZiraCommand.Clarify)
    }
    @Test fun localControlsAndVoice() {
        assertEquals(ZiraCommand.Action(ActionType.ALARM,"7","30"),ZiraPolicy.parse("alarm 07:30"))
        assertEquals(ZiraCommand.Action(ActionType.TIMER,"300"),ZiraPolicy.parse("timer 5 minutes"))
        assertEquals(ZiraCommand.Action(ActionType.BRIGHTNESS,"60"),ZiraPolicy.parse("brightness 60"))
        assertEquals(ZiraCommand.StopVoice,ZiraPolicy.parse("stop listening"))
        assertEquals(ZiraCommand.Wake,ZiraPolicy.parse("Hey Zira"))
        assertTrue(ZiraPolicy.parse("brightness 120") is ZiraCommand.Clarify)
    }
    @Test fun aiCannotTurnTextIntoActionWithoutExplicitParser() {
        assertEquals(ZiraCommand.Chat,ZiraPolicy.parse("Can you explain what a light is?"))
        assertTrue(ZiraPolicy.cleanReply("Hello Josh").contains("sir"))
        assertFalse(ZiraPolicy.cleanReply("Check WhatsApp").contains("WhatsApp"))
        assertEquals(ZiraCommand.Proposal("UPGRADE","test a new avatar"),ZiraPolicy.parse("propose upgrade test a new avatar"))
        assertEquals(ZiraCommand.Remember("I like blue"),ZiraPolicy.parse("remember I like blue"))
    }
}
