package com.zira.assistant
import org.junit.Assert.*
import org.junit.Test

class ZiraPoseTest {
    @Test fun mapsOnlyExactPoseCommands() {
        assertEquals(ZiraPose.SEATED,ZiraPose.parse("Sit down!"))
        assertEquals(ZiraPose.KNEEL,ZiraPose.parse("kneel"))
        assertEquals(ZiraPose.CROUCH,ZiraPose.parse("crouch"))
        assertEquals(ZiraPose.HIPS,ZiraPose.parse("hands on hips"))
        assertEquals(ZiraPose.STAND,ZiraPose.parse("stand up"))
        assertEquals(ZiraPose.AUTO,ZiraPose.parse("pose auto"))
        assertNull(ZiraPose.parse("call my friend and stand up"))
        assertNull(ZiraPose.parse("send a text"))
    }
    @Test fun automaticStatesDoNotOverrideManualSelection() {
        assertEquals(ZiraPose.THINK,ZiraPose.resolve(ZiraPose.AUTO,"THINKING",true,false))
        assertEquals(ZiraPose.SPEAK,ZiraPose.resolve(ZiraPose.AUTO,"SPEAKING",false,true))
        assertEquals(ZiraPose.LISTEN,ZiraPose.resolve(ZiraPose.AUTO,"READY",false,true))
        assertEquals(ZiraPose.STAND,ZiraPose.resolve(ZiraPose.AUTO,"READY",false,false))
        assertEquals(ZiraPose.SEATED,ZiraPose.resolve(ZiraPose.SEATED,"SPEAKING",false,true))
        assertTrue(ZiraPose.fadeSeconds(ZiraPose.STAND,ZiraPose.CROUCH)>ZiraPose.fadeSeconds(ZiraPose.STAND,ZiraPose.HIPS))
    }
}
