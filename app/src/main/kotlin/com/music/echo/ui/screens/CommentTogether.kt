package echo.music.iad1tya.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalListenTogetherManager
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AutoTranslateChatKey
import echo.music.iad1tya.listentogether.ChatMessagePayload
import echo.music.iad1tya.listentogether.ChatTranslator
import echo.music.iad1tya.listentogether.RepliedMessage
import echo.music.iad1tya.ui.utils.safeOpenUri
import echo.music.iad1tya.utils.rememberPreference
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentTogetherScreen(navController: NavController) {
  val manager = LocalListenTogetherManager.current ?: return
  val messages by manager.chatMessages.collectAsState()
  val userId by manager.userId.collectAsState()
  val roomState by manager.roomState.collectAsState()
  val windowInsets = LocalPlayerAwareWindowInsets.current

  var textInput by remember { mutableStateOf("") }
  var replyingTo by remember { mutableStateOf<ChatMessagePayload?>(null) }
  val lazyListState = rememberLazyListState()
  val focusManager = LocalFocusManager.current
  val coroutineScope = rememberCoroutineScope()
  val darkTheme = isSystemInDarkTheme()

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      lazyListState.animateScrollToItem(messages.size - 1)
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.room_chat),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            roomState?.let { room ->
              val memberNames = room.users.filter { it.isConnected }.map { it.username }
              val subtitle =
                stringResource(R.string.room, room.roomCode) +
                  if (memberNames.isNotEmpty()) " · " + memberNames.joinToString(", ") else ""
              Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = { navController.navigateUp() }) {
            Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
    bottomBar = {
      Column(modifier = Modifier.fillMaxWidth().imePadding().padding(16.dp)) {
        AnimatedVisibility(
          visible = replyingTo != null,
          enter = expandVertically() + fadeIn(),
          exit = shrinkVertically() + fadeOut(),
        ) {
          replyingTo?.let { replyMsg ->
            Surface(
              modifier = Modifier.padding(bottom = 8.dp).fillMaxWidth(),
              color = MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(12.dp),
            ) {
              Row(
                modifier = Modifier.padding(8.dp).height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier =
                    Modifier.fillMaxHeight()
                      .width(4.dp)
                      .clip(RoundedCornerShape(2.dp))
                      .background(MaterialTheme.colorScheme.primary),
                )
                Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                  Text(
                    text = replyMsg.username,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = replyMsg.message,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(onClick = { replyingTo = null }) {
                  Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
          }
        }

        ChatInputArea(
          text = textInput,
          onTextChange = { textInput = it },
          onSend = {
            if (textInput.isNotBlank()) {
              val replyData = replyingTo?.let { RepliedMessage(it.username, it.message) }
              manager.sendChatMessage(textInput, replyData)
              textInput = ""
              replyingTo = null
              focusManager.clearFocus()
            }
          },
        )
      }
    },
    contentWindowInsets = windowInsets,
  ) { padding ->
    Box(
      modifier =
        Modifier.fillMaxSize().padding(padding).background(
          if (darkTheme) Color(0xFF0B141A) else Color(0xFFECE5DD),
        ),
    ) {
      if (messages.isEmpty()) {
        EmptyChatPlaceholder()
      } else {
        LazyColumn(
          state = lazyListState,
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(items = messages, key = { it.timestamp.toString() + it.userId }) { message ->
            MessageItem(
              message = message,
              isMe = message.userId == userId,
              onReply = { replyingTo = it },
            )
          }
        }
      }
    }
  }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
  message: ChatMessagePayload,
  isMe: Boolean,
  onReply: (ChatMessagePayload) -> Unit,
) {
  val alignment = if (isMe) Alignment.End else Alignment.Start
  // WhatsApp-style bubbles: green for own messages, white/dark for others.
  val darkTheme = isSystemInDarkTheme()
  val bubbleColor =
    when {
      isMe && darkTheme -> Color(0xFF005C4B)
      isMe -> Color(0xFFDCF8C6)
      darkTheme -> Color(0xFF202C33)
      else -> Color.White
    }
  val textColor = if (darkTheme) Color.White else Color(0xFF111B21)
  val replyBgColor =
    if (isMe) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)

  // Auto-translate incoming messages into this phone's system language.
  // Own messages are never translated. Any failure just shows the original.
  val autoTranslate by rememberPreference(AutoTranslateChatKey, true)
  var translatedText by remember { mutableStateOf<String?>(null) }
  var showOriginal by remember { mutableStateOf(false) }
  LaunchedEffect(message.message, autoTranslate) {
    if (!isMe && autoTranslate && message.message.isNotBlank()) {
      translatedText = ChatTranslator.translate(message.message, Locale.getDefault().language)
      showOriginal = false
    } else {
      translatedText = null
      showOriginal = false
    }
  }
  val showingTranslation = translatedText != null && !showOriginal

  Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
    if (!isMe) {
      Text(
        text = message.username,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
      )
    }

    Surface(
      color = bubbleColor,
      shape =
        RoundedCornerShape(
          topStart = 16.dp,
          topEnd = 16.dp,
          bottomStart = if (isMe) 16.dp else 4.dp,
          bottomEnd = if (isMe) 4.dp else 16.dp,
        ),
      tonalElevation = 2.dp,
      modifier =
        Modifier.widthIn(max = 280.dp)
          .combinedClickable(
            onClick = { if (translatedText != null) showOriginal = !showOriginal },
            onLongClick = { onReply(message) },
          ),
    ) {
      Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        message.replyTo?.let { reply ->
          Surface(
            color = replyBgColor,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.padding(bottom = 6.dp).fillMaxWidth(),
          ) {
            Row(modifier = Modifier.padding(8.dp).height(IntrinsicSize.Min)) {
              Box(
                modifier =
                  Modifier.fillMaxHeight()
                    .width(3.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(MaterialTheme.colorScheme.primary),
              )
              Column(modifier = Modifier.padding(start = 10.dp)) {
                Text(
                  text = reply.username,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                )
                Text(
                  text = formatMessageWithLinks(reply.message),
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 2,
                  color = textColor.copy(alpha = 0.8f),
                  fontSize = 12.sp,
                )
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(2.dp))

        Text(
          text =
            formatMessageWithLinks(
              if (showingTranslation) translatedText!! else message.message,
            ),
          style = MaterialTheme.typography.bodyMedium,
          color = textColor,
        )

        if (showingTranslation) {
          Text(
            text =
              stringResource(R.string.chat_translated) +
                " · " +
                stringResource(R.string.chat_show_original),
            style = MaterialTheme.typography.labelSmall,
            color = textColor.copy(alpha = 0.6f),
            modifier = Modifier.padding(top = 2.dp),
          )
        }

        Text(
          text = formatTime(message.timestamp),
          style = MaterialTheme.typography.labelSmall,
          color = textColor.copy(alpha = 0.6f),
          textAlign = TextAlign.End,
          modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
        )
      }
    }
  }
}

@Composable
private fun ChatInputArea(
  text: String,
  onTextChange: (String) -> Unit,
  onSend: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    shape = RoundedCornerShape(28.dp),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
      OutlinedTextField(
        value = text,
        onValueChange = onTextChange,
        placeholder = { Text(stringResource(R.string.type_message)) },
        modifier = Modifier.weight(1f).padding(end = 8.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
          ),
        maxLines = 4,
        keyboardOptions =
          KeyboardOptions(imeAction = ImeAction.Send, keyboardType = KeyboardType.Text),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
      )

      FloatingActionButton(
        onClick = onSend,
        shape = CircleShape,
        containerColor = Color(0xFF25D366),
        contentColor = Color.White,
        modifier = Modifier.size(48.dp),
        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp),
      ) {
        Icon(
          painter = painterResource(R.drawable.send_chat),
          contentDescription = stringResource(R.string.send),
          modifier = Modifier.size(24.dp),
        )
      }
    }
  }
}

@Composable
private fun EmptyChatPlaceholder() {
  Column(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier =
        Modifier.size(120.dp)
          .clip(CircleShape)
          .background(
            Brush.verticalGradient(
              listOf(
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.secondaryContainer,
              ),
            ),
          ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painter = painterResource(R.drawable.chat_msg),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(56.dp),
      )
    }
    Spacer(modifier = Modifier.height(24.dp))
    Text(
      text = stringResource(R.string.no_messages_yet),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = stringResource(R.string.start_the_conversation),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun formatMessageWithLinks(text: String): AnnotatedString {
  val context = LocalContext.current
  val ytMusicRegex = Regex("(https?://music\\.youtube\\.com/[\\w\\-\\.\\?&=\\%/]*)")
  val matches = ytMusicRegex.findAll(text)

  if (matches.none()) return AnnotatedString(text)

  return buildAnnotatedString {
    var lastIdx = 0
    for (match in matches) {

      append(text.substring(lastIdx, match.range.first))

      val url = match.value
      val linkAnnotation =
        LinkAnnotation.Url(
          url = url,
          styles =
            TextLinkStyles(
              style =
                SpanStyle(
                  color = MaterialTheme.colorScheme.primary,
                  textDecoration = TextDecoration.Underline,
                  fontWeight = FontWeight.Bold,
                ),
            ),
          linkInteractionListener = {
            try {
              val intent =
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { `package` = context.packageName }
              context.startActivity(intent)
              Toast.makeText(context, R.string.playing_now, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
              context.safeOpenUri(url)
            }
          },
        )

      withLink(linkAnnotation) { append(url) }

      lastIdx = match.range.last + 1
    }
    if (lastIdx < text.length) {
      append(text.substring(lastIdx))
    }
  }
}

private fun formatTime(timestamp: Long): String {
  val locale = Locale.getDefault()
  val messageDate = Date(timestamp)
  if (android.text.format.DateUtils.isToday(timestamp)) {
    return SimpleDateFormat("HH:mm", locale).format(messageDate)
  }
  val messageCalendar =
    java.util.Calendar.getInstance(locale).apply { time = messageDate }
  val nowCalendar = java.util.Calendar.getInstance(locale)
  return if (messageCalendar.get(java.util.Calendar.YEAR) ==
      nowCalendar.get(java.util.Calendar.YEAR)
  ) {
    SimpleDateFormat("d MMM, HH:mm", locale).format(messageDate)
  } else {
    SimpleDateFormat("d MMM yyyy, HH:mm", locale).format(messageDate)
  }
}
