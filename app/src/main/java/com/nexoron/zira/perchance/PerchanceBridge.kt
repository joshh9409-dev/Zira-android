package com.nexoron.zira.perchance

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.ClipData
import android.content.ClipboardManager

/**
 * Perchance hand-off bridge.
 *
 * This does not automate Perchance or bypass its website controls.
 * It copies the prompt and opens the public generator page. The user
 * completes generation in Perchance, then imports the resulting image.
 */
object PerchanceBridge {
    const val GENERATOR_URL = "https://perchance.org/ai-text-to-image-generator"

    fun copyPrompt(context: Context, prompt: String) {
        require(prompt.isNotBlank()) { "Prompt cannot be blank." }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Zira image prompt", prompt))
    }

    fun openGenerator(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(GENERATOR_URL))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun sharePrompt(context: Context, prompt: String) {
        require(prompt.isNotBlank()) { "Prompt cannot be blank." }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, prompt)
        }
        context.startActivity(Intent.createChooser(send, "Send Zira's prompt to…")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
