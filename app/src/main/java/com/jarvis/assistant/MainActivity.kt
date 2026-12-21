package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.AlarmClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import android.os.Handler
import android.os.Looper
import java.util.concurrent.TimeUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class ChatLine(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var resultCallback: ((String) -> Unit)? = null
    private var statusCallback: ((String) -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder().callTimeout(45, TimeUnit.SECONDS).build()
    private val prefs by lazy { getSharedPreferences("jarvis_private_settings", MODE_PRIVATE) }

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
        setContent { JarvisScreen(::listen, ::speak, ::setCallbacks, ::handleCommand, ::askOnline, { prefs.getString("openai_api_key", "").orEmpty() }, { prefs.edit().putString("openai_api_key", it.trim()).apply() }, ::setWakeListening) }
    }

    private fun setWakeListening(enabled: Boolean) {
        val intent = Intent(this, WakeWordService::class.java)
        if (enabled) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                statusCallback?.invoke("Microphone permission is required for Hey JARVIS.")
                return
            }
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        } else stopService(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("jarvis_wake", false)) {
            statusCallback?.invoke("Hey JARVIS detected. Listening…")
            mainHandler.postDelayed({ listen() }, 500)
        }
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

    private fun handleCommand(raw: String): String? {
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
                else -> null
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

    private fun askOnline(prompt: String, callback: (String) -> Unit) {
        val key = prefs.getString("openai_api_key", "").orEmpty()
        if (key.isBlank()) { callback("Online AI is not configured. Tap API settings and add your OpenAI API key. Keep it private."); return }
        Thread {
            val answer = try {
                val messages = JSONArray().put(JSONObject().put("role", "system").put("content", "You are JARVIS, a helpful personal voice assistant. Reply in the user's language, especially Hindi or Hinglish. Be concise for spoken answers. Never claim you performed a phone action unless the app actually did it.")).put(JSONObject().put("role", "user").put("content", prompt))
                val payload = JSONObject().put("model", "gpt-4o-mini").put("messages", messages).put("temperature", 0.5)
                val request = Request.Builder().url("https://api.openai.com/v1/chat/completions").header("Authorization", "Bearer " + key).header("Content-Type", "application/json").post(payload.toString().toRequestBody("application/json".toMediaType())).build()
                http.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) "Online AI request failed (" + response.code + "). Check your API key and internet connection."
                    else JSONObject(raw).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")?.takeIf { it.isNotBlank() } ?: "I couldn't create an answer. Please try again."
                }
            } catch (_: Exception) { "I couldn't connect to online AI. Please check your internet connection and API key." }
            mainHandler.post { callback(answer) }
        }.start()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("en", "IN"))
            val maleVoice = tts?.voices?.firstOrNull {
                it.locale.language == "en" && (it.name.contains("male", true) || it.name.contains("david", true) || it.name.contains("alex", true))
            }
            if (maleVoice != null) tts?.voice = maleVoice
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
    handleCommand: (String) -> String?,
    askOnline: (String, (String) -> Unit) -> Unit,
    initialKey: () -> String,
    saveKey: (String) -> Unit,
    setWakeListening: (Boolean) -> Unit
) {
    var status by remember { mutableStateOf("Ready when you are, Sir") }
    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf(initialKey()) }
    var busy by remember { mutableStateOf(false) }
    var wakeEnabled by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf(ChatLine("Hello Sir. I'm JARVIS. Tap the microphone or type a command.", false)) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) listen() else status = "Microphone permission is required."
    }

    fun submit(text: String) {
        if (text.isBlank()) return
        messages.add(ChatLine(text.trim(), true))
        input = ""
        val reply = handleCommand(text)
        if (reply != null) {
            messages.add(ChatLine(reply, false)); status = "Ready"; speak(reply)
        } else {
            busy = true; status = "JARVIS is thinking online…"
            askOnline(text) { onlineReply -> messages.add(ChatLine(onlineReply, false)); busy = false; status = "Ready"; speak(onlineReply) }
        }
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(painter = painterResource(id = R.drawable.jarvis_logo), contentDescription = "JARVIS neon AI logo", modifier = Modifier.size(48.dp))
                    Column {
                        Text("J A R V I S", color = Color(0xFF7DE3FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("PERSONAL VOICE ASSISTANT • ONLINE AI", color = Color(0xFF7896AD), fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { apiKey = initialKey(); showSettings = true }) { Text("⚙ API", color = Color(0xFF8BEAFF), fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { wakeEnabled = !wakeEnabled; setWakeListening(wakeEnabled); status = if (wakeEnabled) "Hey JARVIS background listening requested" else "Wake word stopped" }) {
                        Text(if (wakeEnabled) "● WAKE ON" else "○ WAKE OFF", color = Color(0xFF8BEAFF), fontSize = 10.sp)
                    }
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
                Button(onClick = { submit(input) }, enabled = !busy, shape = CircleShape, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(52.dp)) {
                    Text(if (busy) "…" else "➤", fontSize = 22.sp)
                }
            }
            Spacer(Modifier.height(5.dp))
            Text("Try: “open YouTube” • “what time is it?” • “set alarm 6:30”", color = Color(0xFF66839A), fontSize = 10.sp)
            if (showSettings) AlertDialog(onDismissRequest = { showSettings = false }, title = { Text("Online AI setup") }, text = { Column { Text("Paste your OpenAI API key. It is saved in this app's private storage; do not share it or commit it to GitHub."); Spacer(Modifier.height(12.dp)); OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("OpenAI API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation()) } }, confirmButton = { TextButton(onClick = { saveKey(apiKey); showSettings = false }) { Text("Save key") } }, dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancel") } })
        }
    }
}
