package com.zira.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.ContactsContract
import androidx.compose.ui.graphics.asImageBitmap
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import org.json.JSONObject
import java.util.UUID
import java.util.Locale

private val Blue = Color(0xFF65D8FF)
private val Navy = Color(0xFF041323)

class MainActivity : ComponentActivity(), WakeSession.Listener {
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
    private var response by mutableStateOf("I'm here, sir. Type a message or enable local wake detection.")
    private var resumed = false
    private var poseChoice by mutableStateOf(ZiraPose.AUTO)
    private var generation = 0L
    private var reviewEpoch by mutableIntStateOf(0)
    private var pending by mutableStateOf<ZiraCommand.Action?>(null)
    private var pendingNote by mutableStateOf<String?>(null)
    private var openPage by mutableStateOf("home")
    private var notes by mutableStateOf<List<String>>(emptyList())
    private var proposals by mutableStateOf<List<String>>(emptyList())
    private var flashOn = false
    private var voiceNotice by mutableStateOf("")
    private var folderUri by mutableStateOf("")
    private val guardHandler = Handler(Looper.getMainLooper())
    private val guardCheck = object : Runnable {
        override fun run() {
            if (!resumed) return
            if (!InteractionGuard.unlocked(this@MainActivity)) suspendInteraction()
            else if (WakeSession.active && InteractionGuard.conserve(this@MainActivity)) WakeSession.end()
            guardHandler.postDelayed(this, 250L)
        }
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) suspendInteraction()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notes = storedList("notes")
        proposals = storedList("proposals")
        folderUri = prefs.getString("approved_cloud_folder", "") ?: ""
        // Old speech-on preferences are intentionally ignored.
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(screenReceiver, filter)
        brain = ZiraBrain(applicationContext)
        cloudStore = CloudSettingsStore(applicationContext)
        cloudSettings = cloudStore.load()
        modelInstalled = brain.modelInstalled
        mode = runCatching { BrainMode.valueOf(prefs.getString("brain_mode", "LOCAL") ?: "LOCAL") }.getOrDefault(BrainMode.LOCAL)
        if (mode != BrainMode.LOCAL && cloudSettings == null) mode = BrainMode.LOCAL
        if (!modelInstalled) response = "Open AI settings to install my free local brain, sir. Phone controls work without it."
        status = "READY • ${mode.name}"
        voice = ZiraEmotionalVoice(
            applicationContext,
            onState = { state -> runOnUiThread {
                if (state == "speaking") {
                    if (!canInteract() || !WakeSession.active) voice.stop()
                    else status = "SPEAKING"
                } else {
                    if (WakeSession.active && !busy) WakeSession.resumeCapture()
                    if (!busy) status = "READY • ${mode.name}"
                }
            } },
            onError = { message -> runOnUiThread {
                voiceNotice = message.take(150)
                if (WakeSession.active && !busy) WakeSession.resumeCapture()
            } }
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

    private fun canInteract() = resumed && InteractionGuard.unlocked(this)
    private fun suspendInteraction() {
        generation++
        reviewEpoch++
        pending = null
        pendingNote = null
        busy = false
        WakeSession.end()
        if (::voice.isInitialized) voice.stop()
        if (flashOn) { runCatching { PhoneActions.torch(this,false) }; flashOn = false }
        status = "READY • ${mode.name}"
    }
    override fun onWake() {
        if (!canInteract()) { WakeSession.end(); return }
        openPage = "home"
        answer("Yes, sir?", ZiraEmotionalVoice.Emotion.PLAYFUL)
    }
    override fun onVoiceCommand(text: String) {
        if (canInteract() && WakeSession.active) handleCommand(text)
    }
    override fun onVoiceEnded() {
        if (::voice.isInitialized) voice.stop()
        pending = null
        pendingNote = null
        status = "READY • ${mode.name}"
    }
    private fun answer(text: String, emotion: ZiraEmotionalVoice.Emotion = ZiraEmotionalVoice.Emotion.NEUTRAL,
                       spoken: Boolean = true) {
        response = ZiraPolicy.cleanReply(text)
        status = "READY • ${mode.name}"
        if (spoken && WakeSession.active && canInteract()) {
            WakeSession.touch()
            WakeSession.pauseCapture()
            voice.speak(response, emotion)
        }
    }
    private fun handleCommand(input: String) {
        val text = input.trim()
        if (!canInteract() || text.isEmpty()) return
        // Exact visual-only commands, never routed to AI, and never executed while locked.
        val selectedPose=ZiraPose.parse(text)
        if(selectedPose!=null && !busy && pending==null && pendingNote==null) {
            poseChoice=selectedPose
            currentUser=text
            lastSource="DEVICE"
            answer(if(selectedPose==ZiraPose.AUTO) "Automatic poses restored, sir." else "Of course, sir.",spoken=false)
            return
        }
        val command = ZiraPolicy.parse(text)
        if (command == ZiraCommand.StopVoice) {
            WakeSession.end()
            voice.stop()
            pending = null
            answer("Text mode, sir.",spoken=false)
            return
        }
        if (busy || pending != null || pendingNote != null) return
        currentUser = if (command == ZiraCommand.Blocked) "[restricted request]" else text.take(500)
        lastSource = "DEVICE"
        when (command) {
            ZiraCommand.Blocked -> answer("That is outside my permitted scope, sir.")
            ZiraCommand.Wake -> answer("Say Hey Zira aloud after enabling local wake detection, sir.",spoken=false)
            ZiraCommand.Help -> answer("Sir, I can chat, remember approved notes, review calls and SMS, open clock, torch, brightness, device settings, public web searches, product comparisons, files, images, camera preview and project proposals. See Controls for exact commands.")
            is ZiraCommand.Clarify -> answer(command.question)
            is ZiraCommand.Action -> {
                pending = command
                answer(if(command.type==ActionType.SMS)
                    "Please review the recipient and complete message on screen, sir."
                    else "Please review this action, sir.",spoken=false)
                // Stop capturing while approval is pending; no voice-based approval.
                WakeSession.end()
                pending = command
            }
            is ZiraCommand.Remember -> {
                if (command.note.isBlank()) answer("Tell me what to remember, sir.")
                else { WakeSession.end(); pendingNote = command.note; answer("Review this memory before saving it, sir.",spoken=false) }
            }
            ZiraCommand.Memory -> { openPage = "memory"; answer("Your saved notes are open, sir.",spoken=false) }
            ZiraCommand.Projects -> { openPage = "projects"; answer("Your proposal queue is open, sir.",spoken=false) }
            is ZiraCommand.Proposal -> {
                val item = JSONObject().put("id", UUID.randomUUID().toString()).put("kind",command.kind)
                    .put("description",command.text).put("approved",false).toString()
                proposals=(proposals+item).takeLast(100); saveList("proposals",proposals)
                openPage = "projects"; answer("I saved the proposal for your review, sir. Nothing has been executed.",spoken=false)
            }
            ZiraCommand.Chat -> {
                if(text.lowercase(Locale.UK) in listOf("hello","hi","hey","hello zira","hi zira")) {
                    answer("Hello, sir. Good to see you.",ZiraEmotionalVoice.Emotion.PLAYFUL); return
                }
                busy=true
                if (WakeSession.active) WakeSession.pauseCapture()
                status="THINKING • ${mode.name}"
                response=""
                val requestGeneration=generation
                brain.chat(text,transcript,notes.joinToString("\n"),mode,cloudSettings) { result ->
                    if(requestGeneration!=generation || !canInteract()) return@chat
                    busy=false
                    result.fold(onSuccess={ reply ->
                        lastSource=reply.source
                        val clean=ZiraPolicy.cleanReply(reply.text)
                        transcript=(transcript+"\nUser: $text\nZira: $clean").takeLast(4000)
                        answer(clean)
                        if(!WakeSession.active) WakeSession.resumeCapture()
                    },onFailure={ error ->
                        WakeSession.resumeCapture()
                        answer(error.message ?: "AI temporarily unavailable.",spoken=false)
                        status="AI UNAVAILABLE • ${mode.name}"
                    })
                }
            }
            ZiraCommand.StopVoice -> Unit
        }
    }

    private fun enableWake() {
        if (!canInteract()) return
        if (Build.VERSION.SDK_INT < 31 || !android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            response = "Offline speech recognition is not available, sir. Text mode still works."
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
            response = "Allow the microphone and Zira's own status notification, then enable wake detection again, sir."
            return
        }
        runCatching { startForegroundService(Intent(this,ZiraWakeService::class.java).setAction(ZiraWakeService.START)) }
            .onFailure { response = "Android blocked local wake detection. Keep Zira open and try again, sir." }
    }

    private fun disableWake() {
        WakeSession.end()
        stopService(Intent(this,ZiraWakeService::class.java))
        if (::voice.isInitialized) voice.stop()
        response = "Microphone off. Text mode, sir."
    }

    private fun saveNotes(newNotes:List<String>) {
        notes=newNotes.takeLast(100)
        saveList("notes",notes)
    }

    @Composable
    private fun App() {
        var showPoses by remember { mutableStateOf(false) }
        var editIndex by remember { mutableStateOf<Int?>(null) }
        var editValue by remember { mutableStateOf("") }
        var deleteIndex by remember { mutableStateOf<Int?>(null) }
        var selectedFile by remember { mutableStateOf("") }
        var imagePreview by remember { mutableStateOf<Bitmap?>(null) }
        var previewUri by remember { mutableStateOf<Uri?>(null) }
        var confirmRevokeFolder by remember { mutableStateOf(false) }
        var pendingProposalApproval by remember { mutableStateOf<Int?>(null) }
        val page = openPage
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
        val wakePermissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            // Explicitly enable again after granting; never start a microphone from a permission callback.
            response="Permissions reviewed. Tap Enable wake to start, sir."
        }
        val cameraPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            response=if(it) "Camera permission granted. Request the camera or torch again, sir." else "Camera permission denied, sir."
        }
        val filePicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if(uri!=null && InteractionGuard.unlocked(this)) {
                val name=runCatching {
                    contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use {
                        if(it.moveToFirst()) "${it.getString(0)} • ${it.getLong(1)} bytes" else "Selected document"
                    }
                }.getOrNull() ?: "Selected document"
                selectedFile=name.take(180)
                answer("Selected $selectedFile. I have not uploaded, modified or saved it, sir.",spoken=false)
            }
        }
        val imagePicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if(uri!=null && InteractionGuard.unlocked(this)) previewUri=uri
        }
        LaunchedEffect(previewUri) {
            val uri=previewUri ?: return@LaunchedEffect
            val requestGeneration=generation
            val bitmap=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opts) }
                    val maxDim=maxOf(opts.outWidth,opts.outHeight)
                    require(maxDim>0)
                    var sample=1
                    while(maxDim/sample>1500) sample*=2
                    contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})
                    }
                }.getOrNull()
            }
            if(requestGeneration==generation && InteractionGuard.unlocked(this@MainActivity)) {
                imagePreview=bitmap
                if(bitmap==null) response="Image could not be opened, sir."
            }
        }
        val contactPicker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri=result.data?.data
            if(result.resultCode==RESULT_OK && uri!=null && InteractionGuard.unlocked(this)) {
                val number=runCatching {
                    contentResolver.query(uri,arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),null,null,null)?.use {
                        if(it.moveToFirst()) ZiraPolicy.phoneNumber(it.getString(0)) else null
                    }
                }.getOrNull()
                if(number!=null) pending=ZiraCommand.Action(ActionType.DIAL,number)
                else response="That contact did not provide a valid number, sir."
            }
        }
        val folderPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if(uri!=null && InteractionGuard.unlocked(this)) {
                runCatching {
                    contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if(folderUri.isNotBlank() && folderUri!=uri.toString())
                        runCatching { contentResolver.releasePersistableUriPermission(Uri.parse(folderUri),Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    folderUri=uri.toString()
                    prefs.edit().putString("approved_cloud_folder",folderUri).apply()
                }.onSuccess { response="Approved folder linked read-only, sir. No files have been copied or synced." }
                 .onFailure { response="The storage provider refused read-only access, sir." }
            }
        }
        LaunchedEffect(reviewEpoch) {
            showPoses=false; pendingProposalApproval=null; editIndex=null; deleteIndex=null
            confirmClear=false;confirmDeleteModel=false;confirmRevokeFolder=false
            imagePreview=null;previewUri=null
        }
        if(showPoses) {
            AlertDialog(onDismissRequest={showPoses=false},title={Text("Zira poses")},
                text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState())) {
                    Text("Choose a position, or let Zira respond to conversation automatically.",fontSize=13.sp)
                    ZiraPose.entries.forEach { pose ->
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            RadioButton(selected=poseChoice==pose,onClick={
                                if(canInteract()){poseChoice=pose;showPoses=false}
                            })
                            Text(pose.label)
                        }
                    }
                }},confirmButton={TextButton(onClick={showPoses=false}){Text("Done")}})
        }
        fun execute(action:ZiraCommand.Action) {
            if(!canInteract()) { pending=null; return }
            pending=null
            try {
                val result=when(action.type) {
                    ActionType.PICK_FILE -> { filePicker.launch(arrayOf("*/*")); "Choose one document, sir." }
                    ActionType.PICK_IMAGE -> { imagePicker.launch(arrayOf("image/*")); "Choose one image, sir." }
                    ActionType.CAMERA,ActionType.TORCH_ON -> {
                        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) {
                            cameraPermission.launch(Manifest.permission.CAMERA)
                            "Grant camera permission only if you want this feature, sir."
                        } else if(action.type==ActionType.CAMERA) PhoneActions.open(this,action)
                        else { val message=PhoneActions.torch(this,true); flashOn=true; message }
                    }
                    ActionType.TORCH_OFF -> { val message=PhoneActions.torch(this,false); flashOn=false; message }
                    ActionType.BRIGHTNESS -> PhoneActions.brightness(this,action.value.toInt())
                    else -> PhoneActions.open(this,action)
                }
                answer(result,spoken=false)
            } catch (_:Exception) { answer("Android could not complete that action, sir.",spoken=false) }
        }
        pending?.let { action ->
            AlertDialog(onDismissRequest={pending=null}, title={Text("Review action")},
                text={Text(PhoneActions.description(action),modifier=Modifier.heightIn(max=340.dp).verticalScroll(rememberScrollState()))},
                confirmButton={TextButton(onClick={execute(action)}){Text("Approve")}},
                dismissButton={TextButton(onClick={pending=null; answer("Cancelled, sir.",spoken=false)}){Text("Cancel")}})
        }
        pendingNote?.let { note ->
            AlertDialog(onDismissRequest={pendingNote=null}, title={Text("Save to private memory?")},
                text={Text(note)},confirmButton={TextButton(onClick={
                    if(canInteract()) {saveNotes(notes+note); pendingNote=null; answer("Saved locally, sir.",spoken=false)}
                }){Text("Save")}},dismissButton={TextButton(onClick={pendingNote=null}){Text("Cancel")}})
        }
        imagePreview?.let { bitmap ->
            AlertDialog(onDismissRequest={imagePreview=null;previewUri=null},title={Text("Local image preview")},
                text={Column { Image(bitmap.asImageBitmap(),contentDescription="Selected image",modifier=Modifier.fillMaxWidth().heightIn(max=360.dp),contentScale=ContentScale.Fit)
                    Text("Display only. No AI image analysis or upload.") }},
                confirmButton={TextButton(onClick={imagePreview=null;previewUri=null}){Text("Close")}})
        }
        editIndex?.let { index ->
            AlertDialog(onDismissRequest={editIndex=null},title={Text("Edit memory")},
                text={OutlinedTextField(editValue,{editValue=it.take(500)},label={Text("Approved note")})},
                confirmButton={TextButton(enabled=editValue.isNotBlank() && !ZiraPolicy.privateContent(editValue),onClick={
                    if(canInteract() && index in notes.indices){saveNotes(notes.mapIndexed{i,n->if(i==index)editValue.trim() else n});editIndex=null}
                }){Text("Save")}},dismissButton={TextButton(onClick={editIndex=null}){Text("Cancel")}})
        }
        deleteIndex?.let { index ->
            AlertDialog(onDismissRequest={deleteIndex=null},title={Text("Delete this note?")},
                text={Text(notes.getOrNull(index).orEmpty())},confirmButton={TextButton(onClick={
                    if(canInteract())saveNotes(notes.filterIndexed{i,_->i!=index});deleteIndex=null
                }){Text("Delete")}},dismissButton={TextButton(onClick={deleteIndex=null}){Text("Cancel")}})
        }
        pendingProposalApproval?.let { index ->
            AlertDialog(onDismissRequest={pendingProposalApproval=null}, title={Text("Approve planning only?")},
                text={
                    val p=runCatching{JSONObject(proposals[index])}.getOrNull()
                    val query=p?.optString("description").orEmpty()
                    val kind=p?.optString("kind").orEmpty()
                    Text(if(kind in setOf("RESEARCH","WATCH")) "Approve this exact public encyclopedia query:\n$query\n\nWikimedia receives the query. No account or paid API is used. Research runs once; a watch checks approximately daily, subject to Android and battery constraints." else "Approve this planning proposal only. No code runs, spending, files are changed, or APK is installed.")
                },
                confirmButton={TextButton(onClick={
                    if(canInteract() && index in proposals.indices) {
                        val proposal=JSONObject(proposals[index])
                        val kind=proposal.optString("kind")
                        val query=proposal.optString("description")
                        if(kind in setOf("RESEARCH","WATCH") && !PublicResearchWorker.eligible(query)) {
                            response="That query cannot be sent for public research, sir."
                        } else {
                            proposals=proposals.mapIndexed{i,v->if(i==index)JSONObject(v).put("approved",true).toString() else v}
                            // Commit consent before scheduling the worker.
                            prefs.edit().putString("proposals",JSONArray(proposals).toString()).commit()
                            if(kind in setOf("RESEARCH","WATCH")) PublicResearchWorker.queue(this,proposal.optString("id"),kind)
                        }
                    };pendingProposalApproval=null
                }){Text("Approve investigation")}},
                dismissButton={TextButton(onClick={pendingProposalApproval=null}){Text("Cancel")}})
        }
        if(confirmRevokeFolder) AlertDialog(onDismissRequest={confirmRevokeFolder=false},title={Text("Disconnect folder?")},
            text={Text("Revoke Zira's saved folder permission. No files will be deleted.")},
            confirmButton={TextButton(onClick={
                if(canInteract()) {
                    runCatching{contentResolver.releasePersistableUriPermission(Uri.parse(folderUri),Intent.FLAG_GRANT_READ_URI_PERMISSION)}
                    folderUri="";prefs.edit().remove("approved_cloud_folder").apply()
                };confirmRevokeFolder=false
            }){Text("Disconnect")}},dismissButton={TextButton(onClick={confirmRevokeFolder=false}){Text("Cancel")}})

        val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && InteractionGuard.unlocked(this) && !busy) {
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
                        Text("Local AI uses no API credits. Hybrid may send your current message to your configured server. Local notes and recent transcript stay on this device. No cloud traffic unless you select a cloud-enabled mode.")
                        Text(if (modelInstalled) "Offline model installed" else "Offline model: not installed (555 MB)", color = Blue)
                        OutlinedButton(onClick = {
                            try { if(canInteract()) context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ZiraBrain.MODEL_PAGE))) }
                            catch (_: Exception) { brainNotice = "Open the official Gemma model page in a browser." }
                        }, enabled = !busy) { Text("Get free Gemma model") }
                        Button(onClick = { if(canInteract()) modelPicker.launch(arrayOf("*/*")) }, enabled = !busy) { Text("Install downloaded .task") }
                        if (modelInstalled) TextButton(onClick = { if(canInteract()) confirmDeleteModel = true }, enabled = !busy) { Text("Remove local model") }
                        HorizontalDivider()
                        Text("Cloud connection (optional)", fontWeight = FontWeight.Medium)
                        Text("Use your own HTTPS Zira server and its private server token, never an OpenAI API key here.", fontSize = 12.sp)
                        OutlinedTextField(cloudUrl, { cloudUrl = it }, label = { Text("Server HTTPS address") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                        OutlinedTextField(cloudToken, { cloudToken = it }, label = { Text("Private server token") },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            modifier = Modifier.fillMaxWidth(), enabled = !busy)
                        Button(onClick = {
                            if(!canInteract()) return@Button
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
                if (!canInteract()) { busy=false; return@TextButton }
                brain.deleteModel { result ->
                    busy = false
                    modelInstalled = brain.modelInstalled
                    brainNotice = result.fold({ "Model removed." }, { it.message ?: "Removal failed." })
                }
            }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmDeleteModel = false }) { Text("Cancel") } }
        )

        fun preparePrompt(scene: String, extra: String, outfitId: String) {
            if(!canInteract()) return
            if(ZiraPolicy.privateContent(scene+" "+extra)) { wardrobeNotice="That is outside my permitted scope, sir.";return }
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
                            if (!InteractionGuard.unlocked(this@MainActivity)) return@PerchanceBridgePanel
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
                    if(canInteract()) saveNotes(emptyList()); confirmClear = false; answer("Local notes cleared, sir.",spoken=false)
                }) { Text("Clear") } },
                dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
            )
        }

        if(page in setOf("memory","projects","controls","privacy")) {
            Column(Modifier.fillMaxSize().background(Navy).safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(10.dp)) {
                TextButton(onClick={openPage="home"}){Text("Back to Zira")}
                when(page) {
                    "memory" -> {
                        Text("Private memory",fontSize=25.sp,color=Blue)
                        Text("Only explicit, reviewed notes are saved. Review, edit or delete each item. No inferred personal data.")
                        if(notes.isEmpty())Text("No notes saved yet.")
                        notes.forEachIndexed { index,note ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(note)
                                    Row { TextButton(onClick={editValue=note;editIndex=index}){Text("Edit")}
                                          TextButton(onClick={deleteIndex=index}){Text("Delete")} }
                                }
                            }
                        }
                        TextButton(onClick={confirmClear=true}){Text("Clear all notes")}
                    }
                    "projects" -> {
                        Text("Projects & upgrades",fontSize=25.sp,color=Blue)
                        Text("Approved research and watches fetch public encyclopedia excerpts. Upgrades and inventions remain a local review queue. Approval never changes this app or its rules.")
                        Text("Suggested next improvements: verify offline speech on Honor, add a speaker-verification model, improve facial animation and connect an approved research backend.")
                        proposals.forEachIndexed { index,value ->
                            val proposal=runCatching{JSONObject(value)}.getOrNull()
                            if(proposal!=null) Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(proposal.optString("kind")+" • "+if(proposal.optBoolean("approved")) "Investigation approved" else "Awaiting approval",color=Blue)
                                    Text(proposal.optString("description"))
                                    val savedResult=remember(proposals,reviewEpoch,openPage) {
                                        getSharedPreferences("zira_public_research",MODE_PRIVATE).getString(proposal.optString("id"),null)
                                    }
                                    if(savedResult!=null) {
                                        val data=runCatching{JSONObject(savedResult)}.getOrNull()
                                        data?.let {
                                            Text(it.optString("status"),fontSize=12.sp,color=Blue)
                                            Text("Checked: "+it.optString("checked"),fontSize=11.sp)
                                            val items=it.optJSONArray("items")?:JSONArray()
                                            for(i in 0 until items.length()) {
                                                val item=items.optJSONObject(i)?:continue
                                                Text(item.optString("title"),fontWeight=FontWeight.Bold)
                                                Text(item.optString("extract"),fontSize=13.sp)
                                                TextButton(onClick={
                                                    val url=Uri.parse(item.optString("url"))
                                                    if(canInteract()&&url.scheme=="https"&&url.host=="en.wikipedia.org")
                                                        runCatching{startActivity(Intent(Intent.ACTION_VIEW,url).addCategory(Intent.CATEGORY_BROWSABLE))}
                                                }){Text("Open public source")}
                                            }
                                        }
                                    } else if(proposal.optBoolean("approved") && proposal.optString("kind") in setOf("RESEARCH","WATCH"))
                                        Text("Waiting for the Android network/battery job. Reopen this page for results.",fontSize=12.sp)
                                    Row {
                                        if(!proposal.optBoolean("approved")) TextButton(onClick={pendingProposalApproval=index}){Text("Review")}
                                        TextButton(onClick={
                                            if(canInteract()){
                                                proposals=proposals.filterIndexed{i,_->i!=index}
                                                prefs.edit().putString("proposals",JSONArray(proposals).toString()).commit()
                                                PublicResearchWorker.remove(this@MainActivity,proposal.optString("id"))
                                            }
                                        }){Text("Remove from queue")}
                                    }
                                }
                            }
                        }
                        Text("To add a proposal, type: propose upgrade …, research project …, watch topic …, or project idea …")
                    }
                    "controls" -> {
                        Text("Phone controls",fontSize=25.sp,color=Blue)
                        Text("Every external action must be reviewed while unlocked, sir. The system remains in control of calls, SMS and settings.")
                        val commands=listOf("call 07123456789","text 07123456789: Hello","alarm 07:30","timer 5 minutes","torch on","torch off","brightness 60","wifi settings","bluetooth settings","sound settings","open music","open downloads","look at image","open camera","search web for …","compare prices for …","find public profile …","find app …","uninstall …","remember …","propose upgrade …","sit down","kneel","crouch","hands on hips","stand up","pose auto")
                        commands.forEach{Text(it,color=Blue)}
                        OutlinedButton(onClick={
                            if(canInteract())runCatching{contactPicker.launch(Intent(Intent.ACTION_PICK,ContactsContract.CommonDataKinds.Phone.CONTENT_URI))}
                                .onFailure{response="No contact picker available, sir."}
                        }){Text("Choose a contact for a call")}
                    }
                    else -> {
                        Text("Privacy & storage",fontSize=25.sp,color=Blue)
                        Text("Text-only until Hey Zira • no voice or camera while locked • no private account/data permissions • no automatic payments or installation • no automatic sharing.")
                        Text("Local wake detection uses Android's on-device speech recognizer. It is optional, and may be unavailable on this phone. Recognition is NOT biometric speaker verification.")
                        Text("Battery saver, low charge and severe thermal status pause wake detection.")
                        Text("Approved dedicated cloud folder",color=Blue,fontWeight=FontWeight.Bold)
                        Text(if(folderUri.isBlank()) "No folder connected" else "One read-only folder selected. Sync is not implemented.")
                        OutlinedButton(onClick={if(canInteract())folderPicker.launch(null)}){Text("Choose dedicated folder")}
                        if(folderUri.isNotBlank()) TextButton(onClick={confirmRevokeFolder=true}){Text("Disconnect folder")}
                    }
                }
            }
        } else if (page == "wardrobe") {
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
                        onBack = { openPage = "home" }
                    )
                }
                if (gallery.isNotEmpty()) TextButton(onClick = {
                    if(canInteract()) previewUri=Uri.parse(gallery.last())
                }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Open most recent imported image") }
            }
        } else {
            Column(
                Modifier.fillMaxSize().background(Navy).safeDrawingPadding().imePadding().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("ZIRA", color = Blue, fontSize = 30.sp, fontWeight = FontWeight.Light, letterSpacing = 6.sp)
                Text(status, color = Color(0xFFB9E9FF), fontSize = 11.sp)
                Text(WakeSession.status,color=Blue,fontSize=11.sp)
                if(voiceNotice.isNotBlank() && WakeSession.active) Text(voiceNotice,fontSize=10.sp,color=Blue)
                TextButton(onClick = { showBrain = true }) {
                    Text("AI: ${mode.label} • Settings", color = Blue, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    if (avatarError == null) {
                        AndroidView(
                            factory = { ctx -> ZiraAvatarView(ctx) { message -> avatarError = message } },
                            update = { avatar -> avatar.setPose(ZiraPose.resolve(poseChoice,status,busy,WakeSession.active)) },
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
                        if(WakeSession.armed) disableWake()
                        else if(canInteract()) {
                            val permissions=mutableListOf(Manifest.permission.RECORD_AUDIO)
                            if(Build.VERSION.SDK_INT>=33)permissions.add(Manifest.permission.POST_NOTIFICATIONS)
                            if(permissions.any{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED})
                                wakePermissions.launch(permissions.toTypedArray())
                            else enableWake()
                        }
                    }, modifier = Modifier.weight(1f)) { Text(if(WakeSession.armed) "Mic off" else "Enable wake") }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick={openPage="wardrobe"}){Text("Wardrobe")}
                    TextButton(onClick={openPage="controls"}){Text("Controls")}
                    TextButton(onClick={openPage="memory"}){Text("Memory")}
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick={openPage="projects"}){Text("Projects")}
                    TextButton(onClick={openPage="privacy"}){Text("Privacy")}
                    TextButton(onClick={if(canInteract())showPoses=true}){Text("Poses")}
                    if(WakeSession.active) TextButton(onClick={WakeSession.end();answer("Text mode, sir.",spoken=false)}){Text("Go silent")}
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed=true
        WakeSession.listener=this
        guardHandler.removeCallbacks(guardCheck)
        guardHandler.post(guardCheck)
    }
    override fun onPause() {
        resumed=false
        guardHandler.removeCallbacks(guardCheck)
        suspendInteraction()
        if(WakeSession.listener===this) WakeSession.listener=null
        super.onPause()
    }
    override fun onDestroy() {
        guardHandler.removeCallbacksAndMessages(null)
        runCatching{unregisterReceiver(screenReceiver)}
        if(WakeSession.listener===this)WakeSession.listener=null
        if(::brain.isInitialized)brain.close()
        if(::voice.isInitialized)voice.shutdown()
        super.onDestroy()
    }
}
