package dev.homecentre

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable internal fun Agent() {
    val h = hub
    val nav = cardActions
    val connected = remember(h.member,h.agentRevision) { h.storage.connected(h.member,Provider.AGENT) }
    val conversation = h.conversation
    val pending = h.asking
    val failed = h.chatFailed
    val scroll = rememberLazyListState()
    val messageCount = conversation.size + if (pending || failed) 1 else 0
    LaunchedEffect(conversation,pending,failed) {
        if (messageCount > 0) scroll.scrollToItem(messageCount - 1)
    }

    Column(Modifier.widthIn(max = 800.dp).fillMaxSize().padding(horizontal = 12.dp,vertical = 8.dp)
        .testTag("agent-chat")) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),verticalAlignment = Alignment.CenterVertically) {
            Text("Chat",Modifier.weight(1f),style = MaterialTheme.typography.titleLarge,
                maxLines = 1,overflow = TextOverflow.Ellipsis)
            if (connected && (conversation.isNotEmpty() || pending || failed || h.prompt.isNotBlank())) {
                IconButton(h::clearAgent) { Icon(icons.Edit,"New chat") }
            }
            IconButton({ nav.open(Sheet.FIND) }) { Icon(icons.RestaurantMenu,"Find recipes") }
            IconButton({ nav.open(Sheet.AGENT) }) { Icon(icons.Settings,"Agent settings") }
        }
        if (!connected) {
            Column(Modifier.fillMaxSize(),verticalArrangement = Arrangement.spacedBy(12.dp,Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Connect an agent to start chatting.")
                Button({ nav.open(Sheet.AGENT) }) { Text("Connect agent") }
            }
            return@Column
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("chat-transcript"),
            state = scroll,contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp,Alignment.Bottom)) {
            items(conversation) { turn ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChatMessage(turn.question,fromYou = true)
                    ChatMessage(turn.answer,fromYou = false)
                    TextButton({ nav.open(Sheet.CLIP,Clip("",turn.answer.take(16000))) }) { Text("Save as note") }
                }
            }
            if (pending) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChatMessage(h.prompt.trim(),fromYou = true)
                    LinearProgressIndicator(Modifier.width(88.dp))
                }
            }
            if (failed) item { Text(h.reply,color = colors.error,style = MaterialTheme.typography.bodyMedium) }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("chat-composer"),
            verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(if (pending) "" else h.prompt,{ h.prompt = it.take(8000) },Modifier.weight(1f),
                enabled = !pending,maxLines = 5,label = { Text("Message") },shape = RoundedCornerShape(22.dp),
                trailingIcon = {
                    VoiceInput("Ask your agent",!pending) {
                        h.prompt = (h.prompt.trimEnd() + " " + it).trim().take(8000)
                    }
                })
            if (pending) FilledTonalIconButton(h::cancelAgentReply) { Icon(icons.Stop,"Stop reply") }
            else FilledIconButton(h::ask,enabled = h.prompt.isNotBlank()) {
                Icon(Icons.AutoMirrored.Rounded.Send,"Send")
            }
        }
    }
}

@Composable private fun ChatMessage(text: String, fromYou: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment = if (fromYou) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(Modifier.widthIn(max = maxWidth * if (fromYou) .78f else .94f),shape = RoundedCornerShape(18.dp),
            color = if (fromYou) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (fromYou) colors.onPrimaryContainer else colors.onSurface) {
            SelectionContainer {
                Text(text,Modifier.padding(horizontal = 14.dp,vertical = 10.dp),style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
