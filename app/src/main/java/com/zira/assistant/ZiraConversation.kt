package com.zira.assistant

data class ZiraChatTurn(val user: String, val zira: String)

/** Recent user-visible dialogue only; no command logs, contacts, photos, or inferred memories. */
object ZiraConversation {
    fun safeTurns(turns: List<ZiraChatTurn>): List<ZiraChatTurn> = turns.asSequence()
        .filter { it.user.isNotBlank() && it.zira.isNotBlank() && ZiraPolicy.parse(it.user) == ZiraCommand.Chat &&
            !ZiraPolicy.privateContent(it.zira) }
        .map { ZiraChatTurn(it.user.take(2000),it.zira.take(3000)) }.toList().takeLast(24)

    fun context(turns: List<ZiraChatTurn>, maxChars: Int): String {
        val result=mutableListOf<String>()
        var size=0
        for (turn in safeTurns(turns).asReversed()) {
            val line="User: ${turn.user}\nZira: ${turn.zira}"
            if (size+line.length+1>maxChars) break
            result.add(line);size+=line.length+1
        }
        return result.asReversed().joinToString("\n")
    }
}
