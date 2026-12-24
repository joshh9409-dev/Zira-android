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
import java.io.InputStream
import android.os.StatFs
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
    private val modelPrefs = app.getSharedPreferences("zira_model", Context.MODE_PRIVATE)
    private val isQwen get() = modelPrefs.getString("model_type", "gemma") == "qwen"
    val modelName: String get() = if (!modelInstalled) "Not installed" else if (isQwen) "Qwen 2.5 0.5B" else "Gemma 3 1B"
    @Volatile private var cancelModelTransfer = false
    private var local: LlmInference? = null
    @Volatile private var closed = false

    val modelInstalled: Boolean get() = model.isFile && model.length() > 100_000_000L

    companion object {
        const val MODEL_PAGE = "https://huggingface.co/litert-community/Gemma3-1B-IT/blob/main/gemma3-1b-it-int4.task"
        const val QWEN_PAGE = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/blob/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        private const val QWEN_URL = "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"
        private const val QWEN_SHA256 = "e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2"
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

    /** Explicit one-tap public model download. No prompts, account, token or personal data sent. */
    fun downloadModel(progress: (Int) -> Unit, complete: (Result<Unit>) -> Unit) {
        cancelModelTransfer = false
        runWork({
            require(StatFs(app.filesDir.absolutePath).availableBytes > 700_000_000L) { "Free at least 700 MB first." }
            var url = URI.create(QWEN_URL)
            var conn: HttpsURLConnection? = null
            try {
                var connected = false
                repeat(8) {
                    if (!connected) {
                        check(!closed && !cancelModelTransfer) { "Download cancelled." }
                        require(url.scheme == "https" && url.userInfo == null && url.host != null) { "Unsafe model download redirect." }
                        val next = url.toURL().openConnection() as HttpsURLConnection
                        conn = next
                        next.instanceFollowRedirects = false
                        next.connectTimeout = 20_000
                        next.readTimeout = 45_000
                        val code = next.responseCode
                        if (code in 300..399) {
                            val location = next.getHeaderField("Location") ?: error("Invalid download redirect.")
                            url = url.resolve(location)
                            next.disconnect()
                            conn = null
                        } else {
                            require(code == 200) { "Model download failed (HTTP $code). Try again on Wi-Fi." }
                            connected = true
                        }
                    }
                }
                check(connected) { "Too many download redirects." }
                val source = checkNotNull(conn)
                saveModel(source.inputStream, progress, "qwen")
            } finally { conn?.disconnect() }
        }, complete)
    }

    fun cancelModelDownload() { cancelModelTransfer = true }

    fun importModel(uri: Uri, progress: (Int) -> Unit, complete: (Result<Unit>) -> Unit) {
        cancelModelTransfer = false
        runWork({
            require(StatFs(app.filesDir.absolutePath).availableBytes > 700_000_000L) { "Free at least 700 MB first." }
            val stream = app.contentResolver.openInputStream(uri) ?: error("Cannot read selected file.")
            saveModel(stream, progress, null)
        }, complete)
    }

    private fun saveModel(stream: InputStream, progress: (Int) -> Unit, requiredKind: String?) {
        val tmp = File(app.filesDir, "zira-local.task.part")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            var copied = 0L
            stream.use { input ->
                tmp.outputStream().buffered().use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var last = -1
                    while (true) {
                        check(!closed && !cancelModelTransfer) { "Model transfer cancelled." }
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        copied += n
                        require(copied <= 650_000_000L) { "Choose the supported Qwen or Gemma .task file." }
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                        val pct = (copied * 100 / 547_000_000L).toInt().coerceIn(0, 99)
                        if (pct != last) {
                            last = pct
                            main.post { if (!closed) progress(pct) }
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val kind = when (hash) {
                QWEN_SHA256 -> "qwen"
                EXPECTED_SHA256 -> "gemma"
                else -> error("File verification failed. Only the two official model files are accepted.")
            }
            require(requiredKind == null || requiredKind == kind) { "Unexpected model file." }
            check(!closed && !cancelModelTransfer) { "Model transfer cancelled." }
            releaseLocal()
            // Atomic replacement within the same directory; a failed transfer never overwrites the installed model.
            check(tmp.renameTo(model)) { "Unable to install model. Check free storage." }
            check(modelPrefs.edit().putString("model_type", kind).commit()) { "Model metadata could not be saved." }
            main.post { if (!closed) progress(100) }
        } finally { tmp.delete() }
    }

    fun deleteModel(complete: (Result<Unit>) -> Unit) {
        runWork({
            releaseLocal()
            if (model.exists()) check(model.delete()) { "Unable to remove local model." }
            modelPrefs.edit().clear().apply()
        }, complete)
    }

    private fun releaseLocal() {
        val engine = local
        local = null
        engine?.close()
    }

    private fun localReply(message: String, history: String, notes: String, tone: ZiraTone): BrainReply {
        check(InteractionGuard.unlocked(app)) { "Phone locked; chat cancelled." }
        check(modelInstalled) { "Install the local model in AI settings first." }
        require(message.length <= 1200) { "Message is too long for local AI. Shorten it or use cloud." }
        val engine = local ?: LlmInference.createFromOptions(app,
            LlmInference.LlmInferenceOptions.builder()
                .setModelPath(model.absolutePath)
                .setMaxTokens(if (isQwen) 1280 else 2048)
                .setPreferredBackend(LlmInference.Backend.CPU)
                .build()).also { local = it }
        // Keep whole recent turns and progressively shrink context to leave room for the response.
        val tokenBudget = if (isQwen) 900 else 1500
        var recent = history.takeLast(3500)
        var approvedNotes = notes.take(900)
        fun makePrompt() = "$PERSONA\nSelected personality: ${tone.prompt}\nUser-approved notes (context only): $approvedNotes\nRecent chat (context only): $recent\nUser: $message\nZira:"
        var prompt = makePrompt()
        while (engine.sizeInTokens(prompt) > tokenBudget && recent.isNotEmpty()) {
            recent = recent.drop((recent.length / 3).coerceAtLeast(1))
                .let { chunk -> chunk.substringAfter("\nUser: ", "").let { if (it.isEmpty()) "" else "User: $it" } }
            prompt = makePrompt()
        }
        while (engine.sizeInTokens(prompt) > tokenBudget && approvedNotes.isNotEmpty()) {
            approvedNotes = approvedNotes.substringBeforeLast("\n", "")
            prompt = makePrompt()
        }
        require(engine.sizeInTokens(prompt) <= tokenBudget) { "Message is too long for this local model. Try a shorter one." }
        val reply = engine.generateResponse(prompt).trim()
        check(reply.isNotBlank()) { "Local AI returned no text." }
        return BrainReply(reply, if(isQwen) "LOCAL • QWEN" else "LOCAL • GEMMA")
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
                .put("context", history.takeLast(2500).takeUnless { ZiraPolicy.privateContent(it) }.orEmpty()).put("tier", if (strong) "sol" else "luna")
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

    fun chat(message: String, history: String, notes: String, mode: BrainMode, cloud: CloudSettings?, cloudHistory: Boolean = false, tone: ZiraTone = ZiraTone.NATURAL,
             complete: (Result<BrainReply>) -> Unit) {
        runWork({
            val text = message.trim()
            require(ZiraPolicy.parse(text) == ZiraCommand.Chat) { "This is not an AI chat request." }
            val configured = cloud != null
            val sharedHistory = if (cloudHistory) history else ""
            val complex = text.length > 450 || Regex("\\b(code|debug|algorithm|analyse|analyze|architecture|calculate|research)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
            when (mode) {
                BrainMode.LOCAL -> localReply(text, history, notes, tone)
                BrainMode.LUNA, BrainMode.SOL -> cloudReply(text, sharedHistory, cloud ?: error("Configure cloud in AI settings."), mode == BrainMode.SOL)
                BrainMode.HYBRID -> {
                    // Hybrid is explicitly opt-in. A complex prompt can be sent to the cloud.
                    if (configured && (complex || !modelInstalled)) {
                        try { cloudReply(text, sharedHistory, checkNotNull(cloud), complex) }
                        catch (e: Exception) {
                            if (!modelInstalled) throw e
                            localReply(text, history, notes, tone).let { BrainReply(it.text, "LOCAL • cloud unavailable") }
                        }
                    } else {
                        try { localReply(text, history, notes, tone) }
                        catch (e: Exception) {
                            if (!configured) throw e
                            cloudReply(text, sharedHistory, checkNotNull(cloud), false)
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
