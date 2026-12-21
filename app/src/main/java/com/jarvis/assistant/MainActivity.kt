package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ChatLine(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var resultCallback: ((String) -> Unit)? = null
    private var statusCallback: ((String) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { statusCallback?.invoke("Listening…") }
                override fun onBeginningOfSpeech() { statusCallback?.invoke("I'm listening") }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { statusCallback?.invoke("Thinking…") }
                override fun onError(error: Int) { statusCallback?.invoke("I couldn't hear that. Please try again.") }
                override fun onResults(results: Bundle?) {
                    resultCallback?.invoke(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        setContent { JarvisScreen(::listen, ::speak, ::setCallbacks, ::handleCommand) }
    }

    private fun setCallbacks(result: (String) -> Unit, status: (String) -> Unit) {
        resultCallback = result
        statusCallback = status
    }

    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to JARVIS")
        }
        recognizer?.startListening(intent) ?: statusCallback?.invoke("Speech recognition is unavailable on this phone.")
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    private fun handleCommand(raw: String): String {
        val phrase = raw.trim()
        val c = phrase.lowercase(Locale.ROOT)
        return try {
            when {
                phrase.isBlank() -> "Please say or type a command, Sir."
                c.contains("hello") || c.contains("hi") || c.contains("hey jarvis") || c.contains("नमस्ते") || c == "jarvis" ->
                    "Hello Sir! I'm JARVIS. How can I help you?"
                c.contains("time") || c.contains("samay") || c.contains("समय") ->
                    "The time is " + SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                c.contains("date") || c.contains("today") || c.contains("तारीख") || c.contains("आज कौन सा दिन") ->
                    "Today is " + SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(Date())
                c.contains("youtube") || c.contains("यूट्यूब") -> {
                    openApp("com.google.android.youtube", "YouTube")
                }
                c.contains("whatsapp") || c.contains("व्हाट्सएप") -> {
                    openApp("com.whatsapp", "WhatsApp")
                }
                c.contains("chrome") || c.contains("browser") || c.contains("इंटरनेट") ->
                    openApp("com.android.chrome", "Chrome")
                c.contains("settings") || c.contains("सेटिंग") -> {
                    startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                    "Opening phone settings."
                }
                c.startsWith("search ") || c.startsWith("खोजो ") || c.startsWith("google ") -> {
                    val query = phrase.substringAfter(' ').trim()
                    startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query))
                    "Searching the web for $query."
                }
                c.contains("open google") || c.contains("गूगल खोलो") -> {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
                    "Opening Google."
                }
                c.contains("call ") || c.startsWith("dial ") || c.contains("कॉल करो") -> {
                    val number = phrase.filter { it.isDigit() || it == '+' }
                    if (number.isNotBlank()) {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
                        "Opening the dialer for $number."
                    } else "Tell me the phone number you want to call."
                }
                c.contains("alarm") || c.contains("अलार्म") -> {
                    val match = Regex("(\\d{1,2})[:.]?(\\d{2})?").find(phrase)
                    if (match != null) {
                        val hour = match.groupValues[1].toInt().coerceIn(0, 23)
                        val minute = match.groupValues[2].ifBlank { "0" }.toInt().coerceIn(0, 59)
                        startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_MESSAGE, "JARVIS alarm"))
                        "Setting an alarm for %02d:%02d.".format(hour, minute)
                    } else "Say a time, for example: set alarm 6:30."
                }
                c.contains("map") || c.contains("direction") || c.contains("रास्ता") -> {
                    val query = phrase.substringAfter("to", "").ifBlank { phrase.substringAfter("for", "") }.trim()
                    val uri = if (query.isBlank()) "geo:0,0?q=nearby places" else "google.navigation:q=" + Uri.encode(query)
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                    "Opening Maps."
                }
                c.contains("who are you") || c.contains("तुम कौन") ->
                    "I'm JARVIS, your personal voice assistant. I can open apps, search the web, tell time and date, and help with phone shortcuts."
                c.contains("thank") || c.contains("धन्यवाद") -> "You're welcome, Sir."
                else -> "I heard: $phrase. I can currently open apps, search Google, open settings, dial a number, set an alarm, and tell the time or date."
            }
        } catch (_: Exception) {
            "I couldn't complete that action. Please check whether the required app is installed."
        }
    }

    private fun openApp(packageName: String, label: String): String {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        if (launch != null) startActivity(launch) else return "$label is not installed on this phone."
        return "Opening $label."
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("en", "IN"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.US
            }
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun JarvisScreen(
    listen: () -> Unit,
    speak: (String) -> Unit,
    setCallbacks: ((String) -> Unit, (String) -> Unit) -> Unit,
    handleCommand: (String) -> String
) {
    var status by remember { mutableStateOf("Ready when you are, Sir") }
    var input by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf(ChatLine("Hello Sir. I'm JARVIS. Tap the microphone or type a command.", false)) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) listen() else status = "Microphone permission is required."
    }

    fun submit(text: String) {
        if (text.isBlank()) return
        messages.add(ChatLine(text.trim(), true))
        val reply = handleCommand(text)
        messages.add(ChatLine(reply, false))
        status = "Ready"
        speak(reply)
        input = ""
    }

    setCallbacks({ phrase ->
        if (phrase.isNotBlank()) submit(phrase)
        else status = "I didn't catch that. Try again."
    }, { status = it })

    MaterialTheme(colorScheme = darkColorScheme(
        background = Color(0xFF050914), surface = Color(0xFF101A2B), primary = Color(0xFF55D6FF)
    )) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0B1B32), Color(0xFF030711))))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("J A R V I S", color = Color(0xFF7DE3FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("PERSONAL VOICE ASSISTANT", color = Color(0xFF7896AD), fontSize = 10.sp, letterSpacing = 1.5.sp)
                }
                Surface(shape = CircleShape, color = Color(0xFF12334B)) {
                    Text("AI", color = Color(0xFF8BEAFF), modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp), fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Button(
                    onClick = {
                        status = "Starting microphone…"
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.size(112.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF12456A))
                ) {
                    Text("◉", color = Color(0xFF9AEFFF), fontSize = 48.sp)
                }
            }
            Text(status, color = Color(0xFF8BE5FF), fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(12.dp))

            Text("CONVERSATION", color = Color(0xFF7196B0), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages) { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (line.fromUser) Color(0xFF164C6A) else Color(0xFF142238),
                            modifier = Modifier.widthIn(max = 310.dp)
                        ) {
                            Column(Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
                                Text(if (line.fromUser) "YOU" else "JARVIS", color = if (line.fromUser) Color(0xFFB9EDFF) else Color(0xFF71DFFF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                Text(line.text, color = Color.White, fontSize = 15.sp)
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Ask JARVIS…", color = Color(0xFF8195A9)) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit(input) }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF55D6FF),
                        unfocusedBorderColor = Color(0xFF34506A),
                        cursorColor = Color(0xFF55D6FF)
                    )
                )
                Button(onClick = { submit(input) }, shape = CircleShape, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(52.dp)) {
                    Text("➤", fontSize = 22.sp)
                }
            }
            Spacer(Modifier.height(5.dp))
            Text("Try: “open YouTube” • “what time is it?” • “set alarm 6:30”", color = Color(0xFF66839A), fontSize = 10.sp)
        }
    }
}
