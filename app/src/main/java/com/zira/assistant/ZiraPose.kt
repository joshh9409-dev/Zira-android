package com.zira.assistant

import java.util.Locale

/** Only visual state. Selecting a pose cannot enable audio, camera or device commands. */
enum class ZiraPose(val label:String,val clip:String) {
    AUTO("Automatic","Zira_Idle"),
    STAND("Relaxed standing","Zira_Idle"),
    HIPS("Hands on hips","Zira_Hands_On_Hips"),
    SEATED("Seated, knees raised","Zira_Seated"),
    KNEEL("Upright kneeling","Zira_Kneeling"),
    CROUCH("Crouch","Zira_Crouch"),
    GESTURE("Open-hand greeting","Zira_Gesture"),
    LISTEN("Listening","Zira_Listening"),
    THINK("Thinking","Zira_Thinking"),
    SPEAK("Conversational gesture","Zira_Speaking");

    val floorPose:Boolean get()=this in setOf(SEATED,KNEEL,CROUCH)
    companion object {
        fun resolve(manual:ZiraPose,status:String,busy:Boolean,voiceActive:Boolean):ZiraPose {
            if(manual!=AUTO)return manual
            return when {
                status.startsWith("AI UNAVAILABLE")->STAND
                busy || status.startsWith("THINKING")->THINK
                status.startsWith("SPEAKING")->SPEAK
                voiceActive->LISTEN
                else->STAND
            }
        }
        fun parse(input:String):ZiraPose?=when(input.trim().lowercase(Locale.UK).trimEnd('.','!','?')) {
            "pose auto","automatic pose","auto pose","automatic poses"->AUTO
            "stand","stand up","pose stand","relax","relaxed standing"->STAND
            "hands on hips","pose hands on hips"->HIPS
            "sit","sit down","pose seated","pose sit"->SEATED
            "kneel","kneel down","pose kneel"->KNEEL
            "crouch","crouch down","pose crouch"->CROUCH
            "pose gesture","open hand greeting","wave","show gesture"->GESTURE
            "pose listen"->LISTEN
            "pose think"->THINK
            "pose speak"->SPEAK
            else->null
        }
        fun fadeSeconds(from:ZiraPose,to:ZiraPose):Float =
            if(from.floorPose||to.floorPose) 1.35f else .65f
    }
}
