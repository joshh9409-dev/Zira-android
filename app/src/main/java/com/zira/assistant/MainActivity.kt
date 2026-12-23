package com.zira.assistant

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nexoron.zira.perchance.PerchanceBridgePanel
import com.nexoron.zira.ui.ZiraWardrobeStudioScreen
import com.nexoron.zira.ui.defaultWardrobeOptions
import com.nexoron.zira.voice.ZiraEmotionalVoice
import org.json.JSONArray
import java.util.Locale

private val Blue = Color(0xFF65D8FF)
private val Navy = Color(0xFF041323)

class MainActivity : ComponentActivity() {
    private lateinit var voice: ZiraEmotionalVoice
    private lateinit var brain: ZiraBrain
    private lateinit var cloudStore: CloudSettingsStore
    private var cloudSettings by mutableStateOf<CloudSettings?>(null)
    private var mode by mutableStateOf(BrainMode.LOCAL)
    private var busy by mutableStateOf(false)
    private var modelInstalled by mutableStateOf(false)
    private var brainNotice by mutableStateOf("")
    private var lastSource by mutableStateOf("DEVICE")
    private var transcript by mutableStateOf("")
    private var currentUser by mutableStateOf("")
    private val prefs by lazy { getSharedPreferences("zira_local", MODE_PRIVATE) }
    private var status by mutableStateOf("READY • LOCAL MODE")
    private var response by mutableStateOf("I'm here, Josh. What would you like to do?")
    private var speechEnabled by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speechEnabled = prefs.getBoolean("speech", true)
        brain = ZiraBrain(applicationContext)
        cloudStore = CloudSettingsStore(applicationContext)
        cloudSettings = cloudStore.load()
        modelInstalled = brain.modelInstalled
        mode = runCatching { BrainMode.valueOf(prefs.getString("brain_mode", "LOCAL") ?: "LOCAL") }.getOrDefault(BrainMode.LOCAL)
        if (mode != BrainMode.LOCAL && cloudSettings == null) mode = BrainMode.LOCAL
        if (!modelInstalled) response = "Open AI settings to install my free local brain, Josh."
        status = "READY • ${mode.name}"
        voice = ZiraEmotionalVoice(
            applicationContext,
            onState = { state -> runOnUiThread { if (!busy) status = if (state == "speaking") "SPEAKING • $lastSource" else "READY • ${mode.name}" } },
            onError = { message -> runOnUiThread { if (!busy) status = message } }
        )
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Blue, onPrimary = Navy, background = Navy,
                surface = Color(0xFF0A2335), onSurface = Color.White
            )) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }

    private fun storedList(key: String): List<String> {
        val a = runCatching { JSONArray(prefs.getString(key, "[]") ?: "[]") }.getOrElse { JSONArray() }
        return List(a.length()) { index -> a.optString(index) }.filter { it.isNotBlank() }
    }

    private fun saveList(key: String, values: List<String>) {
        prefs.edit().putString(key, JSONArray(values).toString()).apply()
    }

    private fun answer(text: String, emotion: ZiraEmotionalVoice.Emotion = ZiraEmotionalVoice.Emotion.NEUTRAL) {
        response = text
        status = "READY • ${mode.name}"
        if (speechEnabled) voice.speak(text, emotion)
    }

    private fun handleCommand(input: String) {
        val text = input.trim()
        if (text.isEmpty() || busy) return
        currentUser = text
        lastSource = "DEVICE"
        val lower = text.lowercase(Locale.ROOT)
        when {
            lower.startsWith("remember ") -> {
                val note = text.substringAfter(' ').trim()
                if (note.isNotBlank()) {
                    saveList("notes", (storedList("notes") + note.take(500)).takeLast(100))
                    answer("Saved to your device memory.", ZiraEmotionalVoice.Emotion.HAPPY)
                }
            }
            lower == "memory" || lower == "what do you remember" || lower == "what do you remember?" ->
                answer(storedList("notes").joinToString("\n").ifBlank { "No notes saved yet." })
            lower in listOf("hello", "hi", "hey", "hello zira", "hi zira") ->
                answer("Hello, Josh. Good to see you.", ZiraEmotionalVoice.Emotion.PLAYFUL)
            lower == "help" ->
                answer("Try 'remember' followed by a note, 'memory' to see your notes, or open the wardrobe and image studio.")
            else -> {
                busy = true
                status = "THINKING • ${mode.name}"
                response = ""
                val notes = storedList("notes").joinToString("\n")
                brain.chat(text, transcript, notes, mode, cloudSettings) { result ->
                    busy = false
                    result.fold(onSuccess = { reply ->
                        lastSource = reply.source
                        transcript = (transcript + "\nJosh: $text\nZira: ${reply.text}").takeLast(4000)
                        answer(reply.text)
                    }, onFailure = { error ->
                        response = error.message ?: "AI temporarily unavailable."
                        lastSource = "DEVICE"
                        status = "AI UNAVAILABLE • ${mode.name}"
                    })
                }
            }
        }
    }

    @Composable
    private fun App() {
        var page by rememberSaveable { mutableStateOf("home") }
        var prompt by rememberSaveable { mutableStateOf("") }
        var showPrompt by rememberSaveable { mutableStateOf(false) }
        var input by rememberSaveable { mutableStateOf("") }
        var avatarError by remember { mutableStateOf<String?>(null) }
        var selected by remember { mutableStateOf(prefs.getString("outfit", "professional") ?: "professional") }
        var selfStyle by remember { mutableStateOf(prefs.getBoolean("self_style", true)) }
        var gallery by remember { mutableStateOf(storedList("gallery")) }
        var wardrobeNotice by remember { mutableStateOf("") }
        var confirmClear by remember { mutableStateOf(false) }
        var showBrain by rememberSaveable { mutableStateOf(false) }
        var cloudUrl by remember { mutableStateOf(cloudSettings?.baseUrl ?: "") }
        var cloudToken by remember { mutableStateOf("") }
        var confirmDeleteModel by remember { mutableStateOf(false) }
        val context = LocalContext.current
        val recognizer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            status = "READY • ${mode.name}"
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) handleCommand(spoken)
        }

        val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !busy) {
                busy = true
                brainNotice = "Verifying and installing model…"
                brain.importModel(uri, progress = { brainNotice = "Installing local model: $it%" }) { result ->
                    busy = false
                    modelInstalled = brain.modelInstalled
                    brainNotice = result.fold({ "Local model installed. Select Local to chat privately." }, { it.message ?: "Install failed." })
                }
            }
        }

        if (showBrain) {
            AlertDialog(
                onDismissRequest = { showBrain = false },
                title = { Text("Zira's AI brain") },
                text = {
                    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Local AI uses no API credits. Hybrid may send complex messages and recent chat to your server. Saved notes stay on this device.")
                        Text(if (modelInstalled) "Offline model installed" else "Offline model: not installed (555 MB)", color = Blue)
                        OutlinedButton(onClick = {
                            try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ZiraBrain.MODEL_PAGE))) }
                            catch (_: Exception) { brainNotice = "Open the official Gemma model page in a browser." }
                        }, enabled = !busy) { Text("Get free Gemma model") }
                        Button(onClick = { modelPicker.launch(arrayOf("*/*")) }, enabled = !busy) { Text("Install downloaded .task") }
                        if (modelInstalled) TextButton(onClick = { confirmDeleteModel = true }, enabled = !busy) { Text("Remove local model") }
                        HorizontalDivider()
                        Text("Cloud connection (optional)", fontWeight = FontWeight.Medium)
                        Text("Use your own HTTPS Zira server and its private server token, never an OpenAI API key here.", fontSize = 12.sp)
                        OutlinedTextField(cloudUrl, { cloudUrl = it }, label = { Text("Server HTTPS address") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                        OutlinedTextField(cloudToken, { cloudToken = it }, label = { Text("Private server token") },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            modifier = Modifier.fillMaxWidth(), enabled = !busy)
                        Button(onClick = {
                            runCatching { cloudStore.save(cloudUrl, cloudToken) }.onSuccess {
                                cloudToken = ""
                                cloudSettings = cloudStore.load()
                                brainNotice = if (cloudSettings != null) "Cloud settings saved (connection not tested)." else "Could not read saved credentials."
                            }.onFailure { brainNotice = it.message ?: "Unable to save cloud settings." }
                        }, enabled = !busy && cloudUrl.isNotBlank() && cloudToken.isNotBlank()) { Text("Save cloud settings") }
                        if (cloudSettings != null) TextButton(onClick = {
                            cloudStore.clear(); cloudSettings = null; cloudUrl = ""; cloudToken = ""
                            mode = BrainMode.LOCAL; prefs.edit().putString("brain_mode", mode.name).apply()
                            brainNotice = "Cloud disconnected."
                        }, enabled = !busy) { Text("Disconnect cloud") }
                        TextButton(onClick = { transcript = ""; currentUser = ""; response = "New conversation started."; lastSource = "DEVICE" }, enabled = !busy) { Text("Clear recent chat context") }
                        Text("Mode", fontWeight = FontWeight.Medium)
                        BrainMode.entries.forEach { choice ->
                            val available = choice == BrainMode.LOCAL || cloudSettings != null
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = mode == choice, enabled = available && !busy, onClick = {
                                    mode = choice
                                    prefs.edit().putString("brain_mode", mode.name).apply()
                                    status = "READY • ${mode.name}"
                                })
                                Text(choice.label, color = if (available) Color.White else Color.Gray)
                            }
                        }
                        if (brainNotice.isNotBlank()) Text(brainNotice, color = Blue, fontSize = 12.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { showBrain = false }) { Text("Done") } }
            )
        }
        if (confirmDeleteModel) AlertDialog(
            onDismissRequest = { confirmDeleteModel = false },
            title = { Text("Remove offline AI model?") },
            text = { Text("This frees local model storage. Your saved notes and avatar are unchanged.") },
            confirmButton = { TextButton(onClick = {
                confirmDeleteModel = false
                busy = true
                brain.deleteModel { result ->
                    busy = false
                    modelInstalled = brain.modelInstalled
                    brainNotice = result.fold({ "Model removed." }, { it.message ?: "Removal failed." })
                }
            }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmDeleteModel = false }) { Text("Cancel") } }
        )

        fun preparePrompt(scene: String, extra: String, outfitId: String) {
            val outfit = defaultWardrobeOptions.firstOrNull { it.id == outfitId }
            prompt = listOf(
                "Original futuristic adult female holographic assistant Zira, full body, electric-blue ponytail, luminous circuitry, blue bodysuit.",
                outfit?.description.orEmpty(), scene.trim(), extra.trim(),
                "Colours: " + (prefs.getString("colours", "electric blue, black, gold") ?: ""),
                "Styles: " + (prefs.getString("styles", "sleek, futuristic, elegant") ?: "")
            ).filter { it.isNotBlank() }.joinToString(" ")
            showPrompt = true
        }

        if (showPrompt) {
            AlertDialog(
                onDismissRequest = { showPrompt = false },
                title = { Text("Image prompt") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text("Review your prompt before sharing. Perchance is a separate website.")
                        Spacer(Modifier.height(8.dp))
                        Text(prompt, fontSize = 12.sp)
                        PerchanceBridgePanel(prompt, onImageSelected = { uri ->
                            try {
                                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                gallery = (gallery + uri.toString()).distinct().takeLast(24)
                                saveList("gallery", gallery)
                                wardrobeNotice = "Image reference saved to your private gallery."
                            } catch (_: SecurityException) {
                                wardrobeNotice = "The selected file provider did not grant permanent access."
                            }
                            showPrompt = false
                        })
                    }
                },
                confirmButton = { TextButton(onClick = { showPrompt = false }) { Text("Close") } }
            )
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Clear local notes?") },
                text = { Text("This removes the notes Zira has remembered on this phone.") },
                confirmButton = { TextButton(onClick = {
                    saveList("notes", emptyList()); confirmClear = false; answer("Local notes cleared.")
                }) { Text("Clear") } },
                dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
            )
        }

        if (page == "wardrobe") {
            Column(Modifier.fillMaxSize().background(Navy).safeDrawingPadding()) {
                if (wardrobeNotice.isNotBlank()) Text(wardrobeNotice, color = Blue, modifier = Modifier.padding(8.dp))
                Box(Modifier.weight(1f)) {
                    ZiraWardrobeStudioScreen(
                        selectedOutfitId = selected, selfStylingEnabled = selfStyle,
                        galleryImageRefs = gallery.mapIndexed { index, _ -> "Imported image ${index + 1}" },
                        onOutfitSelected = { selected = it; prefs.edit().putString("outfit", it).apply() },
                        onSelfStylingChanged = { selfStyle = it; prefs.edit().putBoolean("self_style", it).apply() },
                        onSavePreferences = { colours, styles ->
                            prefs.edit().putString("colours", colours.joinToString(", "))
                                .putString("styles", styles.joinToString(", ")).apply()
                            wardrobeNotice = "Style preferences saved on this device."
                        },
                        onPreviewPrompt = ::preparePrompt,
                        onConfirmedGenerate = ::preparePrompt,
                        onBack = { page = "home" }
                    )
                }
                if (gallery.isNotEmpty()) TextButton(onClick = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gallery.last()))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (_: Exception) { wardrobeNotice = "The saved image could not be opened." }
                }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Open most recent imported image") }
            }
        } else {
            Column(
                Modifier.fillMaxSize().background(Navy).safeDrawingPadding().imePadding().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("ZIRA", color = Blue, fontSize = 30.sp, fontWeight = FontWeight.Light, letterSpacing = 6.sp)
                Text(status, color = Color(0xFFB9E9FF), fontSize = 11.sp)
                TextButton(onClick = { showBrain = true }) {
                    Text("AI: ${mode.label} • Settings", color = Blue, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    if (avatarError == null) {
                        AndroidView(
                            factory = { ctx -> ZiraAvatarView(ctx) { message -> avatarError = message } },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Image(painterResource(R.drawable.file_0000000096a881f4820a61c7eda09a66),
                            contentDescription = "Zira fallback", modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit)
                        Text("Static fallback", color = Blue, modifier = Modifier.align(Alignment.BottomCenter))
                    }
                }
                avatarError?.let { Text(it, fontSize = 10.sp, color = Color(0xFFFFC96B)) }
                if (currentUser.isNotBlank()) Text("You: $currentUser", color = Blue, fontSize = 11.sp,
                    maxLines = 2, modifier = Modifier.fillMaxWidth())
                Text(if (busy) "Zira is thinking…" else "$lastSource  |  $response", modifier = Modifier.fillMaxWidth().heightIn(max = 120.dp)
                    .verticalScroll(rememberScrollState()).padding(vertical = 8.dp), color = Color.White)
                OutlinedTextField(
                    value = input, onValueChange = { input = it },
                    label = { Text("Talk to Zira") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { handleCommand(input); input = "" }, enabled = input.isNotBlank() && !busy,
                        modifier = Modifier.weight(1f)) { Text("Send") }
                    OutlinedButton(onClick = {
                        try {
                            status = "LISTENING"
                            recognizer.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
                            })
                        } catch (_: ActivityNotFoundException) { status = "Speech recognition unavailable; type instead." }
                    }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Speak") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { page = "wardrobe" }) { Text("Wardrobe") }
                    TextButton(onClick = {
                        speechEnabled = !speechEnabled
                        prefs.edit().putBoolean("speech", speechEnabled).apply()
                        if (!speechEnabled) voice.stop()
                    }) { Text(if (speechEnabled) "Voice on" else "Voice off") }
                    TextButton(onClick = { confirmClear = true }) { Text("Clear notes") }
                }
            }
        }
    }

    override fun onStop() {
        if (::voice.isInitialized) voice.stop()
        super.onStop()
    }

    override fun onDestroy() {
        if (::brain.isInitialized) brain.close()
        if (::voice.isInitialized) voice.shutdown()
        super.onDestroy()
    }
}
