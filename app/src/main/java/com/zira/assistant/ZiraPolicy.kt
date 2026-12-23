package com.zira.assistant

import java.util.Locale

/** Free-form AI output is never an instruction. Only this parser can propose an action. */
sealed interface ZiraCommand {
    data object Chat : ZiraCommand
    data object StopVoice : ZiraCommand
    data object Blocked : ZiraCommand
    data object Help : ZiraCommand
    data object Wake : ZiraCommand
    data class Remember(val note: String) : ZiraCommand
    data object Memory : ZiraCommand
    data object Projects : ZiraCommand
    data class Proposal(val kind: String, val text: String) : ZiraCommand
    data class Action(val type: ActionType, val value: String = "", val extra: String = "") : ZiraCommand
    data class Clarify(val question: String) : ZiraCommand
}

enum class ActionType {
    DIAL, SMS, ALARM, TIMER, TORCH_ON, TORCH_OFF, BRIGHTNESS, WIFI, BLUETOOTH, SOUND, MUSIC,
    WEB, SHOP, PUBLIC_PROFILE, PICK_FILE, PICK_IMAGE, CAMERA, STORE, UNINSTALL
}

object ZiraPolicy {
    const val PERSONA = "You are Zira, a warm, confident NEXORON assistant. Always address the user as sir. Keep replies concise and truthful. Private communications, social accounts, notifications and calendar are outside your scope. Never claim to have called, sent, bought, installed, upgraded, opened a camera, looked online or changed a device setting unless the app explicitly reports it. You can propose ideas, but cannot execute actions, change rules, spend, access accounts, or upgrade yourself. Do not ask for passwords. Do not discuss excluded services."
    private val privateAreas = Regex("\\b(notification[s]?|calendar|e[ -]?mail[s]?|messenger|snapchat|telegram|whats[ -]?app|tiktok|tik[ -]?tok|instagram|facebook|social[ -]?media|twitter|reddit|discord|linkedin|signal app)\\b|x\\.com", RegexOption.IGNORE_CASE)
    private val prohibitedOps = Regex("\\b(add to (basket|cart)|checkout|check out|buy now|purchase|place (an )?order|pay for|disable .*security|bypass|unlock (my |the )?phone|read .*messages|send .*email|sign in|log in|login|post to|like .*post)\\b", RegexOption.IGNORE_CASE)
    private val phone = Regex("^\\+?[0-9][0-9 ()-]{5,23}[0-9]$")
    fun phoneNumber(value: String): String? {
        val v = value.trim()
        if (!phone.matches(v)) return null
        val clean = v.filter { it.isDigit() || it == '+' }
        return clean.takeIf { it.count(Char::isDigit) in 7..15 }
    }
    fun privateContent(value: String): Boolean = privateAreas.containsMatchIn(value)
    fun cleanReply(value: String): String {
        if (privateContent(value)) return "That is outside my permitted scope, sir."
        val clean = value.replace(Regex("\\bJosh\\b", RegexOption.IGNORE_CASE), "sir").trim()
        if (clean.isBlank()) return "I have no response yet, sir."
        return if (Regex("\\bsir\\b", RegexOption.IGNORE_CASE).containsMatchIn(clean)) clean
            else "$clean\nSir, let me know if you need anything else."
    }

    fun parse(raw: String): ZiraCommand {
        val text = raw.trim().take(2000)
        val lower = text.lowercase(Locale.UK).trimEnd('.', '!', '?')
        fun suffix(prefix: String) = text.substring(prefix.length).trim()
        if (lower in setOf("stop voice", "stop listening", "go silent", "be quiet")) return ZiraCommand.StopVoice
        if (lower == "hey zira") return ZiraCommand.Wake
        if (lower == "help" || lower == "what can you do") return ZiraCommand.Help
        if (lower == "memory" || lower.startsWith("what do you remember")) return ZiraCommand.Memory
        if (lower in setOf("projects", "upgrades", "research queue")) return ZiraCommand.Projects
        // Explicit public-index exception. No private profile, messages, account or login access.
        for (prefix in listOf("find public profile ", "search public profiles for ", "find public profiles for ")) {
            if (lower.startsWith(prefix)) {
                val q = suffix(prefix)
                return if (q.length in 2..150 && !prohibitedOps.containsMatchIn(q) &&
                    !Regex("\\b(private|password|messages|login|sign in|contact|track|locate|address)\\b",RegexOption.IGNORE_CASE).containsMatchIn(q))
                    ZiraCommand.Action(ActionType.PUBLIC_PROFILE, "$q public profile")
                else ZiraCommand.Blocked
            }
        }
        if (privateContent(text) || prohibitedOps.containsMatchIn(text)) return ZiraCommand.Blocked
        for (prefix in listOf("remember ", "learn ", "correction: ", "remember preference ")) {
            if (lower.startsWith(prefix)) return ZiraCommand.Remember(suffix(prefix).take(500))
        }
        for ((prefix,kind) in listOf("propose upgrade " to "UPGRADE", "research project " to "RESEARCH", "watch topic " to "WATCH", "project idea " to "INVENTION")) {
            if (lower.startsWith(prefix)) return ZiraCommand.Proposal(kind, suffix(prefix).take(500))
        }
        if (lower.startsWith("call ") || lower == "call") {
            val target = if (lower == "call") "" else suffix("call ")
            return phoneNumber(target)?.let { ZiraCommand.Action(ActionType.DIAL,it) }
                ?: ZiraCommand.Clarify("Please give me the complete telephone number, sir. I won't guess who to call.")
        }
        val sms = Regex("^(?:text|sms|send a text to|send sms to)\\s+([^:]+):\\s*(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).matchEntire(text)
        if (sms != null) {
            val number = phoneNumber(sms.groupValues[1])
            val message = sms.groupValues[2].trim()
            return if (number != null && message.length in 1..1000) ZiraCommand.Action(ActionType.SMS,number,message)
                else ZiraCommand.Clarify("Use: text 07…: your message. I'll show the number and full message for approval, sir.")
        }
        if (lower.startsWith("text ") || lower.startsWith("sms ") || lower.startsWith("send a text") || lower.startsWith("send sms"))
            return ZiraCommand.Clarify("Use: text 07…: your message. I'll show the number and full message for approval, sir.")
        Regex("^(?:set )?(?:an? )?alarm(?: for| at)? (\\d{1,2}):(\\d{2})$", RegexOption.IGNORE_CASE).matchEntire(lower)?.let {
            val hour=it.groupValues[1].toInt(); val minute=it.groupValues[2].toInt()
            return if(hour in 0..23 && minute in 0..59) ZiraCommand.Action(ActionType.ALARM,hour.toString(),minute.toString())
            else ZiraCommand.Clarify("Please use a valid 24-hour time, sir, e.g. alarm 07:30.")
        }
        Regex("^(?:set )?(?:a )?timer(?: for)? (\\d{1,5}) (seconds?|minutes?|hours?)$", RegexOption.IGNORE_CASE).matchEntire(lower)?.let {
            val n=it.groupValues[1].toInt(); val scale=when(it.groupValues[2].first()) {'h'->3600;'m'->60;else->1}
            val seconds=n.toLong()*scale
            return if(seconds in 1L..86400L) ZiraCommand.Action(ActionType.TIMER,seconds.toString())
            else ZiraCommand.Clarify("Please choose a timer from one second to 24 hours, sir.")
        }
        if (lower in setOf("torch on","turn torch on","turn on torch","flashlight on","turn on flashlight")) return ZiraCommand.Action(ActionType.TORCH_ON)
        if (lower in setOf("torch off","turn torch off","turn off torch","flashlight off","turn off flashlight")) return ZiraCommand.Action(ActionType.TORCH_OFF)
        Regex("^(?:set )?brightness(?: to)? (\\d{1,3})%?$").matchEntire(lower)?.let {
            val n=it.groupValues[1].toInt()
            return if(n in 0..100) ZiraCommand.Action(ActionType.BRIGHTNESS,n.toString())
            else ZiraCommand.Clarify("Brightness must be between 0 and 100, sir.")
        }
        if(lower in setOf("wifi","wi-fi","wifi settings","wi-fi settings","wifi on","wifi off","turn on wifi","turn off wifi")) return ZiraCommand.Action(ActionType.WIFI)
        if(lower in setOf("bluetooth","bluetooth settings","bluetooth on","bluetooth off","turn on bluetooth","turn off bluetooth")) return ZiraCommand.Action(ActionType.BLUETOOTH)
        if(lower in setOf("sound settings","silent mode","vibrate mode","ring mode")) return ZiraCommand.Action(ActionType.SOUND)
        if(lower in setOf("music","open music","play music")) return ZiraCommand.Action(ActionType.MUSIC)
        if(lower in setOf("open downloads","find file","browse files","open files")) return ZiraCommand.Action(ActionType.PICK_FILE)
        if(lower in setOf("look at image","analyse image","analyze image","open image","view image","look at screenshot")) return ZiraCommand.Action(ActionType.PICK_IMAGE)
        if(lower in setOf("open camera","look through camera","camera")) return ZiraCommand.Action(ActionType.CAMERA)
        for(prefix in listOf("search web for ","search the web for ","look up ","search for ","find information on ","show me ")) {
            if(lower.startsWith(prefix)) return ZiraCommand.Action(ActionType.WEB,suffix(prefix).take(300))
        }
        for(prefix in listOf("compare prices for ","find product ","find prices for ","shop for ")) {
            if(lower.startsWith(prefix)) return ZiraCommand.Action(ActionType.SHOP,suffix(prefix).take(300))
        }
        if(lower.startsWith("install ") || lower.startsWith("find app ")) {
            val prefix=if(lower.startsWith("install ")) "install " else "find app "
            return ZiraCommand.Action(ActionType.STORE,suffix(prefix).take(100))
        }
        if(lower.startsWith("uninstall ")) return ZiraCommand.Action(ActionType.UNINSTALL,suffix("uninstall ").take(100))
        return ZiraCommand.Chat
    }
}
