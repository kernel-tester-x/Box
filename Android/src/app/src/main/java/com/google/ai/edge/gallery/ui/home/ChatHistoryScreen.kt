package com.google.ai.edge.gallery.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.HorizontalDivider
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassBackButton
import com.box.gallery.ui.glass.Squircle
import com.box.gallery.ui.glass.flatWash
import com.box.gallery.ui.glass.GlassCircle
import com.box.gallery.ui.glass.GlassIcon
import com.box.gallery.ui.glass.GlassPill
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.WashPanel
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.box.gallery.ui.theme.glowing
import com.box.gallery.ui.theme.middleTruncate
import com.google.ai.edge.gallery.data.local.entities.Conversation
import com.google.ai.edge.gallery.data.local.entities.Message
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatHistoryScreen(
  navigateUp: () -> Unit,
  navController: NavController? = null,
  modelManagerViewModel: ModelManagerViewModel? = null,
  viewModel: ChatHistoryViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val c = clear
  val conversations by viewModel.conversations.collectAsState()
  val selectedMessages by viewModel.selectedMessages.collectAsState()
  var showDeleteAllDialog by remember { mutableStateOf(false) }
  var selectedConversation by remember { mutableStateOf<Conversation?>(null) }
  var searchQuery by remember { mutableStateOf("") }
  val filteredConversations by remember(conversations, searchQuery) {
    derivedStateOf {
      if (searchQuery.isEmpty()) conversations
      else conversations.filter {
        it.title.contains(searchQuery, ignoreCase = true) ||
          it.modelName.contains(searchQuery, ignoreCase = true)
      }
    }
  }
  var conversationToRename by remember { mutableStateOf<Conversation?>(null) }
  var showSettingsDialog by remember { mutableStateOf(false) }

  Scaffold(
    modifier = Modifier.fillMaxSize().background(c.desk),
    containerColor = c.desk,
    topBar = {
      TopAppBar(
        modifier = Modifier.padding(horizontal = 8.dp),
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 6.dp),
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
            Text(
              "Box",
              style = ClearType.Headline.glowing(c),
              color = c.hero,
            )
          }
        },
        navigationIcon = {
          GlassBackButton(onBack = navigateUp, label = "Back", immediate = true)
        },
        actions = {
          if (conversations.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              GlassCircle(
                onClick = { searchQuery = if (searchQuery.isEmpty()) " " else "" },
                label = if (searchQuery.isEmpty()) "Search" else "Clear search",
              ) {
                GlassIcon(
                  if (searchQuery.isEmpty()) Icons.Rounded.Search else Icons.Rounded.Close,
                  null,
                  Modifier.size(18.dp),
                )
              }
              GlassCircle(
                onClick = { viewModel.exportAll(context) },
                label = "Export all chats",
              ) {
                GlassIcon(Icons.Rounded.Download, null, Modifier.size(18.dp))
              }
              GlassCircle(
                onClick = { showDeleteAllDialog = true },
                label = "Delete all conversations",
              ) {
                GlassIcon(Icons.Rounded.DeleteSweep, null, Modifier.size(18.dp))
              }
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = Color.Transparent,
          scrolledContainerColor = Color.Transparent,
        ),
      )
    },
    bottomBar = {
      if (modelManagerViewModel != null) {
        Column(modifier = Modifier.fillMaxWidth().background(c.desk)) {
          HorizontalDivider(color = c.line, thickness = 1.dp)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .pressable(
                shape = Squircle(0.dp),
                feel = Feel.Tap,
                onClick = { showSettingsDialog = true },
              )
              .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Icon(Icons.Outlined.Settings, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(22.dp))
            Text("Settings", style = ClearType.BodyStrong, color = c.ink)
          }
        }
      }
    },
  ) { innerPadding ->
    if (conversations.isEmpty()) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(
            Icons.Rounded.Chat,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = c.hero.copy(alpha = 0.65f),
          )
          Spacer(modifier = Modifier.height(16.dp))
          Text(
            "No conversations yet",
            style = ClearType.Title,
            color = c.hero,
          )
          Text(
            "Start chatting with a model to see history here",
            style = ClearType.Caption,
            color = c.hero.copy(alpha = 0.78f),
          )
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
          start = 20.dp,
          end = 20.dp,
          top = innerPadding.calculateTopPadding() + 8.dp,
          bottom = innerPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (navController != null && modelManagerViewModel != null) {
          item(key = "atomic_images_shortcut") {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .pressable(
                  shape = Squircle(14.dp),
                  feel = Feel.Tap,
                  onClick = {
                    val imgTask = modelManagerViewModel.getTaskById("llm_ask_image")
                    val firstImgModel = imgTask?.models?.firstOrNull()
                    if (imgTask != null && firstImgModel != null) {
                      navController.navigate("route_model/${imgTask.id}/${firstImgModel.name}")
                    } else {
                      navController.navigate("model_manager")
                    }
                  },
                )
                .padding(horizontal = 6.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              Icon(Icons.Outlined.Image, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(22.dp))
              Text("Images", style = ClearType.BodyStrong, color = c.ink)
            }
          }
        }

        item(key = "atomic_history_label") {
          Text(
            text = "History",
            style = ClearType.Caption,
            color = c.inkSoft,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 2.dp),
          )
        }

        if (searchQuery.isNotEmpty() || conversations.size > 3) {
          item(key = "search_bar") {
            WashPanel(Modifier.fillMaxWidth(), shape = RoundedRectangle(20.dp)) {
              OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search conversations…", style = ClearType.Body) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                  if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                      Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                  }
                },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
              )
            }
          }
        }

        if (filteredConversations.isEmpty()) {
          item(key = "no_results") {
            Box(
              modifier = Modifier.fillMaxWidth().height(120.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                "No conversations match \"$searchQuery\"",
                style = ClearType.Body,
                color = c.hero,
              )
            }
          }
        }

        items(
          items = filteredConversations,
          key = { it.id },
        ) { conversation ->
          val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { dismissValue ->
              if (dismissValue == SwipeToDismissBoxValue.EndToStart) {
                viewModel.deleteConversation(conversation)
                true
              } else {
                false
              }
            },
          )

          SwipeToDismissBox(
            state = dismissState,
            modifier = Modifier.animateItem(),
            backgroundContent = {
              val color by animateColorAsState(
                targetValue = if (dismissState.targetValue == SwipeToDismissBoxValue.EndToStart) {
                  Candy.Tomato.copy(alpha = 0.85f)
                } else {
                  Color.Transparent
                },
                label = "swipe_bg",
              )
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .clip(RoundedCornerShape(24.dp))
                  .background(color)
                  .padding(end = 20.dp),
                contentAlignment = Alignment.CenterEnd,
              ) {
                Text(
                  "Delete",
                  color = Color.White,
                  style = ClearType.BodyStrong,
                )
              }
            },
            enableDismissFromStartToEnd = false,
          ) {
            ConversationCard(
              conversation = conversation,
              onClick = {
                selectedConversation = conversation
                viewModel.loadMessages(conversation.id)
              },
              onRename = { conversationToRename = it },
              onContinueChat = { conv ->
                val (model, _) = viewModel.continueChat(conv)
                model?.let { chatModel ->
                  modelManagerViewModel?.getModelByName(name = chatModel.name)?.let { foundModel ->
                    modelManagerViewModel.selectModel(foundModel)
                    val llmTask = modelManagerViewModel.getCustomTaskByTaskId("llm_chat")
                    llmTask?.let { task ->
                      navController?.navigate("route_model/${task.task.id}/${chatModel.name}?conversationId=${conv.id}")
                    }
                  }
                }
              },
            )
          }
        }
      }
    }
  }

  if (showDeleteAllDialog) {
    AlertDialog(
      onDismissRequest = { showDeleteAllDialog = false },
      title = { Text("Delete all conversations?") },
      text = {
        Text("This will permanently delete all saved chat history. This cannot be undone.")
      },
      confirmButton = {
        TextButton(onClick = {
          viewModel.deleteAll()
          showDeleteAllDialog = false
        }) {
          Text("Delete All", color = Candy.Tomato, maxLines = 1, softWrap = false)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteAllDialog = false }) {
          Text("Cancel")
        }
      },
    )
  }

  conversationToRename?.let { conv ->
    var renameText by remember(conv.id) { mutableStateOf(conv.title) }
    AlertDialog(
      onDismissRequest = { conversationToRename = null },
      title = { Text("Rename conversation") },
      text = {
        OutlinedTextField(
          value = renameText,
          onValueChange = { renameText = it },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.renameConversation(conv, renameText)
            conversationToRename = null
          },
          enabled = renameText.isNotBlank(),
        ) {
          Text("Rename")
        }
      },
      dismissButton = {
        TextButton(onClick = { conversationToRename = null }) { Text("Cancel") }
      },
    )
  }

  if (selectedConversation != null) {
    MessageViewerSheet(
      conversation = selectedConversation!!,
      messages = selectedMessages,
      onDismiss = { selectedConversation = null },
      onExport = { conv, msgs -> viewModel.exportConversation(context, conv, msgs) },
    )
  }

  if (showSettingsDialog && modelManagerViewModel != null) {
    SettingsDialog(
      curThemeOverride = modelManagerViewModel.readThemeOverride(),
      modelManagerViewModel = modelManagerViewModel,
      onDismissed = { showSettingsDialog = false },
    )
  }
}

@Composable
private fun ConversationCard(
  conversation: Conversation,
  onClick: () -> Unit,
  onRename: (Conversation) -> Unit,
  onContinueChat: (Conversation) -> Unit,
) {
  val dateFormat = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }
  val c = clear
  val rowShape = Squircle(16.dp)

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .pressable(
        onClick = {
          if (conversation.modelName.isNotEmpty()) onContinueChat(conversation) else onClick()
        },
        pressedScale = 0.98f,
        shape = rowShape,
        feel = Feel.Tap,
        lightweight = true,
      )
      .flatWash(shape = rowShape, tint = c.glass.copy(alpha = if (c.dark) 0.55f else 0.72f))
      .padding(horizontal = 14.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = conversation.title.ifBlank { "Untitled chat" },
        style = ClearType.BodyStrong,
        color = c.ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (conversation.modelName.isNotEmpty()) {
          Text(
            text = middleTruncate(conversation.modelName, 24),
            style = ClearType.Caption,
            color = c.inkSoft,
            maxLines = 1,
            softWrap = false,
          )
          Text("·", style = ClearType.Caption, color = c.inkFaint)
        }
        Text(
          text = dateFormat.format(Date(conversation.updatedAt)),
          style = ClearType.Caption,
          color = c.inkFaint,
          maxLines = 1,
        )
      }
    }

    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
      Icon(
        Icons.Rounded.Visibility,
        contentDescription = "Preview",
        modifier = Modifier.size(16.dp),
        tint = c.inkSoft,
      )
    }
    IconButton(onClick = { onRename(conversation) }, modifier = Modifier.size(32.dp)) {
      Icon(
        Icons.Rounded.DriveFileRenameOutline,
        contentDescription = "Rename",
        modifier = Modifier.size(16.dp),
        tint = c.inkSoft,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageViewerSheet(
  conversation: Conversation,
  messages: List<Message>,
  onDismiss: () -> Unit,
  onExport: (Conversation, List<Message>) -> Unit = { _, _ -> },
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
  ) {
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = conversation.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (conversation.modelName.isNotEmpty()) {
            Text(
              text = middleTruncate(conversation.modelName, 30),
              style = MaterialTheme.typography.bodySmall,
              maxLines = 1,
              softWrap = false,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        if (messages.isNotEmpty()) {
          IconButton(onClick = { onExport(conversation, messages) }) {
            Icon(Icons.Rounded.Download, contentDescription = "Export conversation")
          }
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = "Close")
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      if (messages.isEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            "Loading messages...",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .height(400.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(bottom = 32.dp),
        ) {
          items(messages) { message ->
            MessageBubble(message = message)
          }
        }
      }
    }
  }
}

@Composable
private fun MessageBubble(message: Message) {
  val isUser = message.role == "user"

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
  ) {
    Text(
      text = if (isUser) "You" else "Assistant",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
    Box(
      modifier = Modifier
        .clip(
          RoundedCornerShape(
            topStart = 16.dp,
            topEnd = 16.dp,
            bottomStart = if (isUser) 16.dp else 4.dp,
            bottomEnd = if (isUser) 4.dp else 16.dp,
          ),
        )
        .background(
          if (isUser) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        .padding(horizontal = 14.dp, vertical = 10.dp)
        .fillMaxWidth(0.85f),
    ) {
      Text(
        text = message.content,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}
