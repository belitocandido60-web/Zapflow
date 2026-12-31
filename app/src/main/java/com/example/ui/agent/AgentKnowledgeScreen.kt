package com.example.ui.agent

import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.AgentSettings
import com.example.core.AppConstants
import com.example.core.KnowledgeEntry
import com.example.core.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.theme.MonoFontFamily

@Composable
fun AgentKnowledgeScreen(
    agentSettings: AgentSettings,
    knowledgeState: UiState<List<KnowledgeEntry>>,
    externalKeyPresent: Boolean,
    isSaving: Boolean,
    onToggleGlobalAutoReply: (Boolean) -> Unit,
    onSaveAgentProfile: (
        agentName: String,
        businessName: String,
        tone: String,
        systemPrompt: String,
        greetingMessage: String,
        qualificationCriteria: String,
        fallbackMessage: String
    ) -> Unit,
    onSaveAiApi: (provider: String, modelName: String, endpoint: String, rawApiKey: String) -> Unit,
    onClearExternalAiKey: () -> Unit,
    onSaveKnowledge: (entryId: String?, title: String, category: String, content: String, enabled: Boolean) -> Unit,
    onToggleKnowledge: (String, Boolean) -> Unit,
    onDeleteKnowledge: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Agente & Conhecimento",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("tab_agent_profile")
            ) {
                Text("Perfil & API")
            }
            SegmentedButton(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                icon = { Icon(Icons.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("tab_knowledge_base")
            ) {
                Text("Base de Dados")
            }
        }

        if (selectedTab == 0) {
            AgentProfileAndApiTab(
                agentSettings = agentSettings,
                externalKeyPresent = externalKeyPresent,
                isSaving = isSaving,
                onToggleGlobalAutoReply = onToggleGlobalAutoReply,
                onSaveAgentProfile = onSaveAgentProfile,
                onSaveAiApi = onSaveAiApi,
                onClearExternalAiKey = onClearExternalAiKey
            )
        } else {
            KnowledgeBaseTab(
                knowledgeState = knowledgeState,
                isSaving = isSaving,
                onSaveKnowledge = onSaveKnowledge,
                onToggleKnowledge = onToggleKnowledge,
                onDeleteKnowledge = onDeleteKnowledge
            )
        }
    }
}

@Composable
private fun AgentProfileAndApiTab(
    agentSettings: AgentSettings,
    externalKeyPresent: Boolean,
    isSaving: Boolean,
    onToggleGlobalAutoReply: (Boolean) -> Unit,
    onSaveAgentProfile: (String, String, String, String, String, String, String) -> Unit,
    onSaveAiApi: (String, String, String, String) -> Unit,
    onClearExternalAiKey: () -> Unit
) {
    var agentName by remember(agentSettings.agentName) { mutableStateOf(agentSettings.agentName) }
    var businessName by remember(agentSettings.businessName) { mutableStateOf(agentSettings.businessName) }
    var tone by remember(agentSettings.tone) { mutableStateOf(agentSettings.tone) }
    var systemPrompt by remember(agentSettings.systemPrompt) { mutableStateOf(agentSettings.systemPrompt) }
    var greeting by remember(agentSettings.greetingMessage) { mutableStateOf(agentSettings.greetingMessage) }
    var criteria by remember(agentSettings.qualificationCriteria) { mutableStateOf(agentSettings.qualificationCriteria) }
    var fallback by remember(agentSettings.fallbackMessage) { mutableStateOf(agentSettings.fallbackMessage) }

    var aiProvider by remember(agentSettings.aiProvider) { mutableStateOf(agentSettings.aiProvider) }
    var aiModelName by remember(agentSettings.aiModelName) { mutableStateOf(agentSettings.aiModelName) }
    var aiEndpoint by remember(agentSettings.aiCustomEndpoint) { mutableStateOf(agentSettings.aiCustomEndpoint) }
    var rawApiKey by remember { mutableStateOf("") }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_agent_avatar)
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Agent identity hero card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Row(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AsyncImage(
                    model = R.drawable.img_agent_avatar,
                    contentDescription = "Avatar do agente IA",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = agentSettings.agentName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Auto-resposta no WhatsApp",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = agentSettings.autoReplyActive,
                    onCheckedChange = onToggleGlobalAutoReply,
                    modifier = Modifier.testTag("global_autoreply_switch")
                )
            }
        }

        // Agent Profile Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Perfil do Agente",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = agentName,
                    onValueChange = { agentName = it.take(60) },
                    label = { Text("Nome do agente") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { businessName = it.take(80) },
                    label = { Text("Nome da empresa / marca") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Tom de comunicação",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppConstants.AGENT_TONES.forEach { option ->
                        FilterChip(
                            selected = tone == option,
                            onClick = { tone = option },
                            label = { Text(option) }
                        )
                    }
                }
                OutlinedTextField(
                    value = systemPrompt,
                    onValueChange = { systemPrompt = it.take(2000) },
                    label = { Text("Instruções / Prompt principal") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = greeting,
                    onValueChange = { greeting = it.take(500) },
                    label = { Text("Mensagem de boas-vindas") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = criteria,
                    onValueChange = { criteria = it.take(1000) },
                    label = { Text("Critérios para qualificar leads") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fallback,
                    onValueChange = { fallback = it.take(500) },
                    label = { Text("Mensagem de encaminhamento humano") },
                    maxLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onSaveAgentProfile(agentName, businessName, tone, systemPrompt, greeting, criteria, fallback)
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_agent_profile_button")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Salvar perfil do agente")
                }
            }
        }

        // AI API Configuration Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "API de IA para o WhatsApp",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = aiProvider == "firebase_gemini",
                        onClick = {
                            aiProvider = "firebase_gemini"
                            aiModelName = "gemini-4-hydrogen"
                        },
                        label = { Text("Gemini Integrado") }
                    )
                    FilterChip(
                        selected = aiProvider == "openai_compatible",
                        onClick = {
                            aiProvider = "openai_compatible"
                            if (aiEndpoint.isBlank()) aiEndpoint = "https://api.openai.com/v1/chat/completions"
                            if (aiModelName == "gemini-4-hydrogen") aiModelName = "gpt-4o-mini"
                        },
                        label = { Text("API Externa (Key)") }
                    )
                }

                if (aiProvider == "firebase_gemini") {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Ativo por padrão: Gemini via Firebase AI Logic (sem necessidade de inserir chave de API).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = aiEndpoint,
                        onValueChange = { aiEndpoint = it.take(300) },
                        label = { Text("Endpoint HTTPS da API") },
                        placeholder = { Text("https://api.openai.com/v1/chat/completions") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = aiModelName,
                        onValueChange = { aiModelName = it.take(80) },
                        label = { Text("Modelo") },
                        placeholder = { Text("gpt-4o-mini") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = rawApiKey,
                        onValueChange = { rawApiKey = it.take(240) },
                        label = { Text("Chave da API (salva apenas neste aparelho)") },
                        placeholder = {
                            Text(
                                if (externalKeyPresent && agentSettings.aiApiKeyMask.isNotBlank()) {
                                    "Atual: ${agentSettings.aiApiKeyMask}"
                                } else {
                                    "sk-..."
                                }
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("external_ai_key_input")
                    )
                    if (externalKeyPresent && agentSettings.aiApiKeyMask.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Chave salva: ${agentSettings.aiApiKeyMask}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = MonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = onClearExternalAiKey) {
                                Text("Remover")
                            }
                        }
                    }
                    Text(
                        text = "Por segurança, sua chave externa fica guardada somente no armazenamento privado deste dispositivo (nunca enviada ao banco em nuvem).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = {
                        onSaveAiApi(aiProvider, aiModelName, aiEndpoint, rawApiKey)
                        rawApiKey = ""
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_ai_api_button")
                ) {
                    Text("Salvar configuração de IA")
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun KnowledgeBaseTab(
    knowledgeState: UiState<List<KnowledgeEntry>>,
    isSaving: Boolean,
    onSaveKnowledge: (entryId: String?, title: String, category: String, content: String, enabled: Boolean) -> Unit,
    onToggleKnowledge: (String, Boolean) -> Unit,
    onDeleteKnowledge: (String) -> Unit
) {
    val entries = (knowledgeState as? UiState.Success)?.data ?: emptyList()
    var selectedCategory by remember { mutableStateOf("Todas") }
    var editingEntry by remember { mutableStateOf<KnowledgeEntry?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val filtered = remember(entries, selectedCategory) {
        if (selectedCategory == "Todas") entries
        else entries.filter { it.category == selectedCategory }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == "Todas",
                    onClick = { selectedCategory = "Todas" },
                    label = { Text("Todas (${entries.size})") }
                )
                AppConstants.KNOWLEDGE_CATEGORIES.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Filled.MenuBook,
                    title = "Base de conhecimento vazia",
                    subtitle = "Adicione preços, serviços, horários e perguntas frequentes para que a IA responda com precisão no WhatsApp.",
                    action = {
                        Button(
                            onClick = {
                                editingEntry = null
                                showEditor = true
                            },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Adicionar conteúdo")
                        }
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Column(
                                modifier = Modifier
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = entry.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(
                                            checked = entry.enabled,
                                            onCheckedChange = { onToggleKnowledge(entry.id, it) }
                                        )
                                        IconButton(onClick = {
                                            editingEntry = entry
                                            showEditor = true
                                        }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Editar", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeleteKnowledge(entry.id) }) {
                                            Icon(
                                                Icons.Filled.DeleteOutline,
                                                contentDescription = "Remover",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = entry.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingEntry = null
                showEditor = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_knowledge_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Adicionar à base")
        }
    }

    if (showEditor) {
        KnowledgeEditorDialog(
            initial = editingEntry,
            isSaving = isSaving,
            onDismiss = { showEditor = false },
            onSave = { title, cat, content ->
                onSaveKnowledge(editingEntry?.id, title, cat, content, editingEntry?.enabled ?: true)
                showEditor = false
            }
        )
    }
}

@Composable
private fun KnowledgeEditorDialog(
    initial: KnowledgeEntry?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: "Preços") }
    var content by remember { mutableStateOf(initial?.content.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Novo item da base" else "Editar item") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Título") },
                    placeholder = { Text("Ex.: Planos e valores") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppConstants.KNOWLEDGE_CATEGORIES.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it.take(4000) },
                    label = { Text("Conteúdo usado pela IA") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, category, content) },
                enabled = !isSaving && title.isNotBlank() && content.isNotBlank()
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
