package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                override fun onError(error: Int) { statusCallback?.invoke("Couldn't hear that. Tap and try again.") }
                override fun onResults(results: Bundle?) {
                    resultCallback?.invoke(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        setContent { JarvisScreen(::listen, ::speak, ::setCallbacks) }
    }

    private fun setCallbacks(result: (String) -> Unit, status: (String) -> Unit) {
        resultCallback = result
        statusCallback = status
    }

    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to JARVIS")
        }
        recognizer?.startListening(intent) ?: statusCallback?.invoke("Speech recognition unavailable.")
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale("en", "IN")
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
    setCallbacks: ((String) -> Unit, (String) -> Unit) -> Unit
) {
    var status by remember { mutableStateOf("Ready when you are, Sir") }
    var heard by remember { mutableStateOf("Tap the orb and say a command") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) listen() else status = "Microphone permission is required"
    }

    setCallbacks({ phrase ->
        heard = phrase.ifBlank { "I didn't catch that." }
        val c = phrase.lowercase(Locale.getDefault())
        val reply = when {
            c.contains("hello") || c.contains("hi") || c.contains("jarvis") || c.contains("नमस्ते") ->
                "Hello Sir. JARVIS is ready."
            c.contains("settings") || c.contains("सेटिंग") -> {
                context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Opening Settings."
            }
            c.contains("youtube") || c.contains("यूट्यूब") -> {
                val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                if (launch != null) { context.startActivity(launch); "Opening YouTube." }
                else "YouTube app wasn't found."
            }
            c.contains("time") || c.contains("samay") || c.contains("समय") ->
                "The time is " + SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            else -> "I heard: $phrase. More abilities will be added in the next version."
        }
        status = reply
        speak(reply)
    }, { status = it })

    MaterialTheme(colorScheme = darkColorScheme(
        background = Color(0xFF050B16), surface = Color(0xFF101B2D), primary = Color(0xFF55D6FF)
    )) {
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF071426), Color(0xFF030711))))
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text("J A R V I S", color = Color(0xFF7DE3FF), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Your personal AI assistant", color = Color(0xFF9DB6C8))
                Button(
                    onClick = {
                        status = "Starting microphone…"
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
                        else permission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.size(190.dp), shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF123B59))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("◉", color = Color(0xFF72E4FF), fontSize = 64.sp)
                        Text("TAP TO TALK", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(status, color = Color(0xFF75DFFF), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF101B2D))) {
                    Column(Modifier.padding(18.dp)) {
                        Text("YOU SAID", color = Color(0xFF6E9DB4), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(heard, color = Color.White, fontSize = 16.sp)
                    }
                }
                Text("VOICE ASSISTANT • HINDI + ENGLISH", color = Color(0xFF52788E), fontSize = 10.sp)
            }
        }
    }
}
