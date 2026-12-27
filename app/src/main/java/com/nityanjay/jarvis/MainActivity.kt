package com.nityanjay.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private val messages = mutableStateListOf<Message>()
    private var speak = false
    private var callName = ""

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) call(callName) else reply("Contacts permission was not granted.")
        }
    @Volatile private var stopped = false
    private var listening by mutableStateOf(false)
    private val prefs by lazy { getSharedPreferences("voice", MODE_PRIVATE) }
    private val speechRate get() = prefs.getFloat("rate", 0.8f)

    private var brain: Brain? = null
    private val worker = Executors.newSingleThreadExecutor()
    private var status by mutableStateOf("No model loaded")
    private var busy by mutableStateOf(false)
    private val modelFile get() = File(filesDir, "model.litertlm")

    private val pickModel =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importModel(uri)
        }

    private var wakeOn by mutableStateOf(false)

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) listen() else reply("Microphone permission was not granted.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        messages.addAll(store.messages())
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) pickBestVoice()
        }
        if (modelFile.exists()) {
            busy = true
            worker.execute { loadModel() }
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF00D4FF),
                    background = Color(0xFF050B18),
                    surface = Color(0xFF0C1730),
                )
            ) { Surface(Modifier.fillMaxSize()) { Screen() } }
        }
    }

    override fun onDestroy() {
        stopService(Intent(this, WakeService::class.java))
        recognizer?.destroy()
        tts?.shutdown()
        store.close()
        worker.execute { brain?.close() }
        worker.shutdown()
        super.onDestroy()
    }

    @Composable
    private fun Screen() {
        var input by remember { mutableStateOf("") }
        val list = rememberLazyListState()
        LaunchedEffect(messages.size) {
            if (messages.isNotEmpty()) list.animateScrollToItem(messages.lastIndex)
        }
        Column(Modifier.safeDrawingPadding().padding(16.dp)) {
            Text("JARVIS", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text("Try: open youtube and search minecraft · do <task> · remember I like tea · show memory · forget 1 · speak slower · speak faster")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(status, Modifier.weight(1f))
                TextButton(onClick = { toggleWake() }) { Text(if (wakeOn) "Hey Yuji: on" else "Hey Yuji: off") }
                TextButton(enabled = !busy, onClick = { pickModel.launch(arrayOf("*/*")) }) { Text("Import model") }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
                items(messages) { m ->
                    Text(
                        (if (m.fromUser) "You: " else "Jarvis: ") + m.text,
                        Modifier.padding(vertical = 6.dp),
                        color = if (m.fromUser) Color.White else MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), label = { Text("Command") })
                TextButton(enabled = !busy, onClick = { handle(input); input = "" }) { Text("Send") }
                Button(onClick = { if (listening) stopListening() else startVoice() }) {
                    Text(if (listening) "Stop" else "Speak")
                }
            }
        }
    }

    private fun launch(label: String, intent: Intent) {
        runCatching { startActivity(intent) }
            .onSuccess { reply(label) }
            .onFailure { reply("Could not do that: ${it.message}") }
    }

    /** Opens the dialer with the number filled in. The user presses the call button. */
    private fun call(name: String) {
        if (name.matches(Regex("[+0-9 ()-]{5,}"))) return dial("this number", name)
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            callName = name
            contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            return
        }
        val matches = mutableListOf<Pair<String, String>>()
        contentResolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
            null, null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val who = cursor.getString(0) ?: continue
                val number = cursor.getString(1) ?: continue
                if (who.contains(name, ignoreCase = true)) matches.add(who to number)
            }
        }
        val exact = matches.filter { it.first.equals(name, ignoreCase = true) }
        val found = exact.ifEmpty { matches }.distinctBy { it.second.filter(Char::isDigit).takeLast(10) }
        if (found.isEmpty()) return reply("I found no contact called $name.")
        if (found.size > 1) {
            return reply("I found several numbers: " +
                found.take(5).joinToString { "${it.first} ${it.second}" } + ". Say call and the number.")
        }
        dial(found[0].first, found[0].second)
    }

    private fun dial(who: String, number: String) {
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
        if (intent.resolveActivity(packageManager) == null) reply("This device has no phone dialer.")
        else launch("Opening the dialer for $who. Press call.", intent)
    }

    private fun search(where: String, query: String) {
        val q = Uri.encode(query)
        val (url, app) = when (where) {
            "youtube" -> "https://www.youtube.com/results?search_query=$q" to "com.google.android.youtube"
            "play store" -> "market://search?q=$q" to "com.android.vending"
            "maps" -> "geo:0,0?q=$q" to "com.google.android.apps.maps"
            else -> "https://www.google.com/search?q=$q" to null
        }
        launch("Searching $where for $query", Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(app))
    }

    private fun startTask(goal: String) {
        val service = AgentService.instance
        if (brain == null) reply("Import a model first. Tasks need it.")
        else if (service == null) {
            reply("Turn on Jarvis in Accessibility settings, then ask again.")
            launch("Opening Accessibility settings", Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } else runTask(service, goal)
    }

    private fun runTask(service: AgentService, goal: String) {
        busy = true
        stopped = false
        status = "Working on your task..."
        service.showStop { stopped = true }
        worker.execute {
            val result = runCatching { steps(service, goal) }
                .getOrElse { "The task failed: ${it.message}" }
            runOnUiThread {
                service.hideStop()
                busy = false
                status = "Model ready"
                reply(result)
            }
        }
    }

    /** Runs on the worker thread. Stops after 10 steps at most. */
    private fun steps(service: AgentService, goal: String): String {
        val history = mutableListOf<String>()
        repeat(10) {
            if (stopped) return "Stopped."
            val screen = service.read() ?: return "I could not read the screen."
            val ownScreen = screen.packageName == packageName
            if (!ownScreen && isBlockedApp(screen.packageName)) {
                return "I don't control this app for safety. Please continue yourself."
            }
            val view = if (ownScreen) "Jarvis is showing. Open the app you need." else screen.describe()
            val reply = brain!!.nextStep("Goal: $goal\nDone so far: ${history.joinToString("; ")}\nScreen:\n$view")
            if (stopped) return "Stopped."
            val step = parseStep(reply) ?: return "I got confused and stopped."
            // The screen may have changed while the model was thinking.
            val now = service.read()
            if (now?.packageName != screen.packageName) return "The screen changed, so I stopped."
            val ok = when (step) {
                Step.Done -> return "I believe the task is finished. Please check."
                is Step.Open -> {
                    val intent = findApp(step.app)?.second ?: return "I could not find ${step.app}."
                    if (isBlockedApp(intent.`package` ?: intent.component?.packageName.orEmpty())) {
                        return "I don't control ${step.app} for safety."
                    }
                    service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }
                is Step.Tap -> {
                    if (ownScreen) return "I got confused and stopped."
                    val node = screen.nodes.getOrNull(step.index) ?: return "I got confused and stopped."
                    val label = screen.labels[step.index]
                    if (isRisky(label)) return "Next is \"$label\". Please tap that yourself if you want it."
                    node.refresh() && service.tap(node)
                }
                is Step.Type -> {
                    if (ownScreen) return "I got confused and stopped."
                    val node = screen.nodes.getOrNull(step.index) ?: return "I got confused and stopped."
                    node.refresh() && service.type(node, screen.labels[step.index], step.text)
                }
                is Step.Scroll -> !ownScreen && service.scroll(step.down)
                Step.Back -> !ownScreen && service.back()
            }
            history.add(reply.lineSequence().first().take(80) + if (ok) "" else " (failed)")
            Thread.sleep(1500)
        }
        return "I stopped after 10 steps. Please check the screen."
    }

    private fun pickBestVoice() {
        val engine = tts ?: return
        runCatching {
            engine.voices
                .filter {
                    it.locale.language == "en" && it.locale.country == "IN" &&
                        !it.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
                }
                .maxByOrNull { it.quality }
                ?.let { engine.voice = it }
        }
    }

    private fun add(m: Message) {
        store.addMessage(m)
        messages.add(m)
    }

    private fun reply(text: String) {
        add(Message(false, text))
        if (!speak) return
        tts?.setSpeechRate(speechRate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    private fun importModel(uri: Uri) {
        busy = true
        status = "Copying model. Keep the app open."
        worker.execute {
            val temp = File(filesDir, "model.tmp")
            val copied = runCatching {
                contentResolver.openInputStream(uri)!!.use { input ->
                    temp.outputStream().use { input.copyTo(it) }
                }
                brain?.close()
                brain = null
                check(temp.renameTo(modelFile)) { "Could not save the model" }
            }
            if (copied.isSuccess) loadModel()
            else {
                temp.delete()
                runOnUiThread {
                    busy = false
                    status = "Import failed: ${copied.exceptionOrNull()?.message}"
                }
            }
        }
    }

    private fun loadModel() {
        runOnUiThread { status = "Loading model..." }
        val result = runCatching { Brain(modelFile.path, cacheDir.path) }
        brain = result.getOrNull()
        runOnUiThread {
            busy = false
            status = result.fold(
                { if (it.usingGpu) "Model ready (GPU)" else "Model ready (CPU, slower)" },
                { "Model failed to load: ${it.message}" },
            )
        }
    }

    private fun think(text: String) {
        busy = true
        val facts = store.facts().takeLast(20).joinToString("\n") { it.second }
        val recent = messages.dropLast(1).takeLast(6)
            .joinToString("\n") { (if (it.fromUser) "User: " else "Jarvis: ") + it.text.take(300) }
        val prompt = "Saved facts:\n$facts\nRecent chat:\n$recent\nUser says: $text"
        worker.execute {
            val answer = runCatching { brain!!.ask(prompt) }
            runOnUiThread {
                busy = false
                answer.fold(
                    {
                        val command = fromModel(it)
                        when {
                            command == Command.Unknown -> reply(it)
                            !allowed(command, text) -> reply("I did not understand that.")
                            else -> run(command)
                        }
                    },
                    { reply("The model failed: ${it.message}") },
                )
            }
        }
    }

    private fun handle(raw: String, spoken: Boolean = false) {
        if (raw.isBlank() || busy) return
        speak = spoken
        if (!spoken) tts?.stop()
        add(Message(true, raw.trim()))
        val command = parse(raw)
        if (command == Command.Unknown && brain != null) think(raw.trim()) else run(command)
    }

    private fun run(c: Command) {
        when (c) {
            is Command.OpenApp -> openApp(c.name)
            Command.OpenSettings -> launch("Opening Android settings", Intent(Settings.ACTION_SETTINGS))
            is Command.Search -> search(c.where, c.query)
            is Command.Task -> startTask(c.goal)
            is Command.Call -> call(c.name)
            is Command.Remember -> reply("Saved as #${store.remember(c.fact)}.")
            Command.ShowMemory -> reply(
                store.facts().joinToString("\n") { "#${it.first} ${it.second}" }.ifEmpty { "Memory is empty." }
            )
            is Command.Forget -> reply(if (store.forget(c.id)) "Deleted #${c.id}." else "No memory #${c.id}.")
            is Command.ChangeSpeed -> {
                val rate = (speechRate + c.step).coerceIn(0.5f, 1.5f)
                prefs.edit().putFloat("rate", rate).apply()
                reply("Voice speed is now ${(rate * 100).roundToInt()} percent.")
            }
            Command.Unknown -> reply("I only know basic commands until you import a model.")
        }
    }

    private fun findApp(name: String): Pair<String, Intent>? {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
        val match = apps.firstOrNull { it.first.equals(name, ignoreCase = true) }
            ?: apps.singleOrNull { it.first.contains(name, ignoreCase = true) }
        val intent = match?.let { packageManager.getLaunchIntentForPackage(it.second) }
        return if (match == null || intent == null) null else match.first to intent
    }

    private fun openApp(name: String) {
        val app = findApp(name)
        if (app == null) reply("I could not find one app called $name.")
        else launch("Opening ${app.first}", app.second)
    }

    private fun wake(action: String? = null) {
        val intent = Intent(this, WakeService::class.java).setAction(action)
        runCatching { startForegroundService(intent) }
            .onFailure { reply("Could not start the wake word: ${it.message}") }
    }

    private fun toggleWake() {
        if (wakeOn) {
            stopService(Intent(this, WakeService::class.java))
            wakeOn = false
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else if (AgentService.instance == null) {
            launch("Turn on Jarvis in Accessibility, then tap Hey Yuji again.",
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } else {
            wakeOn = true
            wake()
        }
    }

    private fun resumeWake() {
        if (wakeOn) wake()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("listen", false)) {
            // Wait until the screen is in front before opening the microphone.
            window.decorView.postDelayed({ startVoice() }, 500)
        }
    }

    private fun startVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            reply("No speech recognition service is available on this device.")
            return
        }
        tts?.stop()
        if (wakeOn) wake(WakeService.PAUSE)
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle) {
                    listening = false
                    results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { handle(it, spoken = true) }
                    resumeWake()
                }
                override fun onError(error: Int) {
                    listening = false
                    reply("Speech recognition failed (code $error).")
                    resumeWake()
                }
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            )
        }
        listening = true
    }

    private fun stopListening() {
        recognizer?.cancel()
        listening = false
        resumeWake()
    }
}
