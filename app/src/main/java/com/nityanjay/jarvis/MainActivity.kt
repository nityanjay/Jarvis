package com.nityanjay.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private val messages = mutableStateListOf<Message>()
    private var pending by mutableStateOf<Pair<String, Intent>?>(null)
    private var listening by mutableStateOf(false)
    private val prefs by lazy { getSharedPreferences("voice", MODE_PRIVATE) }
    private val speechRate get() = prefs.getFloat("rate", 0.8f)

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) listen() else reply("Microphone permission was not granted.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        messages.addAll(store.messages())
        tts = TextToSpeech(this) { }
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
        recognizer?.destroy()
        tts?.shutdown()
        store.close()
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
            Text("Try: open youtube · remember I like tea · show memory · forget 1 · speak slower · speak faster")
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
                TextButton(onClick = { handle(input); input = "" }) { Text("Send") }
                Button(onClick = { if (listening) stopListening() else startVoice() }) {
                    Text(if (listening) "Stop" else "Speak")
                }
            }
        }
        pending?.let { (label, intent) ->
            AlertDialog(
                onDismissRequest = { cancel() },
                title = { Text("Confirm action") },
                text = { Text(label) },
                confirmButton = {
                    TextButton(onClick = {
                        pending = null
                        runCatching { startActivity(intent) }
                            .onSuccess { reply("Android accepted: $label") }
                            .onFailure { reply("Could not do that: ${it.message}") }
                    }) { Text("Allow") }
                },
                dismissButton = { TextButton(onClick = { cancel() }) { Text("Cancel") } },
            )
        }
    }

    private fun cancel() {
        pending = null
        reply("Cancelled.")
    }

    private fun add(m: Message) {
        store.addMessage(m)
        messages.add(m)
    }

    private fun reply(text: String) {
        add(Message(false, text))
        tts?.setSpeechRate(speechRate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    private fun handle(raw: String) {
        if (raw.isBlank()) return
        add(Message(true, raw.trim()))
        when (val c = parse(raw)) {
            is Command.OpenApp -> openApp(c.name)
            Command.OpenSettings -> pending = "Open Android settings" to Intent(Settings.ACTION_SETTINGS)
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
            Command.Unknown -> reply("I only know a few commands so far. The AI model is not added yet.")
        }
    }

    private fun openApp(name: String) {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launcher, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
        val match = apps.firstOrNull { it.first.equals(name, ignoreCase = true) }
            ?: apps.singleOrNull { it.first.contains(name, ignoreCase = true) }
        val intent = match?.let { packageManager.getLaunchIntentForPackage(it.second) }
        if (match == null || intent == null) reply("I could not find one app called $name.")
        else pending = "Open ${match.first}" to intent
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
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle) {
                    listening = false
                    results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(::handle)
                }
                override fun onError(error: Int) {
                    listening = false
                    reply("Speech recognition failed (code $error).")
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
    }
}
