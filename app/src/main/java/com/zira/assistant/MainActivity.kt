package com.zira.assistant

import android.os.Bundle
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("zira_private", MODE_PRIVATE) }
    private val messages = mutableStateListOf<Pair<String,String>>()
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf("Ready")
    private var voiceReady by mutableStateOf(false)
    private var speech: TextToSpeech? = null
    private var voiceReply = false
    private var photo by mutableStateOf<String?>(null)
    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == RESULT_OK && !words.isNullOrBlank()) send(words, true)
    }
    private val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val mime = contentResolver.getType(uri) ?: ""
                require(mime in listOf("image/jpeg","image/png","image/webp","image/gif"))
                val bytes = contentResolver.openInputStream(uri)?.use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= 4 * 1024 * 1024)
                        out.write(buffer,0,n)
                    }
                    out.toByteArray()
                } ?: error("Cannot read image")
                photo = "data:" + mime + ";base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                status = "Photo attached for next message"
            } catch (e: Exception) { status = "Choose a supported image under 4 MB" }
        }
    }
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (ks.getKey("zira_api", null) as? SecretKey) ?: KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("zira_api", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun saveSecret(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key())
        prefs.edit().putString("api",Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()),Base64.NO_WRAP)).apply()
    }
    private fun secret(): String {
        return try {
            val raw = Base64.decode(prefs.getString("api","") ?: "",Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,raw.copyOfRange(0,12)))
            String(cipher.doFinal(raw.copyOfRange(12,raw.size)))
        } catch (e: Exception) { "" }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val history = JSONArray(prefs.getString("history","[]"))
            for (i in 0 until history.length()) {
                val item = history.getJSONObject(i)
                messages.add(item.getString("role") to item.getString("content"))
            }
        } catch (_: Exception) {}
        speech = TextToSpeech(this) { result -> voiceReady = result == TextToSpeech.SUCCESS }
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF55CFFF))) { Screen() } }
    }
    private fun persist() {
        val array = JSONArray()
        messages.takeLast(60).forEach { (role,content) -> array.put(JSONObject().put("role",role).put("content",content)) }
        prefs.edit().putString("history",array.toString()).apply()
    }
    private fun send(text: String, spoken: Boolean = false) {
        if (busy || text.isBlank()) return
        val api = secret()
        if (api.isBlank()) { status = "Enter your OpenAI API key in Settings first"; return }
        val attachment = photo
        photo = null
        messages.add("user" to text)
        persist()
        val history = messages.takeLast(30).toList()
        busy = true
        status = "Thinking"
        Thread {
            var connection: HttpsURLConnection? = null
            try {
                val input = JSONArray()
                history.forEachIndexed { index, pair ->
                    val (role, content) = pair
                    val value = if (index == history.lastIndex && attachment != null) JSONArray()
                        .put(JSONObject().put("type","input_text").put("text",content))
                        .put(JSONObject().put("type","input_image").put("image_url",attachment))
                        else content
                    input.put(JSONObject().put("role",role).put("content",value))
                }
                val body = JSONObject().put("model","gpt-4.1-mini")
                    .put("instructions","You are Zira, Josh's confident, witty, feminine personal AI assistant. Respond naturally, remember the supplied conversation, be honest about capabilities. Never claim to have performed external actions. Ask for approval before consequential actions. Do not reveal private notification contents. Do not invent memories.")
                    .put("input",input).put("store",false)
                val conn = URL("https://api.openai.com/v1/responses").openConnection() as HttpsURLConnection
                connection = conn
                conn.requestMethod = "POST"
                conn.connectTimeout = 20000
                conn.readTimeout = 90000
                conn.doOutput = true
                conn.setRequestProperty("Authorization","Bearer " + api)
                conn.setRequestProperty("Content-Type","application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = conn.responseCode
                if (code !in 200..299) error("AI service returned HTTP " + code)
                val output = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONArray("output")
                val answer = StringBuilder()
                for (i in 0 until output.length()) {
                    val parts = output.getJSONObject(i).optJSONArray("content") ?: continue
                    for (j in 0 until parts.length()) {
                        val part = parts.getJSONObject(j)
                        if (part.optString("type") == "output_text") answer.append(part.optString("text"))
                    }
                }
                require(answer.isNotBlank()) { "No text returned" }
                runOnUiThread {
                    messages.add("assistant" to answer.toString())
                    persist()
                    busy = false
                    status = "Ready"
                    if (spoken && voiceReady && !getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) {
                        speech?.speak(answer.toString(),TextToSpeech.QUEUE_FLUSH,null,"zira_reply")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { busy = false; status = e.message ?: "Connection failed" }
            } finally { connection?.disconnect() }
        }.start()
    }
    @Composable
    private fun Screen() {
        var draft by remember { mutableStateOf("") }
        var settings by remember { mutableStateOf(false) }
        var api by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize().background(Color(0xFF071323)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("ZIRA",color = Color(0xFF55CFFF),fontSize = 30.sp)
            Text(status,color = Color(0xFFBCEAFF))
            Image(painterResource(R.drawable.file_0000000096a881f4820a61c7eda09a66),"Zira",Modifier.fillMaxWidth().height(160.dp),contentScale = ContentScale.Fit)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages) { item -> Text((if (item.first == "user") "Josh: " else "Zira: ") + item.second,color = Color.White) }
            }
            if (photo != null) TextButton(onClick = { photo = null }) { Text("Remove attached photo") }
            OutlinedTextField(draft,{ draft = it },Modifier.fillMaxWidth(),label = { Text("Talk to Zira") })
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = !busy,onClick = { picker.launch("image/*") }) { Text("Photo") }
                TextButton(enabled = !busy,onClick = {
                    if (!getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) {
                        try { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)) }
                        catch (_: Exception) { status = "Speech recognition unavailable" }
                    }
                }) { Text("Voice") }
                TextButton(onClick = { settings = true }) { Text("Settings") }
                Button(enabled = !busy && draft.isNotBlank(),onClick = { val text = draft; if (secret().isNotBlank()) draft = ""; send(text) }) { Text("Send") }
            }
        }
        if (settings) AlertDialog(onDismissRequest = { settings = false; api = "" },title = { Text("Zira settings") },text = {
            Column {
                Text("OpenAI API usage is billed separately. Your key is encrypted on this device. Recent chat text is stored locally and sent to OpenAI when you send a message.")
                OutlinedTextField(api,{ api = it },label = { Text("New API key") },visualTransformation = PasswordVisualTransformation())
                TextButton(enabled = !busy,onClick = { messages.clear(); persist(); status = "History cleared" }) { Text("Clear conversation") }
                TextButton(onClick = { prefs.edit().remove("api").apply(); status = "API key removed" }) { Text("Remove API key") }
            }
        },confirmButton = { TextButton(onClick = { try { if (api.isNotBlank()) saveSecret(api.trim()); settings = false; api = "" } catch (_: Exception) { status = "Could not save key" } }) { Text("Save") } },dismissButton = { TextButton(onClick = { settings = false; api = "" }) { Text("Cancel") } })
    }
    override fun onDestroy() { speech?.stop(); speech?.shutdown(); super.onDestroy() }
}
