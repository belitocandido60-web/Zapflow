package com.example.ui.inbox

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import com.example.core.AgentSettings
import com.example.core.AppConstants
import com.example.core.ChatMessage
import com.example.core.Conversation
import com.example.core.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.InitialsAvatar
import com.example.ui.components.LeadStatusBadge
import com.example.ui.components.StatusDot
import com.example.ui.theme.BubbleOutgoingDark
import com.example.ui.theme.BubbleOutgoingLight
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.WhatsappMint
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun InboxScreen(
    conversationsState: UiState<List<Conversation>>,
    agentSettings: AgentSettings,
    selectedConversationId: String?,
    messagesState: UiState<List<ChatMessage>>,
    aiReplyBusy: Boolean,
    isSaving: Boolean,
    onSelectConversation: (String?) -> Unit,
    onCreateConversation: (name: String, phone: String, initialMsg: String) -> Unit,
    onSendMessage: (conversation: Conversation, body: String, asContact: Boolean) -> Unit,
    onTriggerAiReply: (conversation: Conversation, messages: List<ChatMessage>) -> Unit,
    onToggleConversationAi: (String, Boolean) -> Unit,
    onUpdateLeadStatus: (String, String) -> Unit,
    onDeleteConversation: (String) -> Unit
) {
    val conversations = (conversationsState as? UiState.Success)?.data ?: emptyList()
    val activeConversation = remember(conversations, selectedConversationId) {
        conversations.firstOrNull { it.id == selectedConversationId }
    }

    if (activeConversation != null) {
        BackHandler { onSelectConversation(null) }
        ConversationDetailView(
            conversation = activeConversation,
            agentSettings = agentSettings,
            messagesState = messagesState,
            aiReplyBusy = aiReplyBusy,
            onBack = { onSelectConversation(null) },
            onSendMessage = { text, asContact -> onSendMessage(activeConversation, text, asContact) },
            onTriggerAiReply = { msgs -> onTriggerAiReply(activeConversation, msgs) },
            onToggleAi = { enabled -> onToggleConversationAi(activeConversation.id, enabled) },
            onUpdateLeadStatus = { status -> onUpdateLeadStatus(activeConversation.id, status) },
            onDelete = { onDeleteConversation(activeConversation.id) }
        )
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("all") }
    var showNewDialog by remember { mutableStateOf(false) }

    val filteredConversations by remember(conversations, searchQuery, statusFilter) {
        derivedStateOf {
            conversations.filter { conv ->
                val matchesStatus = statusFilter == "all" || conv.leadStatus == statusFilter
                val q = searchQuery.trim().lowercase()
                val matchesQuery = q.isEmpty() ||
                    conv.contactName.lowercase().contains(q) ||
                    conv.contactPhone.lowercase().contains(q) ||
                    conv.lastMessage.lowercase().contains(q)
                matchesStatus && matchesQuery
            }
        }
    }

    val connected = agentSettings.whatsappStatus == "connected"
    val bridgeConfigured = agentSettings.whatsappBridgeUrl.isNotBlank()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            // Top status pill bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mensagens",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusDot(color = if (connected) WhatsappMint else MaterialTheme.colorScheme.outline)
                        Text(
                            text = when {
                                connected && bridgeConfigured -> "WhatsApp conectado via gateway"
                                connected -> "Sessão ativa (painel em tempo real)"
                                else -> "Pareie em Conexões para sincronizar"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (agentSettings.autoReplyActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SmartToy,
                            contentDescription = null,
                            tint = if (agentSettings.autoReplyActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (agentSettings.autoReplyActive) "IA ON" else "IA PAUSADA",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (agentSettings.autoReplyActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar contato ou mensagem...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inbox_search_input")
            )

            // Status filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = statusFilter == "all",
                    onClick = { statusFilter = "all" },
                    label = { Text("Todos (${conversations.size})") }
                )
                AppConstants.LEAD_STATUS_OPTIONS.forEach { (key, label) ->
                    val count = conversations.count { it.leadStatus == key }
                    FilterChip(
                        selected = statusFilter == key,
                        onClick = { statusFilter = key },
                        label = { Text("$label ($count)") }
                    )
                }
            }

            when (conversationsState) {
                is UiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    EmptyStatePanel(
                        icon = Icons.Filled.ChatBubbleOutline,
                        title = "Erro ao carregar conversas",
                        subtitle = conversationsState.message
                    )
                }
                is UiState.Success -> {
                    if (filteredConversations.isEmpty()) {
                        EmptyStatePanel(
                            icon = Icons.Filled.ChatBubbleOutline,
                            title = if (conversations.isEmpty()) "Nenhuma conversa ainda" else "Nenhum resultado encontrado",
                            subtitle = if (conversations.isEmpty()) {
                                "Adicione um contato do WhatsApp para responder em tempo real e testar seu agente de IA."
                            } else {
                                "Tente mudar o filtro ou o termo de busca."
                            },
                            action = if (conversations.isEmpty()) {
                                {
                                    Button(
                                        onClick = { showNewDialog = true },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("empty_new_conversation_button")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Iniciar conversa")
                                    }
                                }
                            } else null
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(filteredConversations, key = { it.id }) { conv ->
                                ConversationCard(
                                    conversation = conv,
                                    onClick = { onSelectConversation(conv.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showNewDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("new_conversation_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Nova conversa")
        }
    }

    if (showNewDialog) {
        NewConversationDialog(
            isSaving = isSaving,
            onDismiss = { showNewDialog = false },
            onCreate = { name, phone, msg ->
                onCreateConversation(name, phone, msg)
                showNewDialog = false
            }
        )
    }
}

@Composable
private fun ConversationCard(
    conversation: Conversation,
    onClick: () -> Unit
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeStr = conversation.updatedAt?.toDate()?.let { timeFormatter.format(it) }.orEmpty()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("conversation_card_${conversation.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Row(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InitialsAvatar(name = conversation.contactName)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = conversation.contactName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (timeStr.isNotEmpty()) {
                        Text(
                            text = timeStr,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = conversation.lastMessage.ifBlank { conversation.contactPhone },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LeadStatusBadge(
                        status = conversation.leadStatus,
                        score = conversation.leadScore
                    )
                    if (conversation.aiAutoReply) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = "IA ativa",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (conversation.unreadCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(WhatsappMint),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = conversation.unreadCount.coerceAtMost(99).toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF062516)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationDetailView(
    conversation: Conversation,
    agentSettings: AgentSettings,
    messagesState: UiState<List<ChatMessage>>,
    aiReplyBusy: Boolean,
    onBack: () -> Unit,
    onSendMessage: (String, Boolean) -> Unit,
    onTriggerAiReply: (List<ChatMessage>) -> Unit,
    onToggleAi: (Boolean) -> Unit,
    onUpdateLeadStatus: (String) -> Unit,
    onDelete: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var simulateIncoming by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val messages = (messagesState as? UiState.Success)?.data ?: emptyList()
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Header bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                    InitialsAvatar(name = conversation.contactName, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = conversation.contactName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = conversation.contactPhone,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Excluir conversa",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Lead summary & AI controls strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LeadStatusBadge(status = conversation.leadStatus, score = conversation.leadScore)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "IA",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                        Switch(
                            checked = conversation.aiAutoReply,
                            onCheckedChange = onToggleAi
                        )
                    }
                    AppConstants.LEAD_STATUS_OPTIONS.forEach { (key, label) ->
                        if (key != conversation.leadStatus && key in listOf("qualified", "human_handoff", "disqualified")) {
                            AssistChip(
                                onClick = { onUpdateLeadStatus(key) },
                                label = { Text("Marcar: $label", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = conversation.leadSummary.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Resumo IA: ${conversation.leadSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Filled.ChatBubbleOutline,
                        title = "Sem mensagens ainda",
                        subtitle = "Envie uma mensagem ou simule a chegada de uma mensagem do cliente para testar ${agentSettings.agentName}."
                    )
                }
            }
            items(messages, key = { it.id }) { msg ->
                MessageBubble(message = msg, agentName = agentSettings.agentName)
            }
        }

        // Composer bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = simulateIncoming,
                        onClick = { simulateIncoming = !simulateIncoming },
                        leadingIcon = {
                            Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(
                                text = if (simulateIncoming) "Como cliente" else "Enviar como agente",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { onTriggerAiReply(messages) },
                        enabled = !aiReplyBusy && messages.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("ai_reply_now_button")
                    ) {
                        if (aiReplyBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Responder IA", style = MaterialTheme.typography.labelSmall)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(4000) },
                        placeholder = {
                            Text(
                                if (simulateIncoming) "Simular msg do cliente..."
                                else "Escrever mensagem para WhatsApp..."
                            )
                        },
                        maxLines = 4,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_composer_input")
                    )
                    IconButton(
                        onClick = {
                            if (draft.isNotBlank()) {
                                onSendMessage(draft, simulateIncoming)
                                draft = ""
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Enviar",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Excluir conversa?") },
            text = { Text("A conversa com ${conversation.contactName} será removida do painel.") },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text("Excluir")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, agentName: String) {
    val outgoing = message.sender != "contact"
    val dark = isSystemInDarkTheme()
    val bubbleColor = when {
        outgoing && dark -> BubbleOutgoingDark
        outgoing -> BubbleOutgoingLight
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val timeText = message.createdAt?.toDate()?.let { timeFormatter.format(it) }.orEmpty()

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (outgoing) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 310.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (outgoing) 18.dp else 4.dp,
                bottomEnd = if (outgoing) 4.dp else 18.dp
            ),
            color = bubbleColor,
            shadowElevation = 0.5.dp
        ) {
            Column(
                modifier = Modifier
                    .border(
                        width = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (outgoing) 18.dp else 4.dp,
                            bottomEnd = if (outgoing) 4.dp else 18.dp
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (message.sender == "ai") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = agentName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (timeText.isNotEmpty()) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (outgoing) {
                        Icon(
                            imageVector = Icons.Filled.DoneAll,
                            contentDescription = null,
                            tint = if (message.deliveryStatus == "delivered" || message.deliveryStatus == "read") {
                                WhatsappMint
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewConversationDialog(
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var initialMsg by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova conversa WhatsApp") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Nome do contato") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.take(32) },
                    label = { Text("Telefone (DDI + DDD)") },
                    placeholder = { Text("+5511999998888") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = initialMsg,
                    onValueChange = { initialMsg = it.take(1000) },
                    label = { Text("Mensagem inicial do contato (opcional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, phone, initialMsg) },
                enabled = !isSaving && name.isNotBlank() && phone.trim().length >= 3
            ) {
                Text("Criar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
