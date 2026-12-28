package com.box.gallery.features.sound

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.box.gallery.core.BoxEngineBridge
import com.box.gallery.ui.glass.DeskChip
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassCard
import com.box.gallery.ui.glass.GlassPill
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.rememberFeel
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── 1. Text to Speech ────────────────────────────────────────────────────────

@Composable
fun TextToSpeechScreen(modifier: Modifier = Modifier) {
  val c = clear
  val context = LocalContext.current
  val feel = rememberFeel()

  var inputText by remember {
    mutableStateOf(
      "Box runs privately on your device with a native Rust core and minimal studio glass.",
    )
  }
  var speechRate by remember { mutableFloatStateOf(1.0f) }
  var pitch by remember { mutableFloatStateOf(1.0f) }
  var isSpeaking by remember { mutableStateOf(false) }
  var chunkCount by remember { mutableStateOf(0) }
  var ttsReady by remember { mutableStateOf(false) }

  val ttsRef = remember { arrayOfNulls<TextToSpeech>(1) }

  DisposableEffect(context) {
    val engine = TextToSpeech(context) { status ->
      ttsReady = (status == TextToSpeech.SUCCESS)
      if (ttsReady) {
        ttsRef[0]?.language = Locale.getDefault()
      }
    }
    ttsRef[0] = engine
    onDispose {
      engine.stop()
      engine.shutdown()
      ttsRef[0] = null
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .navigationBarsPadding(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Text to Speech", style = ClearType.CardTitle, color = c.ink)
          Box(
            modifier = Modifier
              .clip(CircleShape)
              .background(c.ink.copy(alpha = 0.08f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text(
              text = if (chunkCount > 0) "$chunkCount chunks · Rust" else "On-device TTS",
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        Text(
          text = "Rust sentence chunker + Android neural offline speech synthesis.",
          style = ClearType.Caption,
          color = c.inkSoft,
        )
      }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = inputText,
          onValueChange = { inputText = it },
          label = { Text("Text to speak", style = ClearType.Label) },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 130.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.ink,
            unfocusedBorderColor = c.ink.copy(alpha = 0.22f),
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
          ),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Speed", style = ClearType.BodyStrong, color = c.ink)
          Text(
            text = String.format(Locale.US, "%.2f×", speechRate),
            style = ClearType.Label,
            color = c.inkSoft,
            maxLines = 1,
            softWrap = false,
          )
        }
        Slider(
          value = speechRate,
          onValueChange = { speechRate = it },
          valueRange = 0.5f..2.0f,
          colors = SliderDefaults.colors(
            thumbColor = c.ink,
            activeTrackColor = c.ink,
            inactiveTrackColor = c.ink.copy(alpha = 0.18f),
          ),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Pitch", style = ClearType.BodyStrong, color = c.ink)
          Text(
            text = String.format(Locale.US, "%.2f×", pitch),
            style = ClearType.Label,
            color = c.inkSoft,
            maxLines = 1,
            softWrap = false,
          )
        }
        Slider(
          value = pitch,
          onValueChange = { pitch = it },
          valueRange = 0.6f..1.6f,
          colors = SliderDefaults.colors(
            thumbColor = c.ink,
            activeTrackColor = c.ink,
            inactiveTrackColor = c.ink.copy(alpha = 0.18f),
          ),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          GlassPill(
            onClick = {
              val engine = ttsRef[0]
              if (!ttsReady || engine == null) {
                Toast.makeText(context, "Initializing TTS engine...", Toast.LENGTH_SHORT).show()
                return@GlassPill
              }
              val chunks = BoxEngineBridge.ttsNormalizeChunks(inputText, 240)
              chunkCount = chunks.size
              engine.setSpeechRate(speechRate)
              engine.setPitch(pitch)
              engine.stop()
              chunks.forEachIndexed { idx, chunk ->
                val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                engine.speak(chunk, mode, null, "box_tts_$idx")
              }
              isSpeaking = true
              feel(Feel.Confirm)
            },
            tint = if (c.dark) Color(0xFFD97757) else Color(0xFF1A1A18),
            modifier = Modifier.weight(1.2f),
          ) {
            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Speak", style = ClearType.Label, maxLines = 1, softWrap = false)
          }

          GlassPill(
            onClick = {
              ttsRef[0]?.stop()
              isSpeaking = false
              feel(Feel.Tick)
            },
            modifier = Modifier.weight(0.9f),
          ) {
            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Stop", style = ClearType.Label, maxLines = 1, softWrap = false)
          }

          GlassPill(
            onClick = {
              val engine = ttsRef[0]
              if (!ttsReady || engine == null || inputText.isBlank()) return@GlassPill
              engine.setSpeechRate(speechRate)
              engine.setPitch(pitch)
              val outFile = File(context.cacheDir, "box_tts_${System.currentTimeMillis()}.wav")
              val res = engine.synthesizeToFile(inputText, Bundle(), outFile, "box_tts_export")
              Toast.makeText(
                context,
                if (res == TextToSpeech.SUCCESS) "Exported WAV to cache" else "Export failed",
                Toast.LENGTH_SHORT,
              ).show()
              feel(Feel.Confirm)
            },
            modifier = Modifier.weight(0.9f),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("WAV", style = ClearType.Label, maxLines = 1, softWrap = false)
          }
        }
      }
    }
  }
}

// ── 2. SoundGen (Pure-Rust Procedural Synthesizer) ───────────────────────────

private data class SoundPreset(val id: String, val label: String, val caption: String)

private val SOUND_PRESETS = listOf(
  SoundPreset("rain", "Rain", "Pink-filtered rainfall ambience"),
  SoundPreset("ocean", "Ocean", "Slow rolling coastal surf"),
  SoundPreset("lofi", "Lo-Fi Pad", "Warm major-7th harmonic pad"),
  SoundPreset("drone", "Focus Drone", "Deep grounding binaural fifth"),
  SoundPreset("chimes", "Warm Chimes", "Pentatonic bell overtones"),
  SoundPreset("campfire", "Campfire", "Low hearth rumble & crackle"),
)

@Composable
fun SoundGenScreen(modifier: Modifier = Modifier) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val feel = rememberFeel()

  var selectedPreset by remember { mutableStateOf(SOUND_PRESETS.first()) }
  var durationSecs by remember { mutableFloatStateOf(6f) }
  var generating by remember { mutableStateOf(false) }
  var playing by remember { mutableStateOf(false) }
  var elapsedMs by remember { mutableLongStateOf(0L) }
  var generatedWav by remember { mutableStateOf<ByteArray?>(null) }
  var tempFile by remember { mutableStateOf<File?>(null) }

  val playerRef = remember { arrayOfNulls<MediaPlayer>(1) }

  DisposableEffect(Unit) {
    onDispose {
      playerRef[0]?.run {
        if (isPlaying) stop()
        release()
      }
      playerRef[0] = null
    }
  }

  fun stopPlayback() {
    playerRef[0]?.run {
      runCatching { if (isPlaying) stop() }
      runCatching { release() }
    }
    playerRef[0] = null
    playing = false
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .navigationBarsPadding(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("SoundGen", style = ClearType.CardTitle, color = c.ink)
          Box(
            modifier = Modifier
              .clip(CircleShape)
              .background(c.ink.copy(alpha = 0.08f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text(
              text = if (elapsedMs > 0L) "$elapsedMs ms · Rust DSP" else "16-bit PCM · Rust",
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        Text(
          text = "Pure-Rust procedural audio synthesis with zero downloads.",
          style = ClearType.Caption,
          color = c.inkSoft,
        )
      }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Soundscape Preset", style = ClearType.BodyStrong, color = c.ink)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SOUND_PRESETS.forEach { preset ->
            DeskChip(
              label = preset.label,
              selected = selectedPreset.id == preset.id,
              onClick = {
                selectedPreset = preset
                feel(Feel.Tick)
              },
            )
          }
        }
        Text(text = selectedPreset.caption, style = ClearType.Caption, color = c.inkSoft)

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Duration", style = ClearType.BodyStrong, color = c.ink)
          Text(
            text = "${durationSecs.toInt()}s · 22.05 kHz",
            style = ClearType.Label,
            color = c.inkSoft,
            maxLines = 1,
            softWrap = false,
          )
        }
        Slider(
          value = durationSecs,
          onValueChange = { durationSecs = it },
          valueRange = 3f..20f,
          steps = 16,
          colors = SliderDefaults.colors(
            thumbColor = c.ink,
            activeTrackColor = c.ink,
            inactiveTrackColor = c.ink.copy(alpha = 0.18f),
          ),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          GlassPill(
            onClick = {
              if (generating) return@GlassPill
              stopPlayback()
              generating = true
              feel(Feel.Confirm)
              scope.launch {
                val started = System.nanoTime()
                val wav = withContext(Dispatchers.Default) {
                  BoxEngineBridge.audioSynthesizeWav(selectedPreset.id, durationSecs, 22050)
                }
                val file = withContext(Dispatchers.IO) {
                  val f = File(context.cacheDir, "box_soundgen_${selectedPreset.id}.wav")
                  f.writeBytes(wav)
                  f
                }
                elapsedMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
                generatedWav = wav
                tempFile = file
                generating = false
              }
            },
            tint = if (c.dark) Color(0xFFD97757) else Color(0xFF1A1A18),
            modifier = Modifier.weight(1.3f),
          ) {
            if (generating) {
              CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
              )
            } else {
              Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text("Generate", style = ClearType.Label, maxLines = 1, softWrap = false)
          }

          if (tempFile != null) {
            GlassPill(
              onClick = {
                if (playing) {
                  stopPlayback()
                } else {
                  val f = tempFile ?: return@GlassPill
                  runCatching {
                    val mp = MediaPlayer().apply {
                      setDataSource(f.absolutePath)
                      prepare()
                      setOnCompletionListener { playing = false }
                      start()
                    }
                    playerRef[0] = mp
                    playing = true
                  }
                }
                feel(Feel.Tap)
              },
              modifier = Modifier.weight(0.95f),
            ) {
              Icon(
                imageVector = if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(if (playing) "Stop" else "Play", style = ClearType.Label, maxLines = 1, softWrap = false)
            }

            GlassPill(
              onClick = {
                val bytes = generatedWav ?: return@GlassPill
                scope.launch {
                  val ok = withContext(Dispatchers.IO) {
                    saveWavToMusic(context, bytes, "box_${selectedPreset.id}")
                  }
                  Toast.makeText(
                    context,
                    if (ok) "Saved to Music/Box Studio" else "Could not save WAV",
                    Toast.LENGTH_SHORT,
                  ).show()
                }
              },
              modifier = Modifier.weight(0.95f),
            ) {
              Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Save", style = ClearType.Label, maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }
  }
}

// ── 3. Live Translator ───────────────────────────────────────────────────────

private data class TranslatorLang(val code: String, val label: String, val locale: Locale)

private val TRANSLATOR_LANGS = listOf(
  TranslatorLang("en-US", "English", Locale.US),
  TranslatorLang("hi-IN", "Hindi", Locale.forLanguageTag("hi-IN")),
  TranslatorLang("bn-IN", "Bengali", Locale.forLanguageTag("bn-IN")),
  TranslatorLang("es-ES", "Spanish", Locale.forLanguageTag("es-ES")),
  TranslatorLang("fr-FR", "French", Locale.FRANCE),
  TranslatorLang("de-DE", "German", Locale.GERMANY),
  TranslatorLang("ja-JP", "Japanese", Locale.JAPAN),
)

@Composable
fun LiveTranslatorScreen(modifier: Modifier = Modifier) {
  val c = clear
  val context = LocalContext.current
  val feel = rememberFeel()

  var sourceLang by remember { mutableStateOf(TRANSLATOR_LANGS[0]) }
  var targetLang by remember { mutableStateOf(TRANSLATOR_LANGS[1]) }
  var listening by remember { mutableStateOf(false) }
  var transcript by remember { mutableStateOf("") }
  var statusNote by remember { mutableStateOf("Tap Listen and speak clearly") }

  val ttsRef = remember { arrayOfNulls<TextToSpeech>(1) }
  val recognizerRef = remember { arrayOfNulls<SpeechRecognizer>(1) }

  DisposableEffect(context) {
    val tts = TextToSpeech(context) {}
    ttsRef[0] = tts
    onDispose {
      recognizerRef[0]?.destroy()
      recognizerRef[0] = null
      tts.stop()
      tts.shutdown()
      ttsRef[0] = null
    }
  }

  fun startListening() {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) {
      statusNote = "On-device speech recognizer unavailable on this device"
      return
    }
    recognizerRef[0]?.destroy()
    val sr = SpeechRecognizer.createSpeechRecognizer(context)
    sr.setRecognitionListener(object : RecognitionListener {
      override fun onReadyForSpeech(params: Bundle?) {
        listening = true
        statusNote = "Listening (${sourceLang.label})..."
      }
      override fun onBeginningOfSpeech() {}
      override fun onRmsChanged(rmsdB: Float) {}
      override fun onBufferReceived(buffer: ByteArray?) {}
      override fun onEndOfSpeech() { listening = false }
      override fun onError(error: Int) {
        listening = false
        statusNote = "Speech capture stopped (code $error)"
      }
      override fun onResults(results: Bundle?) {
        listening = false
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val text = matches?.firstOrNull().orEmpty()
        if (text.isNotBlank()) {
          transcript = text
          statusNote = "Captured ${text.length} chars · Ready to speak in ${targetLang.label}"
        }
      }
      override fun onPartialResults(partialResults: Bundle?) {
        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        if (!partial.isNullOrBlank()) transcript = partial
      }
      override fun onEvent(eventType: Int, params: Bundle?) {}
    })
    recognizerRef[0] = sr
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, sourceLang.code)
      putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }
    sr.startListening(intent)
  }

  val micPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) startListening()
    else statusNote = "Microphone permission is required for live voice capture"
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .navigationBarsPadding(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Live Translator", style = ClearType.CardTitle, color = c.ink)
          Box(
            modifier = Modifier
              .clip(CircleShape)
              .background(c.ink.copy(alpha = 0.08f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text(
              text = "${sourceLang.label} → ${targetLang.label}",
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        Text(text = statusNote, style = ClearType.Caption, color = c.inkSoft)
      }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Speak In", style = ClearType.BodyStrong, color = c.ink)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TRANSLATOR_LANGS.forEach { lang ->
            DeskChip(
              label = lang.label,
              selected = sourceLang.code == lang.code,
              onClick = { sourceLang = lang; feel(Feel.Tick) },
            )
          }
        }

        Text("Output Voice", style = ClearType.BodyStrong, color = c.ink)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TRANSLATOR_LANGS.forEach { lang ->
            DeskChip(
              label = lang.label,
              selected = targetLang.code == lang.code,
              onClick = { targetLang = lang; feel(Feel.Tick) },
            )
          }
        }

        OutlinedTextField(
          value = transcript,
          onValueChange = { transcript = it },
          label = { Text("Captured speech / phrase", style = ClearType.Label) },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 110.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.ink,
            unfocusedBorderColor = c.ink.copy(alpha = 0.22f),
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
          ),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          GlassPill(
            onClick = {
              if (listening) {
                recognizerRef[0]?.stopListening()
                listening = false
              } else {
                val hasPerm = ContextCompat.checkSelfPermission(
                  context,
                  Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasPerm) startListening()
                else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
              }
              feel(Feel.Confirm)
            },
            tint = if (c.dark) Color(0xFFD97757) else Color(0xFF1A1A18),
            modifier = Modifier.weight(1.1f),
          ) {
            Icon(
              imageVector = if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(if (listening) "Stop Mic" else "Listen", style = ClearType.Label, maxLines = 1, softWrap = false)
          }

          GlassPill(
            onClick = {
              if (transcript.isBlank()) return@GlassPill
              val tts = ttsRef[0] ?: return@GlassPill
              tts.language = targetLang.locale
              val chunks = BoxEngineBridge.ttsNormalizeChunks(transcript, 240)
              chunks.forEachIndexed { idx, chunk ->
                val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                tts.speak(chunk, mode, null, "box_tr_$idx")
              }
              feel(Feel.Tap)
            },
            modifier = Modifier.weight(1.1f),
          ) {
            Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Speak Output", style = ClearType.Label, maxLines = 1, softWrap = false)
          }
        }
      }
    }
  }
}

private fun saveWavToMusic(context: Context, wavBytes: ByteArray, prefix: String): Boolean {
  return runCatching {
    val name = "${prefix}_${System.currentTimeMillis()}.wav"
    val values = ContentValues().apply {
      put(MediaStore.Audio.Media.DISPLAY_NAME, name)
      put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
      put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Box Studio")
    }
    val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
      ?: return false
    context.contentResolver.openOutputStream(uri)?.use { it.write(wavBytes) } ?: return false
    true
  }.getOrDefault(false)
}
