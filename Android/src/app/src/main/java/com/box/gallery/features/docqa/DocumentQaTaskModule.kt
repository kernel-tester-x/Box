package com.box.gallery.features.docqa

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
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

private class DocumentQaTask : CustomTask {
  override val task: Task = Task(
    id = "box_document_qa",
    label = "Document Q&A",
    category = Category.LLM,
    icon = Icons.Outlined.Description,
    description = "Ask questions about PDFs, notes, and Markdown documents offline using Rust BM25 RAG.",
    shortDescription = "Ask questions about PDFs",
    models = mutableListOf(
      Model(
        name = "Rust BM25 RAG",
        info = "Offline document chunking, BM25 excerpt retrieval, and grounded Q&A prompt builder.",
        url = "",
        sizeInBytes = 0L,
        downloadFileName = "",
        showBenchmarkButton = false,
        showRunAgainButton = false,
      ),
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
    DocumentQaScreen()
  }
}

@Module
@InstallIn(SingletonComponent::class)
internal object DocumentQaTaskModule {
  @Provides
  @IntoSet
  fun provideDocumentQa(): CustomTask = DocumentQaTask()
}
