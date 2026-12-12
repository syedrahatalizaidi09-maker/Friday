package com.friday.tutor.ui

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friday.tutor.data.ProfileStore
import com.friday.tutor.practice.Compare
import com.friday.tutor.practice.PhraseBank
import com.friday.tutor.practice.WordResult
import java.util.Locale

/**
 * Offline speaking practice: Friday reads a sentence (phone's text-to-speech), the learner repeats it,
 * and the phone's speech recognizer checks it word by word. Works without internet when the phone
 * has the offline English speech pack (Google app / Speech Services).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PracticeScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val profile = remember { ProfileStore.load(ctx) }
    val categories = remember { listOf(PhraseBank.MY) + PhraseBank.sentences.keys }
    var category by remember { mutableStateOf(PhraseBank.MY) }
    val list = remember(category) { PhraseBank.forLearner(profile, category).shuffled() }
    var index by remember(category) { mutableIntStateOf(0) }
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<Pair<Int, List<WordResult>>?>(null) }
    var info by remember { mutableStateOf("") }
    var level by remember { mutableFloatStateOf(0f) }
    var slow by remember { mutableStateOf(false) }

    val target = list.getOrNull(index % maxOf(1, list.size)) ?: ""

    // text to speech
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var ref: TextToSpeech? = null
        ref = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ref?.setLanguage(Locale.US)
                // prefer a female voice if the phone has one
                try {
                    ref?.voices?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                        ?.firstOrNull { it.name.contains("female", true) || it.name.contains("#f", true) }
                        ?.let { ref?.setVoice(it) }
                } catch (_: Exception) {}
                ttsReady = true
            }
        }
        ref!!
    }
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(ctx)) SpeechRecognizer.createSpeechRecognizer(ctx) else null
    }
    DisposableEffect(Unit) {
        onDispose {
            try { tts.stop(); tts.shutdown() } catch (_: Exception) {}
            try { recognizer?.destroy() } catch (_: Exception) {}
        }
    }

    fun speak(text: String) {
        if (!ttsReady) { info = "Text-to-speech is not ready on this phone."; return }
        tts.setSpeechRate(if (slow) 0.7f else 0.95f)
        tts.setPitch(1.1f)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "friday")
    }

    fun listen() {
        val r = recognizer ?: run { info = "Speech recognition is not available on this phone."; return }
        heard = ""; result = null; info = ""
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false; level = 0f }
            override fun onError(error: Int) {
                listening = false; level = 0f
                info = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything. Tap 🎤 and try again."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Offline English speech pack not found. Download it: Settings → Google → Voice → Offline speech recognition."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Please allow microphone permission."
                    else -> "Could not listen (error $error). Try again."
                }
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                heard = text
                result = Compare.score(target, text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { heard = it }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try { r.startListening(intent) } catch (e: Exception) { info = "Could not start listening." }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("Practice (offline)", onBack)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            categories.forEach { c ->
                val sel = c == category
                Text(
                    c, color = if (sel) Bg else TextMain, fontSize = 13.sp,
                    modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50))
                        .background(if (sel) Pink else Card)
                        .clickable { category = c; heard = ""; result = null; info = "" }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (list.isEmpty()) {
                Text("No sentences yet.", color = TextDim)
                return@Column
            }
            Text("Sentence ${index % list.size + 1} of ${list.size}", color = TextDim, fontSize = 12.sp)
            SectionCard {
                val r = result
                if (r == null) {
                    Text(target, color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                } else {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        r.second.forEach { w ->
                            Text(w.word + " ", color = if (w.ok) Green else Red, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { speak(target) }) { Text("🔊 Listen") }
                OutlinedButton(onClick = { slow = !slow; speak(target) }) { Text(if (slow) "🐢 Slow: on" else "🐢 Slow") }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.size((96 + 30 * level).dp).clip(CircleShape)
                    .background(if (listening) Red else Pink)
                    .clickable { if (!listening) listen() else recognizer?.stopListening() },
                contentAlignment = Alignment.Center
            ) { Text("🎤", fontSize = 40.sp) }
            Text(if (listening) "Listening… say the sentence" else "Tap and repeat the sentence", color = TextDim, fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp))

            if (heard.isNotBlank()) {
                Text("You said: “$heard”", color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 14.dp))
            }
            result?.let { (score, words) ->
                val missed = words.filter { !it.ok }.map { it.word }
                val (msg, color) = when {
                    score >= 90 -> "Excellent! 🌟 $score%" to Green
                    score >= 70 -> "Good job! 👍 $score%" to Amber
                    else -> "Let's try again 💪 $score%" to Red
                }
                Text(msg, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                if (missed.isNotEmpty()) {
                    Text("Practise these words: ${missed.joinToString(", ")}", color = TextDim, fontSize = 13.sp,
                        textAlign = TextAlign.Center)
                    Row(Modifier.padding(top = 6.dp)) {
                        missed.take(4).forEach { w ->
                            Text("🔊 $w", color = Pink, fontSize = 13.sp,
                                modifier = Modifier.padding(4.dp).clip(RoundedCornerShape(50)).background(Card)
                                    .clickable { speak(w) }.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
            }
            if (info.isNotBlank()) Text(info, color = Amber, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp))

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { index++; heard = ""; result = null; info = ""; speak(list[index % list.size]) },
                colors = ButtonDefaults.buttonColors(containerColor = Violet)
            ) { Text("Next sentence ➜", color = Color.White) }
        }
    }
}
