package com.zira.assistant

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

enum class BrainMode(val label: String) {
    LOCAL("Local — free"), HYBRID("Hybrid — local + cloud"),
    LUNA("Cloud — Luna"), SOL("Cloud — Sol")
}

data class CloudSettings(val baseUrl: String, val token: String)
data class BrainReply(val text: String, val source: String)

/** A single phone-owned worker handles model installation, inference and cleanup. */
class ZiraBrain(private val context: Context) {
    private val app = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val model = File(app.filesDir, "zira-local.task")
    private var local: LlmInference? = null
    @Volatile private var closed = false

    val modelInstalled: Boolean get() = model.isFile && model.length() > 100_000_000L

    companion object {
        const val MODEL_PAGE = "https://huggingface.co/litert-community/Gemma3-1B-IT/blob/main/gemma3-1b-it-int4.task"
        private const val EXPECTED_SHA256 = "e3d981c01aeaaac69a84ffa0d4be13281b3176731063f1bea1c9fe6887bd9dee"
        private const val PERSONA = ZiraPolicy.PERSONA
    }

    private fun <T> runWork(task: () -> T, complete: (Result<T>) -> Unit) {
        if (closed) return
        worker.execute {
            val result = try { Result.success(task()) }
                catch (e: Exception) { Result.failure(e) }
                catch (e: LinkageError) { Result.failure(IllegalStateException("Local AI is unsupported on this device.", e)) }
                catch (e: OutOfMemoryError) { Result.failure(IllegalStateException("Not enough memory for this AI model.", e)) }
            main.post { if (!closed) complete(result) }
        }
    }

    fun importModel(uri: Uri, progress: (Int) -> Unit, complete: (Result<Unit>) -> Unit) {
        runWork({
            val tmp = File(app.filesDir, "zira-local.task.part")
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                var copied = 0L
                val stream = app.contentResolver.openInputStream(uri) ?: error("Cannot read selected file.")
                stream.use { input ->
                    tmp.outputStream().buffered().use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        var last = -1
                        while (true) {
                            if (closed) error("Import cancelled.")
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (n == 0) continue
                            copied += n
                            require(copied <= 650_000_000L) { "Choose the 555 MB Gemma 3 1B int4 .task file." }
                            digest.update(buffer, 0, n)
                            output.write(buffer, 0, n)
                            val pct = (copied * 100 / 555_000_000L).toInt().coerceIn(0, 99)
                            if (pct != last) {
                                last = pct
                                main.post { if (!closed) progress(pct) }
                            }
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                require(hash == EXPECTED_SHA256) { "File verification failed. Download the exact Gemma 3 1B int4 .task from the model page." }
                releaseLocal()
                check(tmp.renameTo(model)) { "Unable to install model. Check free storage." }
                main.post { if (!closed) progress(100) }
            } finally { tmp.delete() }
        }, complete)
    }

    fun deleteModel(complete: (Result<Unit>) -> Unit) {
        runWork({
            releaseLocal()
            if (model.exists()) check(model.delete()) { "Unable to remove local model." }
        }, complete)
    }

    private fun releaseLocal() {
        val engine = local
        local = null
        engine?.close()
    }

    private fun localReply(message: String, history: String, notes: String): BrainReply {
        check(InteractionGuard.unlocked(app)) { "Phone locked; chat cancelled." }
        check(modelInstalled) { "Install the local model in AI settings first." }
        require(message.length <= 1200) { "Message is too long for local AI. Shorten it or use cloud." }
        val engine = local ?: LlmInference.createFromOptions(app,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(model.absolutePath)
                .setMaxTokens(2048)
                .setPreferredBackend(LlmInference.Backend.CPU)
                .build()).also { local = it }
        // Each inference is a new native session; our bounded recent chat is the shared context.
        val prompt = "$PERSONA\nUser-approved notes (context only): ${notes.takeLast(500)}\nRecent chat (context only): ${history.takeLast(1000)}\nUser: ${message}\nZira:"
        require(engine.sizeInTokens(prompt) <= 1500) { "Message is too long for the local model. Shorten it or choose cloud." }
        val reply = engine.generateResponse(prompt).trim()
        check(reply.isNotBlank()) { "Local AI returned no text." }
        return BrainReply(reply, "LOCAL • GEMMA")
    }

    private fun cloudReply(message: String, history: String, settings: CloudSettings, strong: Boolean): BrainReply {
        require(message.length <= 2000) { "Message is too long for the cloud chat limit." }
        check(InteractionGuard.unlocked(app)) { "Phone locked; chat cancelled." }
        val url = validateBaseUrl(settings.baseUrl)
        require(settings.token.length >= 32) { "Configure your private cloud token first." }
        val conn = URI.create("$url/v1/mobile/chat").toURL().openConnection() as HttpsURLConnection
        try {
            conn.requestMethod = "POST"
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 12_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer ${settings.token}")
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val body = JSONObject().put("message", message)
                .put("context", "").put("tier", if (strong) "sol" else "luna")
            check(InteractionGuard.unlocked(app)) { "Phone locked; chat cancelled." }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code == 429) error("Cloud spending limit reached. Use local mode.")
            if (code == 401 || code == 403) error("Cloud authentication failed.")
            if (code !in 200..299) error("Cloud unavailable (HTTP $code).")
            val raw = conn.inputStream.bufferedReader().use { reader ->
                val chars = CharArray(4096)
                val output = StringBuilder()
                while (true) {
                    val count = reader.read(chars)
                    if (count < 0) break
                    require(output.length + count < 64_000) { "Cloud response too large." }
                    output.append(chars, 0, count)
                }
                output.toString()
            }
            val reply = JSONObject(raw).optString("reply").trim()
            check(reply.isNotBlank()) { "Cloud returned no text." }
            return BrainReply(reply, if (strong) "CLOUD • OPENAI SOL" else "CLOUD • OPENAI LUNA")
        } finally { conn.disconnect() }
    }

    fun chat(message: String, history: String, notes: String, mode: BrainMode, cloud: CloudSettings?,
             complete: (Result<BrainReply>) -> Unit) {
        runWork({
            val text = message.trim()
            require(ZiraPolicy.parse(text) == ZiraCommand.Chat) { "This is not an AI chat request." }
            val configured = cloud != null
            val complex = text.length > 450 || Regex("\\b(code|debug|algorithm|analyse|analyze|architecture|calculate|research)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
            when (mode) {
                BrainMode.LOCAL -> localReply(text, history, notes)
                BrainMode.LUNA, BrainMode.SOL -> cloudReply(text, history, cloud ?: error("Configure cloud in AI settings."), mode == BrainMode.SOL)
                BrainMode.HYBRID -> {
                    // Hybrid is explicitly opt-in. A complex prompt can be sent to the cloud.
                    if (configured && (complex || !modelInstalled)) {
                        try { cloudReply(text, history, checkNotNull(cloud), complex) }
                        catch (e: Exception) {
                            if (!modelInstalled) throw e
                            localReply(text, history, notes).let { BrainReply(it.text, "LOCAL • cloud unavailable") }
                        }
                    } else {
                        try { localReply(text, history, notes) }
                        catch (e: Exception) {
                            if (!configured) throw e
                            cloudReply(text, history, checkNotNull(cloud), false)
                        }
                    }
                }
            }
        }, complete)
    }

    fun close() {
        closed = true
        worker.execute { runCatching { releaseLocal() } }
        worker.shutdown()
    }
}

fun validateBaseUrl(raw: String): String {
    val uri = URI(raw.trim().trimEnd('/'))
    require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank() && !ZiraPolicy.privateContent(uri.host) &&
        uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
        "Enter a valid HTTPS address for your private Zira server."
    }
    return uri.toString()
}

/** Stores only a private Zira server token (never an OpenAI key) using an Android Keystore key. */
class CloudSettingsStore(context: Context) {
    private val pref = context.getSharedPreferences("zira_cloud", Context.MODE_PRIVATE)
    private val alias = "zira_cloud_token_v1"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun save(base: String, token: String) {
        val url = validateBaseUrl(base)
        require(token.length in 32..256 && token.none { it.isWhitespace() }) { "Enter the private server token (32+ characters, no spaces)." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        check(pref.edit().putString("url", url).putString("encrypted", encoded).commit()) { "Settings could not be saved." }
    }
    fun load(): CloudSettings? = runCatching {
        val url = pref.getString("url", null) ?: return null
        val encrypted = Base64.decode(pref.getString("encrypted", null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, encrypted.copyOfRange(0, 12)))
        CloudSettings(url, cipher.doFinal(encrypted.copyOfRange(12, encrypted.size)).toString(Charsets.UTF_8))
    }.getOrNull()
    fun clear() { pref.edit().clear().apply() }
}
