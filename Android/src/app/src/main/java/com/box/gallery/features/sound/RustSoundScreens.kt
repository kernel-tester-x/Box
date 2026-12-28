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
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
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
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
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
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

// ── 1. Text to Speech (Voice Studio) ─────────────────────────────────────────

private data class TtsLangOption(val label: String, val locale: Locale)

private val TTS_LANG_OPTIONS = listOf(
  TtsLangOption("English (US)", Locale.US),
  TtsLangOption("English (UK)", Locale.UK),
  TtsLangOption("English (IN)", Locale.forLanguageTag("en-IN")),
  TtsLangOption("Hindi", Locale.forLanguageTag("hi-IN")),
  TtsLangOption("Bengali", Locale.forLanguageTag("bn-IN")),
  TtsLangOption("Spanish", Locale.forLanguageTag("es-ES")),
  TtsLangOption("French", Locale.FRANCE),
  TtsLangOption("German", Locale.GERMANY),
  TtsLangOption("Japanese", Locale.JAPAN),
  TtsLangOption("Korean", Locale.KOREA),
)

private fun rankOfflineVoices(allVoices: Collection<Voice>, locale: Locale): List<Voice> {
  val offline = allVoices.filter { !it.isNetworkConnectionRequired }
  val exactRegion = offline.filter {
    it.locale.language.equals(locale.language, ignoreCase = true) &&
      it.locale.country.equals(locale.country, ignoreCase = true)
  }
  val sameLang = if (exactRegion.isNotEmpty()) {
    exactRegion
  } else {
    offline.filter { it.locale.language.equals(locale.language, ignoreCase = true) }
  }
  return sameLang
    .sortedWith(
      compareByDescending<Voice> { it.quality }
        .thenByDescending {
          val n = it.name.lowercase(Locale.ROOT)
          if ("neural" in n || "wavenet" in n || "local" in n) 1 else 0
        }
        .thenBy { it.latency }
        .thenBy { it.name },
    )
    .take(8)
}

private fun formatVoiceChipLabel(voice: Voice, index: Int): String {
  val tier = when {
    voice.quality >= Voice.QUALITY_VERY_HIGH -> "HD+"
    voice.quality >= Voice.QUALITY_HIGH -> "HD"
    else -> "Std"
  }
  val country = voice.locale.country.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
  return "$tier Voice ${index + 1}$country"
}

@Composable
fun TextToSpeechScreen(modifier: Modifier = Modifier) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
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
  var selectedLang by remember { mutableStateOf(TTS_LANG_OPTIONS.first()) }
  var availableVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
  var selectedVoice by remember { mutableStateOf<Voice?>(null) }

  val ttsRef = remember { arrayOfNulls<TextToSpeech>(1) }
  val lastUtteranceIdRef = remember { arrayOfNulls<String>(1) }
  val pendingExportFileRef = remember { arrayOfNulls<File>(1) }

  fun applyLanguageAndBestVoice(engine: TextToSpeech, lang: TtsLangOption) {
    engine.language = lang.locale
    val ranked = runCatching { rankOfflineVoices(engine.voices.orEmpty(), lang.locale) }.getOrDefault(emptyList())
    availableVoices = ranked
    val best = ranked.firstOrNull()
    selectedVoice = best
    if (best != null) {
      runCatching { engine.voice = best }
    }
  }

  DisposableEffect(context) {
    val engine = TextToSpeech(context) { status ->
      val ok = (status == TextToSpeech.SUCCESS)
      scope.launch(Dispatchers.Main) {
        ttsReady = ok
        val e = ttsRef[0]
        if (ok && e != null) {
          applyLanguageAndBestVoice(e, selectedLang)
        }
      }
    }
    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
      override fun onStart(utteranceId: String?) {
        if (utteranceId != "box_tts_export") {
          scope.launch(Dispatchers.Main) { isSpeaking = true }
        }
      }

      override fun onDone(utteranceId: String?) {
        if (utteranceId == "box_tts_export") {
          val file = pendingExportFileRef[0]
          pendingExportFileRef[0] = null
          if (file != null && file.exists()) {
            scope.launch {
              val saved = withContext(Dispatchers.IO) {
                val bytes = runCatching { file.readBytes() }.getOrNull()
                runCatching { file.delete() }
                bytes != null && saveWavToMusic(context, bytes, "box_tts_${selectedLang.locale.language}")
              }
              Toast.makeText(
                context,
                if (saved) "Saved WAV to Music/Box Studio" else "Could not save WAV",
                Toast.LENGTH_SHORT,
              ).show()
            }
          }
        } else if (utteranceId == lastUtteranceIdRef[0]) {
          scope.launch(Dispatchers.Main) { isSpeaking = false }
        }
      }

      @Deprecated("Deprecated in Java")
      override fun onError(utteranceId: String?) {
        scope.launch(Dispatchers.Main) { isSpeaking = false }
      }

      override fun onError(utteranceId: String?, errorCode: Int) {
        scope.launch(Dispatchers.Main) { isSpeaking = false }
      }
    })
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
              text = when {
                isSpeaking -> "Speaking · HD"
                selectedVoice != null -> "${selectedLang.label} · Offline"
                chunkCount > 0 -> "$chunkCount chunks · Rust"
                else -> "Voice Studio"
              },
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        Text(
          text = "Offline HD neural voice studio with Rust sentence chunking and WAV export.",
          style = ClearType.Caption,
          color = c.inkSoft,
        )
      }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Language", style = ClearType.BodyStrong, color = c.ink)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TTS_LANG_OPTIONS.forEach { lang ->
            DeskChip(
              label = lang.label,
              selected = selectedLang.label == lang.label,
              onClick = {
                selectedLang = lang
                ttsRef[0]?.let { applyLanguageAndBestVoice(it, lang) }
                feel(Feel.Tick)
              },
            )
          }
        }

        if (availableVoices.isNotEmpty()) {
          Text("Offline Voice", style = ClearType.BodyStrong, color = c.ink)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            availableVoices.forEachIndexed { idx, voice ->
              DeskChip(
                label = formatVoiceChipLabel(voice, idx),
                selected = selectedVoice?.name == voice.name,
                onClick = {
                  selectedVoice = voice
                  runCatching { ttsRef[0]?.voice = voice }
                  feel(Feel.Tick)
                },
              )
            }
          }
        }

        OutlinedTextField(
          value = inputText,
          onValueChange = { inputText = it },
          label = { Text("Text to speak", style = ClearType.Label) },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 124.dp),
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
              if (inputText.isBlank()) return@GlassPill
              val chunks = BoxEngineBridge.ttsNormalizeChunks(inputText, 240)
              chunkCount = chunks.size
              selectedVoice?.let { runCatching { engine.voice = it } }
                ?: run { engine.language = selectedLang.locale }
              engine.setSpeechRate(speechRate)
              engine.setPitch(pitch)
              engine.stop()
              val lastId = "box_tts_${chunks.lastIndex}"
              lastUtteranceIdRef[0] = lastId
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
            Text(if (isSpeaking) "Restart" else "Speak", style = ClearType.Label, maxLines = 1, softWrap = false)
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
              selectedVoice?.let { runCatching { engine.voice = it } }
                ?: run { engine.language = selectedLang.locale }
              engine.setSpeechRate(speechRate)
              engine.setPitch(pitch)
              val tempOut = File(context.cacheDir, "box_tts_${System.currentTimeMillis()}.wav")
              pendingExportFileRef[0] = tempOut
              val res = engine.synthesizeToFile(inputText, Bundle(), tempOut, "box_tts_export")
              if (res != TextToSpeech.SUCCESS) {
                pendingExportFileRef[0] = null
                Toast.makeText(context, "WAV export failed", Toast.LENGTH_SHORT).show()
              }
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

// ── 2. SoundGen (Prompt-Driven 44.1 kHz Stereo Rust Synthesizer) ─────────────

private data class SoundInspiration(val label: String, val prompt: String)

private val SOUND_INSPIRATIONS = listOf(
  SoundInspiration("Thunderstorm", "Heavy midnight thunderstorm with rain, rolling thunder, and wind"),
  SoundInspiration("Lo-Fi Piano", "Warm slow lofi piano chords with soft vinyl crackle and gentle rain"),
  SoundInspiration("Cyberpunk Bass", "Dark fast cyberpunk synth bass with punchy drums and wide reverb"),
  SoundInspiration("Forest Dawn", "Peaceful morning forest with singing birds, gentle breeze, and chimes"),
  SoundInspiration("Sci-Fi Laser", "Futuristic sci-fi laser beam and deep space drone"),
  SoundInspiration("Campfire", "Cozy crackling campfire at night with crickets and distant wind"),
  SoundInspiration("Ocean Waves", "Calm rolling ocean waves on a quiet beach with soft drone"),
  SoundInspiration("Heartbeat", "Tense slow cinematic heartbeat with dark ambient wind"),
)

@Composable
fun SoundGenScreen(modifier: Modifier = Modifier) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val feel = rememberFeel()

  var promptText by remember { mutableStateOf(SOUND_INSPIRATIONS.first().prompt) }
  var durationSecs by remember { mutableFloatStateOf(8f) }
  var generating by remember { mutableStateOf(false) }
  var playing by remember { mutableStateOf(false) }
  var elapsedMs by remember { mutableLongStateOf(0L) }
  var generatedWav by remember { mutableStateOf<ByteArray?>(null) }
  var tempFile by remember { mutableStateOf<File?>(null) }

  val playerRef = remember { arrayOfNulls<MediaPlayer>(1) }

  DisposableEffect(Unit) {
    onDispose {
      playerRef[0]?.run {
        runCatching { if (isPlaying) stop() }
        runCatching { release() }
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
              text = if (elapsedMs > 0L) "$elapsedMs ms · Stereo" else "44.1 kHz · Rust",
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        Text(
          text = "Describe any soundscape, SFX, or music loop — synthesized locally in 44.1 kHz stereo Rust with zero downloads.",
          style = ClearType.Caption,
          color = c.inkSoft,
        )
      }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = promptText,
          onValueChange = { promptText = it },
          label = { Text("Describe any sound or music...", style = ClearType.Label) },
          placeholder = {
            Text(
              "e.g. heavy rain with thunder, lofi piano, laser, sirens, ocean...",
              style = ClearType.Caption,
            )
          },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.ink,
            unfocusedBorderColor = c.ink.copy(alpha = 0.22f),
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
          ),
        )

        Text("Quick Ideas", style = ClearType.BodyStrong, color = c.ink)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SOUND_INSPIRATIONS.forEach { idea ->
            DeskChip(
              label = idea.label,
              selected = promptText == idea.prompt,
              onClick = {
                promptText = idea.prompt
                feel(Feel.Tick)
              },
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Duration", style = ClearType.BodyStrong, color = c.ink)
          Text(
            text = "${durationSecs.toInt()}s · 44.1 kHz Stereo",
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
              if (generating || promptText.isBlank()) return@GlassPill
              stopPlayback()
              generating = true
              feel(Feel.Confirm)
              scope.launch {
                val started = System.nanoTime()
                val wav = withContext(Dispatchers.Default) {
                  BoxEngineBridge.audioSynthesizeWav(promptText.trim(), durationSecs, 44100)
                }
                val file = withContext(Dispatchers.IO) {
                  val f = File(context.cacheDir, "box_soundgen_preview.wav")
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
                  val slug = promptText
                    .lowercase(Locale.ROOT)
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .take(24)
                    .ifBlank { "sound" }
                  val ok = withContext(Dispatchers.IO) {
                    saveWavToMusic(context, bytes, "box_$slug")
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

// ── 3. Live Translator (Offline ML Kit Neural Translation) ───────────────────

private data class TranslatorLang(
  val bcp47: String,
  val mlKitCode: String,
  val label: String,
  val locale: Locale,
)

private val TRANSLATOR_LANGS = listOf(
  TranslatorLang("en-US", TranslateLanguage.ENGLISH, "English", Locale.US),
  TranslatorLang("hi-IN", TranslateLanguage.HINDI, "Hindi", Locale.forLanguageTag("hi-IN")),
  TranslatorLang("bn-IN", TranslateLanguage.BENGALI, "Bengali", Locale.forLanguageTag("bn-IN")),
  TranslatorLang("es-ES", TranslateLanguage.SPANISH, "Spanish", Locale.forLanguageTag("es-ES")),
  TranslatorLang("fr-FR", TranslateLanguage.FRENCH, "French", Locale.FRANCE),
  TranslatorLang("de-DE", TranslateLanguage.GERMAN, "German", Locale.GERMANY),
  TranslatorLang("ja-JP", TranslateLanguage.JAPANESE, "Japanese", Locale.JAPAN),
  TranslatorLang("ko-KR", TranslateLanguage.KOREAN, "Korean", Locale.KOREA),
  TranslatorLang("zh-CN", TranslateLanguage.CHINESE, "Chinese", Locale.SIMPLIFIED_CHINESE),
  TranslatorLang("ar-SA", TranslateLanguage.ARABIC, "Arabic", Locale.forLanguageTag("ar-SA")),
  TranslatorLang("pt-BR", TranslateLanguage.PORTUGUESE, "Portuguese", Locale.forLanguageTag("pt-BR")),
  TranslatorLang("ru-RU", TranslateLanguage.RUSSIAN, "Russian", Locale.forLanguageTag("ru-RU")),
  TranslatorLang("it-IT", TranslateLanguage.ITALIAN, "Italian", Locale.ITALY),
  TranslatorLang("ta-IN", TranslateLanguage.TAMIL, "Tamil", Locale.forLanguageTag("ta-IN")),
  TranslatorLang("te-IN", TranslateLanguage.TELUGU, "Telugu", Locale.forLanguageTag("te-IN")),
  TranslatorLang("mr-IN", TranslateLanguage.MARATHI, "Marathi", Locale.forLanguageTag("mr-IN")),
)

@Composable
fun LiveTranslatorScreen(modifier: Modifier = Modifier) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val feel = rememberFeel()

  var sourceLang by remember { mutableStateOf(TRANSLATOR_LANGS[0]) }
  var targetLang by remember { mutableStateOf(TRANSLATOR_LANGS[1]) }
  var listening by remember { mutableStateOf(false) }
  var translating by remember { mutableStateOf(false) }
  var sourceText by remember { mutableStateOf("") }
  var translatedText by remember { mutableStateOf("") }
  var statusNote by remember { mutableStateOf("Tap Listen or type a phrase — translates offline via ML Kit") }

  val ttsRef = remember { arrayOfNulls<TextToSpeech>(1) }
  val recognizerRef = remember { arrayOfNulls<SpeechRecognizer>(1) }
  val translatorRef = remember { arrayOfNulls<Translator>(1) }
  val activePairRef = remember { arrayOfNulls<Pair<String, String>>(1) }

  DisposableEffect(context) {
    val tts = TextToSpeech(context) {}
    ttsRef[0] = tts
    onDispose {
      recognizerRef[0]?.destroy()
      recognizerRef[0] = null
      runCatching { translatorRef[0]?.close() }
      translatorRef[0] = null
      activePairRef[0] = null
      tts.stop()
      tts.shutdown()
      ttsRef[0] = null
    }
  }

  fun speakTranslated(textToSpeak: String, lang: TranslatorLang) {
    if (textToSpeak.isBlank()) return
    val tts = ttsRef[0] ?: return
    val bestVoice = runCatching { rankOfflineVoices(tts.voices.orEmpty(), lang.locale).firstOrNull() }.getOrNull()
    if (bestVoice != null) {
      runCatching { tts.voice = bestVoice }
    } else {
      tts.language = lang.locale
    }
    val chunks = BoxEngineBridge.ttsNormalizeChunks(textToSpeak, 240)
    chunks.forEachIndexed { idx, chunk ->
      val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
      tts.speak(chunk, mode, null, "box_tr_$idx")
    }
  }

  fun performTranslation(text: String, speakAfter: Boolean) {
    val cleaned = text.trim()
    if (cleaned.isBlank()) return
    if (sourceLang.mlKitCode == targetLang.mlKitCode) {
      translatedText = cleaned
      statusNote = "Source and target languages are the same"
      if (speakAfter) speakTranslated(cleaned, targetLang)
      return
    }
    if (translating) return
    translating = true
    val src = sourceLang
    val dst = targetLang
    statusNote = "Preparing ${src.label} → ${dst.label} offline model..."
    scope.launch {
      val result = runCatching {
        val pair = src.mlKitCode to dst.mlKitCode
        val client = if (activePairRef[0] == pair && translatorRef[0] != null) {
          translatorRef[0]!!
        } else {
          runCatching { translatorRef[0]?.close() }
          val opts = TranslatorOptions.Builder()
            .setSourceLanguage(src.mlKitCode)
            .setTargetLanguage(dst.mlKitCode)
            .build()
          Translation.getClient(opts).also {
            translatorRef[0] = it
            activePairRef[0] = pair
          }
        }
        val conditions = DownloadConditions.Builder().build()
        withTimeout(60_000L) {
          client.downloadModelIfNeeded(conditions).awaitTask()
        }
        statusNote = "Translating to ${dst.label}..."
        withTimeout(15_000L) {
          client.translate(cleaned).awaitTask()
        }
      }
      translating = false
      result.onSuccess { out ->
        translatedText = out
        statusNote = "Translated ${src.label} → ${dst.label} (offline)"
        if (speakAfter) speakTranslated(out, dst)
      }.onFailure { err ->
        statusNote = "Translation error: ${err.message ?: "check connection for first-time ~30 MB model download"}"
      }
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
          sourceText = text
          performTranslation(text, speakAfter = true)
        }
      }
      override fun onPartialResults(partialResults: Bundle?) {
        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        if (!partial.isNullOrBlank()) sourceText = partial
      }
      override fun onEvent(eventType: Int, params: Bundle?) {}
    })
    recognizerRef[0] = sr
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_LANGUAGE, sourceLang.bcp47)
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
          GlassPill(
            onClick = {
              val prevSrc = sourceLang
              sourceLang = targetLang
              targetLang = prevSrc
              if (translatedText.isNotBlank()) {
                val prevText = sourceText
                sourceText = translatedText
                translatedText = prevText
              }
              feel(Feel.Tick)
            },
          ) {
            Text(
              text = "${sourceLang.label} ",
              style = ClearType.Label,
              maxLines = 1,
              softWrap = false,
            )
            Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap languages", modifier = Modifier.size(16.dp))
            Text(
              text = " ${targetLang.label}",
              style = ClearType.Label,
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
        Text("From", style = ClearType.BodyStrong, color = c.ink)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TRANSLATOR_LANGS.forEach { lang ->
            DeskChip(
              label = lang.label,
              selected = sourceLang.mlKitCode == lang.mlKitCode,
              onClick = { sourceLang = lang; feel(Feel.Tick) },
            )
          }
        }

        Text("To", style = ClearType.BodyStrong, color = c.ink)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TRANSLATOR_LANGS.forEach { lang ->
            DeskChip(
              label = lang.label,
              selected = targetLang.mlKitCode == lang.mlKitCode,
              onClick = { targetLang = lang; feel(Feel.Tick) },
            )
          }
        }

        OutlinedTextField(
          value = sourceText,
          onValueChange = { sourceText = it },
          label = { Text("Original (${sourceLang.label})", style = ClearType.Label) },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp),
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
            modifier = Modifier.weight(1.05f),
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
              performTranslation(sourceText, speakAfter = false)
              feel(Feel.Confirm)
            },
            modifier = Modifier.weight(1.05f),
          ) {
            if (translating) {
              CircularProgressIndicator(
                color = c.ink,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
              )
            } else {
              Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text("Translate", style = ClearType.Label, maxLines = 1, softWrap = false)
          }
        }
      }
    }

    if (translatedText.isNotBlank()) {
      GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Translation (${targetLang.label})", style = ClearType.BodyStrong, color = c.ink)
            GlassPill(
              onClick = {
                speakTranslated(translatedText, targetLang)
                feel(Feel.Tap)
              },
            ) {
              Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(17.dp))
              Spacer(Modifier.width(6.dp))
              Text("Speak", style = ClearType.Label, maxLines = 1, softWrap = false)
            }
          }
          Text(
            text = translatedText,
            style = ClearType.Body,
            color = c.ink,
          )
        }
      }
    }
  }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
  addOnSuccessListener { result ->
    if (cont.isActive) cont.resume(result)
  }
  addOnFailureListener { exc ->
    if (cont.isActive) cont.resumeWithException(exc)
  }
  addOnCanceledListener {
    if (cont.isActive) cont.cancel()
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
