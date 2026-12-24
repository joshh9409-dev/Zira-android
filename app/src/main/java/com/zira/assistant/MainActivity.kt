package com.zira.assistant

import android.os.Bundle
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("zira_private", MODE_PRIVATE) }
    private val messages = mutableStateListOf<Pair<String,String>>()
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf("Ready")
    private var voiceReady by mutableStateOf(false)
    private var speech: TextToSpeech? = null
    private val modelFile by lazy { File(filesDir, "zira-model.task") }
    private var modelReady by mutableStateOf(false)
    private var engine: LlmInference? = null
    private var learned by mutableStateOf("")
    private var wardrobe by mutableStateOf("Original blue holographic bodysuit")
    private var proactive by mutableStateOf(false)
    private var lastReview by mutableStateOf(0L)
    private var projects by mutableStateOf("")
    private var personality by mutableStateOf("Confident, witty, friendly and concise")
    private var battery by mutableStateOf(0)
    private var overlay: android.view.View? = null
    private val wm by lazy { getSystemService(android.view.WindowManager::class.java) }
    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) { hideOverlay() }
    }
    private fun hideOverlay() {
        overlay?.let { runCatching { wm.removeView(it) } }
        overlay = null
    }
    private fun showOverlay() {
        if (getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) return
        if (!android.provider.Settings.canDrawOverlays(this)) {
            try { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + packageName))) }
            catch (_: Exception) { status = "Overlay permission unavailable" }
            return
        }
        if (overlay != null) { hideOverlay(); return }
        val view = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setBackgroundColor(0xEE071323.toInt())
            addView(android.widget.ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.file_0000000096a881f4820a61c7eda09a66)
                contentDescription = "Open Zira"
                setOnClickListener {
                    hideOverlay()
                    startActivity(Intent(this@MainActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                }
            }, android.widget.LinearLayout.LayoutParams(140, 140))
            addView(android.widget.Button(this@MainActivity).apply {
                text = "×"
                setOnClickListener { hideOverlay() }
            })
        }
        val params = android.view.WindowManager.LayoutParams(-2, -2,
            android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            android.graphics.PixelFormat.TRANSLUCENT).apply {
            gravity = android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL
        }
        try { wm.addView(view, params); overlay = view; moveTaskToBack(true) }
        catch (_: Exception) { status = "Unable to show overlay" }
    }
    private var photo by mutableStateOf<android.graphics.Bitmap?>(null)
    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val source = android.graphics.ImageDecoder.createSource(contentResolver, uri)
                photo = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val factor = maxOf(1, (maxOf(info.size.width, info.size.height) + 1023) / 1024)
                    decoder.setTargetSampleSize(factor)
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
                status = "Image imported for preview"
            } catch (_: Exception) { status = "Unable to import image" }
        }
    }
    private val cameraPreview = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        photo = bitmap
        status = if (bitmap != null) "Camera preview ready; AI vision not installed" else "Camera cancelled"
    }
    private val batteryReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            val level = intent?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val max = intent?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (level >= 0 && max > 0) battery = level * 100 / max
        }
    }
    override fun onStart() {
        super.onStart()
        registerReceiver(batteryReceiver, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }
    override fun onStop() {
        unregisterReceiver(batteryReceiver)
        speech?.stop()
        super.onStop()
    }
    private val modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            status = "Importing local model"
            Thread {
                val temp = File(filesDir, "zira-model.tmp")
                try {
                    contentResolver.openInputStream(uri)?.use { source ->
                        temp.outputStream().use { source.copyTo(it) }
                    } ?: error("Cannot open model")
                    require(temp.length() > 0)
                    engine?.close()
                    engine = null
                    require(temp.renameTo(modelFile)) { "Cannot save model" }
                    runOnUiThread { modelReady = true; busy = false; status = "Local model imported" }
                } catch (e: Exception) {
                    temp.delete()
                    runOnUiThread { busy = false; status = e.message ?: "Import failed" }
                }
            }.start()
        }
    }
    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == RESULT_OK && !words.isNullOrBlank() && !getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) {
            if (words.startsWith("Zira ", ignoreCase = true)) send(words.drop(5).trim(), true)
            else status = "Say Zira before your request"
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerReceiver(screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF))
        modelReady = modelFile.exists()
        learned = prefs.getString("learned", "") ?: ""
        wardrobe = prefs.getString("wardrobe", wardrobe) ?: wardrobe
        proactive = prefs.getBoolean("proactive", false)
        lastReview = prefs.getLong("lastReview", 0L)
        projects = prefs.getString("projects", "") ?: ""
        personality = prefs.getString("personality", personality) ?: personality
        battery = getSystemService(android.os.BatteryManager::class.java).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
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
        if (!modelReady) { status = "Import a compatible local model in Settings"; return }
        messages.add("user" to text)
        persist()
        val history = messages.takeLast(30).toList()
        val context = "Personality: $personality; Preferred avatar wardrobe: $wardrobe; Approved memory: $learned; Projects: $projects; Battery: $battery percent"
        busy = true
        status = "Thinking"
        Thread {
            try {
                val local = engine ?: LlmInference.createFromOptions(this,
                    LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelFile.absolutePath)
                        .setMaxTokens(2048)
                        .build()).also { engine = it }
                val prompt = "You are Zira, Josh's witty, confident personal assistant. Be natural and truthful. Do not claim external actions. Never claim to perform external actions. " + context + " Recent conversation:\n" +
                    history.takeLast(8).joinToString("\n") { (role, value) -> role + ": " + value.takeLast(600) } + "\nZira:"
                val answer = local.generateResponse(prompt)
                runOnUiThread {
                    messages.add("assistant" to answer)
                    persist()
                    busy = false
                    status = "Ready • Local"
                    if (spoken && voiceReady && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && !getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) {
                        speech?.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"zira_reply")
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { busy = false; status = e.message ?: "Local inference failed" }
            }
        }.start()
    }
    @Composable
    private fun Screen() {
        var draft by remember { mutableStateOf("") }
        var settings by remember { mutableStateOf(false) }
        var pendingSearch by remember { mutableStateOf<String?>(null) }
        var feedbackOpen by remember { mutableStateOf(false) }
        var feedback by remember { mutableStateOf("") }
        LaunchedEffect(proactive, modelReady, busy, projects) {
            val now = System.currentTimeMillis()
            if (proactive && modelReady && !busy && projects.isNotBlank() &&
                now - lastReview >= 86400000L &&
                lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) &&
                !getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) {
                lastReview = now
                prefs.edit().putLong("lastReview", now).apply()
                send("Review my saved projects and suggest three practical next steps. Identify assumptions and do not claim to have researched externally.")
            }
        }
        var pendingShare by remember { mutableStateOf<String?>(null) }
        var reminder by remember { mutableStateOf(false) }
        var reminderMinutes by remember { mutableStateOf("10") }
        val pulse = rememberInfiniteTransition(label = "hologram")
        val scale by pulse.animateFloat(initialValue = 0.98f, targetValue = 1.02f,
            animationSpec = infiniteRepeatable(tween(if (busy) 600 else 2200), RepeatMode.Reverse), label = "pulse")
        
        Column(Modifier.fillMaxSize().background(Color(0xFF071323)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("ZIRA",color = Color(0xFF55CFFF),fontSize = 30.sp)
            Text(status,color = Color(0xFFBCEAFF))
            Text("Battery: $battery% • Private local chat",color = Color(0xFFBCEAFF),fontSize = 12.sp)
            if (battery in 0..15) Text("Low battery • Consider charging", color = Color(0xFFFFCC80), fontSize = 12.sp)
            Image(painterResource(R.drawable.file_0000000096a881f4820a61c7eda09a66),"Zira",Modifier.fillMaxWidth().height(160.dp).scale(scale),contentScale = ContentScale.Fit)
            photo?.let { bitmap ->
                Image(bitmap.asImageBitmap(), "User camera preview", Modifier.fillMaxWidth().height(100.dp), contentScale = ContentScale.Fit)
                TextButton(onClick = { photo = null }) { Text("Discard photo") }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages) { item -> Text((if (item.first == "user") "Josh: " else "Zira: ") + item.second,color = Color.White) }
            }
            OutlinedTextField(draft,{ draft = it },Modifier.fillMaxWidth(),label = { Text("Talk to Zira") })
            Row {
                TextButton(enabled = draft.isNotBlank() && !busy, onClick = { pendingSearch = draft }) { Text("Research") }
                TextButton(onClick = { reminder = true }) { Text("Timer") }
                TextButton(onClick = {
                    if (!getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) {
                        try { cameraPreview.launch(null) } catch (_: Exception) { status = "Camera unavailable" }
                    }
                }) { Text("Camera") }
                TextButton(enabled = messages.any { it.first == "assistant" }, onClick = { pendingShare = messages.lastOrNull { it.first == "assistant" }?.second }) { Text("Export reply") }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = !busy,onClick = { modelPicker.launch(arrayOf("application/octet-stream","*/*")) }) { Text("Model") }
                TextButton(enabled = !busy,onClick = {
                    if (!getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) {
                        try { voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)) }
                        catch (_: Exception) { status = "Speech recognition unavailable" }
                    }
                }) { Text("Voice") }
                TextButton(onClick = { settings = true }) { Text("Settings") }
                Button(enabled = !busy && draft.isNotBlank(),onClick = { val text = draft; if (modelReady) draft = ""; send(text) }) { Text("Send") }
            }
        }
        if (feedbackOpen) AlertDialog(
            onDismissRequest = { feedbackOpen = false },
            title = { Text("Teach Zira") },
            text = { OutlinedTextField(feedback, { feedback = it }, label = { Text("Preference, correction or lesson") }) },
            confirmButton = { TextButton(enabled = feedback.isNotBlank(), onClick = {
                learned = (learned + "\n" + feedback.trim()).trim()
                prefs.edit().putString("learned", learned).apply()
                feedback = ""
                feedbackOpen = false
                status = "Approved lesson saved"
            }) { Text("Save lesson") } },
            dismissButton = { TextButton(onClick = { feedbackOpen = false }) { Text("Cancel") } }
        )
        if (reminder) AlertDialog(
            onDismissRequest = { reminder = false },
            title = { Text("Set timer using Clock") },
            text = { OutlinedTextField(reminderMinutes, { reminderMinutes = it }, label = { Text("Minutes (1–1440)") }) },
            confirmButton = { TextButton(enabled = reminderMinutes.toIntOrNull() in 1..1440, onClick = {
                val seconds = (reminderMinutes.toIntOrNull() ?: 10) * 60
                reminder = false
                try { startActivity(Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, seconds).putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "Zira timer").putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, false)) }
                catch (_: Exception) { status = "Clock timer unavailable" }
            }) { Text("Open Clock") } },
            dismissButton = { TextButton(onClick = { reminder = false }) { Text("Cancel") } }
        )
        if (pendingShare != null) AlertDialog(
            onDismissRequest = { pendingShare = null },
            title = { Text("Approve export") },
            text = { Text("Share the latest Zira reply with an app you select?") },
            confirmButton = { TextButton(onClick = {
                val body = pendingShare.orEmpty()
                pendingShare = null
                try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body), "Export Zira reply")) }
                catch (_: Exception) { status = "Sharing unavailable" }
            }) { Text("Approve") } },
            dismissButton = { TextButton(onClick = { pendingShare = null }) { Text("Cancel") } }
        )
        if (pendingSearch != null) AlertDialog(
            onDismissRequest = { pendingSearch = null },
            title = { Text("Approve external research") },
            text = { Text("Open your browser and share this search query? " + pendingSearch) },
            confirmButton = { TextButton(onClick = {
                val query = pendingSearch.orEmpty()
                pendingSearch = null
                try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode(query)))) }
                catch (_: Exception) { status = "Browser unavailable" }
            }) { Text("Approve") } },
            dismissButton = { TextButton(onClick = { pendingSearch = null }) { Text("Cancel") } }
        )
        if (settings) AlertDialog(onDismissRequest = { settings = false },title = { Text("Local AI settings") },text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = proactive, onCheckedChange = { proactive = it; prefs.edit().putBoolean("proactive", it).apply() })
                    Text("Daily project review while app is open")
                }
                TextButton(enabled = !busy && modelReady, onClick = {
                    settings = false
                    send("Review my saved projects and suggest improvements, risks and next steps. Do not take external actions.")
                }) { Text("Review projects now") }
                TextButton(onClick = { settings = false; feedbackOpen = true }) { Text("Teach Zira a lesson") }
                OutlinedTextField(learned, { learned = it; prefs.edit().putString("learned", it).apply() }, label = { Text("Approved memory") })
                OutlinedTextField(projects, { projects = it; prefs.edit().putString("projects", it).apply() }, label = { Text("Projects and tasks") })
                OutlinedTextField(wardrobe, { wardrobe = it; prefs.edit().putString("wardrobe", it).apply() }, label = { Text("Preferred avatar outfit") })
                TextButton(enabled = modelReady && !busy, onClick = {
                    settings = false
                    send("Write an image generation prompt for a self-portrait of Zira: adult feminine electric-blue hologram, long blue hair tied back, dark sci-fi HUD. Outfit preference: " + wardrobe + ". Preserve her identity. Return a prompt only, not an image.")
                }) { Text("Prepare self-portrait prompt") }
                OutlinedTextField(personality, { personality = it; prefs.edit().putString("personality", it).apply() }, label = { Text("Personality") })
                TextButton(onClick = { settings = false; showOverlay() }) { Text("Floating Zira") }
                TextButton(onClick = {
                    settings = false
                    val launch = packageManager.getLaunchIntentForPackage("io.github.xororz.localdream")
                    if (launch != null) {
                        try { startActivity(launch) } catch (_: Exception) { status = "Image engine unavailable" }
                    } else status = "Install Local Dream and a compatible image model first"
                }) { Text("Open offline image generator") }
                TextButton(onClick = { settings = false; imagePicker.launch("image/*") }) { Text("Import generated image") }
                TextButton(enabled = messages.any { it.first == "assistant" }, onClick = {
                    val reply = messages.lastOrNull { it.first == "assistant" }?.second.orEmpty()
                    getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Zira prompt", reply))
                    status = "Reply copied for image generator"
                }) { Text("Copy latest prompt") }
                Text("Import a compatible MediaPipe LLM Inference .task model. Chat inference runs on this device. Speech recognition requests offline mode, but availability depends on your Android speech service.")
                Text(if (modelReady) "Model imported" else "No model installed")
                TextButton(enabled = !busy,onClick = { modelPicker.launch(arrayOf("*/*")); settings = false }) { Text("Import model") }
                TextButton(enabled = !busy,onClick = { messages.clear(); persist(); status = "History cleared" }) { Text("Clear conversation") }
                TextButton(enabled = !busy,onClick = { learned = ""; projects = ""; prefs.edit().remove("learned").remove("projects").apply(); status = "Saved memory and projects cleared" }) { Text("Clear saved memory and projects") }
            }
        },confirmButton = { TextButton(onClick = { settings = false }) { Text("Close") } })
    }
    override fun onDestroy() { hideOverlay(); unregisterReceiver(screenOff); speech?.stop(); speech?.shutdown(); super.onDestroy() }
}
