package com.box.gallery.features.sound

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.runtime.Composable
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope

private fun builtInSoundModel(name: String, info: String): Model = Model(
  name = name,
  info = info,
  url = "",
  sizeInBytes = 0L,
  downloadFileName = "",
  showBenchmarkButton = false,
  showRunAgainButton = false,
)

private class TextToSpeechTask : CustomTask {
  override val task: Task = Task(
    id = "box_tts",
    label = "Text to Speech",
    category = Category.VOICE,
    icon = Icons.Outlined.RecordVoiceOver,
    description = "On-device text-to-speech powered by Rust sentence chunking and Android neural TTS.",
    shortDescription = "On-device TTS",
    models = mutableListOf(
      builtInSoundModel("Rust + Neural TTS", "Offline text-to-speech with speed, pitch, and WAV export."),
    ),
  )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) = onDone("")

  override fun cleanUpModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: () -> Unit,
  ) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    TextToSpeechScreen()
  }
}

private class SoundGenTask : CustomTask {
  override val task: Task = Task(
    id = "box_soundgen",
    label = "SoundGen",
    category = Category.VOICE,
    icon = Icons.Outlined.GraphicEq,
    description = "Generate ambient and musical 16-bit PCM WAV audio offline in pure Rust.",
    shortDescription = "On-device audio synthesis",
    models = mutableListOf(
      builtInSoundModel("Rust DSP Synth", "Procedural Rain, Ocean, Lo-Fi Pad, Focus Drone, Chimes, and Campfire."),
    ),
  )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) = onDone("")

  override fun cleanUpModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: () -> Unit,
  ) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    SoundGenScreen()
  }
}

private class LiveTranslatorTask : CustomTask {
  override val task: Task = Task(
    id = "box_live_translator",
    label = "Live Translator",
    category = Category.VOICE,
    icon = Icons.Outlined.Translate,
    description = "Capture live speech across languages and play back spoken output offline.",
    shortDescription = "Speak across languages",
    models = mutableListOf(
      builtInSoundModel("On-Device Speech", "Offline microphone capture + multilingual speech synthesis."),
    ),
  )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) = onDone("")

  override fun cleanUpModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: () -> Unit,
  ) = onDone()

  @Composable
  override fun MainScreen(data: Any) {
    LiveTranslatorScreen()
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object RustSoundTasksModule {
  @Provides @IntoSet fun provideTts(): CustomTask = TextToSpeechTask()
  @Provides @IntoSet fun provideSoundGen(): CustomTask = SoundGenTask()
  @Provides @IntoSet fun provideLiveTranslator(): CustomTask = LiveTranslatorTask()
}
