package com.box.gallery.features.docqa

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.box.gallery.core.BoxEngineBridge
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassCard
import com.box.gallery.ui.glass.GlassPill
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.rememberFeel
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DocumentQaScreen(modifier: Modifier = Modifier) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val feel = rememberFeel()

  var docTitle by remember { mutableStateOf("No document loaded") }
  var rawText by remember { mutableStateOf("") }
  var chunks by remember { mutableStateOf<List<String>>(emptyList()) }
  var pdfPageCount by remember { mutableIntStateOf(0) }
  var pdfPreview by remember { mutableStateOf<Bitmap?>(null) }
  var question by remember { mutableStateOf("") }
  var retrieved by remember { mutableStateOf<List<String>>(emptyList()) }
  var builtPrompt by remember { mutableStateOf("") }
  var elapsedMs by remember { mutableLongStateOf(0L) }

  val docPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      scope.launch {
        val name = queryDisplayName(context, uri) ?: "Document"
        docTitle = name
        val isPdf = name.endsWith(".pdf", ignoreCase = true)
        if (isPdf) {
          val (preview, pages, extracted) = withContext(Dispatchers.IO) {
            inspectPdf(context, uri)
          }
          pdfPreview = preview
          pdfPageCount = pages
          rawText = extracted
        } else {
          pdfPreview = null
          pdfPageCount = 0
          rawText = withContext(Dispatchers.IO) {
            runCatching {
              context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
          }
        }
        chunks = withContext(Dispatchers.Default) {
          BoxEngineBridge.ragChunkDocument(rawText, chunkSize = 550, overlap = 80)
        }
        retrieved = emptyList()
        builtPrompt = ""
        feel(Feel.Confirm)
      }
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
    // Header
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Document Q&A", style = ClearType.CardTitle, color = c.ink)
          Box(
            modifier = Modifier
              .clip(CircleShape)
              .background(c.ink.copy(alpha = 0.08f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text(
              text = if (chunks.isNotEmpty()) "${chunks.size} chunks · BM25" else "Rust RAG",
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        Text(
          text = "Pick a PDF, TXT, or Markdown file — Box chunks and ranks answers offline in Rust.",
          style = ClearType.Caption,
          color = c.inkSoft,
        )
      }
    }

    // Document loader & preview
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Description, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
            Text(
              text = if (pdfPageCount > 0) "$docTitle ($pdfPageCount pp)" else docTitle,
              style = ClearType.BodyStrong,
              color = c.ink,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(Modifier.width(8.dp))
          GlassPill(
            onClick = {
              docPicker.launch(arrayOf("application/pdf", "text/plain", "text/markdown"))
            },
            height = 40.dp,
          ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Open File", style = ClearType.Label, maxLines = 1, softWrap = false)
          }
        }

        pdfPreview?.let { bmp ->
          Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "PDF Page 1 Preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .fillMaxWidth()
              .aspectRatio((bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.65f, 1.5f))
              .clip(RoundedRectangle(18.dp))
              .background(Color.White),
          )
        }

        OutlinedTextField(
          value = rawText,
          onValueChange = {
            rawText = it
            chunks = BoxEngineBridge.ragChunkDocument(it, chunkSize = 550, overlap = 80)
          },
          label = { Text("Document text (loaded or pasted)", style = ClearType.Label) },
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 110.dp, max = 180.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.ink,
            unfocusedBorderColor = c.ink.copy(alpha = 0.22f),
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
          ),
        )
      }
    }

    // Question & BM25 Retrieval
    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = question,
          onValueChange = { question = it },
          label = { Text("Ask a question about this document", style = ClearType.Label) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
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
              if (rawText.isBlank() || question.isBlank()) {
                Toast.makeText(context, "Load or paste text and enter a question", Toast.LENGTH_SHORT).show()
                return@GlassPill
              }
              scope.launch {
                val started = System.nanoTime()
                val activeChunks = chunks.ifEmpty {
                  BoxEngineBridge.ragChunkDocument(rawText, 550, 80)
                }
                val hits = withContext(Dispatchers.Default) {
                  BoxEngineBridge.ragRetrieveChunks(activeChunks, question, topK = 3)
                }
                val prompt = withContext(Dispatchers.Default) {
                  BoxEngineBridge.ragBuildQaPrompt(docTitle, hits, question)
                }
                elapsedMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
                chunks = activeChunks
                retrieved = hits
                builtPrompt = prompt
                feel(Feel.Confirm)
              }
            },
            tint = if (c.dark) Color(0xFFD97757) else Color(0xFF1A1A18),
            modifier = Modifier.weight(1.25f),
          ) {
            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Retrieve Answer", style = ClearType.Label, maxLines = 1, softWrap = false)
          }

          if (builtPrompt.isNotBlank()) {
            GlassPill(
              onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Box RAG Prompt", builtPrompt))
                Toast.makeText(context, "Copied grounded prompt for LLM Chat", Toast.LENGTH_SHORT).show()
                feel(Feel.Tick)
              },
              modifier = Modifier.weight(0.95f),
            ) {
              Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
              Spacer(Modifier.width(6.dp))
              Text("Copy Prompt", style = ClearType.Label, maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }

    // Ranked excerpts
    if (retrieved.isNotEmpty()) {
      GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedRectangle(24.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Top Grounded Excerpts", style = ClearType.BodyStrong, color = c.ink)
            Text(
              text = "$elapsedMs ms · Rust",
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
          retrieved.forEachIndexed { idx, excerpt ->
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedRectangle(16.dp))
                .background(c.ink.copy(alpha = 0.05f))
                .padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text("Excerpt ${idx + 1}", style = ClearType.Eyebrow, color = c.inkSoft)
              Text(excerpt, style = ClearType.Body, color = c.ink)
            }
          }
        }
      }
    }
  }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
  return runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
      if (c.moveToFirst()) c.getString(0) else null
    }
  }.getOrNull()
}

private fun inspectPdf(context: Context, uri: Uri): Triple<Bitmap?, Int, String> {
  var preview: Bitmap? = null
  var pageCount = 0
  runCatching {
    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
      PdfRenderer(pfd).use { renderer ->
        pageCount = renderer.pageCount
        if (pageCount > 0) {
          renderer.openPage(0).use { page ->
            val scale = (720f / page.width.coerceAtLeast(1)).coerceIn(0.5f, 2f)
            val bmp = Bitmap.createBitmap(
              (page.width * scale).toInt().coerceAtLeast(1),
              (page.height * scale).toInt().coerceAtLeast(1),
              Bitmap.Config.ARGB_8888,
            )
            bmp.eraseColor(android.graphics.Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            preview = bmp
          }
        }
      }
    }
  }
  // Extract readable ASCII/UTF-8 text strings from uncompressed PDF streams as lightweight offline fallback
  val rawBytes = runCatching {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
  }.getOrNull() ?: ByteArray(0)
  val extracted = extractLightweightPdfText(rawBytes)
  return Triple(preview, pageCount, extracted)
}

private fun extractLightweightPdfText(bytes: ByteArray): String {
  if (bytes.isEmpty()) return ""
  val ascii = bytes.toString(Charsets.ISO_8859_1)
  val matches = Regex("\\(([\\x20-\\x7E]{4,})\\)").findAll(ascii)
    .map { it.groupValues[1].replace("\\(", "(").replace("\\)", ")").trim() }
    .filter { it.any(Char::isLetter) }
    .take(300)
    .joinToString(" ")
  return matches.trim()
}
