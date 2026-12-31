package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AgentSettings
import com.example.core.AiTaskState
import com.example.core.AnalystChatMessage
import com.example.core.AppConstants
import com.example.core.ChatMessage
import com.example.core.Conversation
import com.example.core.KnowledgeEntry
import com.example.core.LocalSecretsStore
import com.example.core.UiState
import com.example.core.UserAccount
import com.example.core.WhatsAppGatewayType
import com.example.core.unwrapFirestoreException
import com.example.data.WhatsAppBridgeClient
import com.example.data.ZapFlowAiService
import com.example.data.ZapFlowRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

private const val TAG = "MainViewModel"

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val currentUserId: String,
    private val pendingPhoneNumber: String,
    private val repository: ZapFlowRepository,
    private val aiService: ZapFlowAiService,
    private val bridgeClient: WhatsAppBridgeClient,
    private val secretsStore: LocalSecretsStore
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _isAdmin = MutableStateFlow(repository.isOwnerAdmin())
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _selectedConversationId = MutableStateFlow<String?>(null)
    val selectedConversationId: StateFlow<String?> = _selectedConversationId.asStateFlow()

    private val _aiReplyBusy = MutableStateFlow(false)
    val aiReplyBusy: StateFlow<Boolean> = _aiReplyBusy.asStateFlow()

    private val _analystState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val analystState: StateFlow<AiTaskState> = _analystState.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _externalKeyPresent = MutableStateFlow(secretsStore.getExternalAiKey(currentUserId).isNotBlank())
    val externalKeyPresent: StateFlow<Boolean> = _externalKeyPresent.asStateFlow()

    private val _bridgeTokenPresent = MutableStateFlow(secretsStore.getBridgeToken(currentUserId).isNotBlank())
    val bridgeTokenPresent: StateFlow<Boolean> = _bridgeTokenPresent.asStateFlow()

    private val _gatewayType = MutableStateFlow(secretsStore.getGatewayType(currentUserId))
    val gatewayType: StateFlow<WhatsAppGatewayType> = _gatewayType.asStateFlow()

    private val _instanceName = MutableStateFlow(secretsStore.getInstanceName(currentUserId))
    val instanceName: StateFlow<String> = _instanceName.asStateFlow()

    private val _liveQrBase64 = MutableStateFlow("")
    val liveQrBase64: StateFlow<String> = _liveQrBase64.asStateFlow()

    private val _connectionBusy = MutableStateFlow(false)
    val connectionBusy: StateFlow<Boolean> = _connectionBusy.asStateFlow()

    private val _connectionFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val connectionFeedback: StateFlow<Pair<Boolean, String>?> = _connectionFeedback.asStateFlow()

    val accountState: StateFlow<UiState<UserAccount?>> =
        repository.observeCurrentUserAccount(currentUserId)
            .map<UserAccount?, UiState<UserAccount?>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = error.unwrapFirestoreException()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).localizedMessage ?: "Erro ao carregar conta."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val agentSettingsState: StateFlow<UiState<AgentSettings>> =
        repository.observeAgentSettings(currentUserId)
            .map<AgentSettings, UiState<AgentSettings>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = error.unwrapFirestoreException()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).localizedMessage ?: "Erro ao carregar agente."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val knowledgeState: StateFlow<UiState<List<KnowledgeEntry>>> =
        repository.observeKnowledge(currentUserId)
            .map<List<KnowledgeEntry>, UiState<List<KnowledgeEntry>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = error.unwrapFirestoreException()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).localizedMessage ?: "Erro ao carregar base de conhecimento."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val conversationsState: StateFlow<UiState<List<Conversation>>> =
        repository.observeConversations(currentUserId)
            .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = error.unwrapFirestoreException()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).localizedMessage ?: "Erro ao carregar conversas."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val selectedMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        _selectedConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf<UiState<List<ChatMessage>>>(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(currentUserId, convId)
                    .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = error.unwrapFirestoreException()
                        if (fsErr == null && error is CancellationException) throw error
                        emit(UiState.Error((fsErr ?: error).localizedMessage ?: "Erro ao carregar mensagens."))
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Success(emptyList()))

    val analystChatState: StateFlow<UiState<List<AnalystChatMessage>>> =
        repository.observeAnalystChat(currentUserId)
            .map<List<AnalystChatMessage>, UiState<List<AnalystChatMessage>>> { UiState.Success(it) }
            .catch { error ->
                val fsErr = error.unwrapFirestoreException()
                if (fsErr == null && error is CancellationException) throw error
                emit(UiState.Error((fsErr ?: error).localizedMessage ?: "Erro ao carregar chat de análise."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val adminUsersState: StateFlow<UiState<List<UserAccount>>> =
        _isAdmin.flatMapLatest { admin ->
            if (!admin) {
                flowOf<UiState<List<UserAccount>>>(UiState.Success(emptyList()))
            } else {
                repository.observeAllUsersForAdmin()
                    .map<List<UserAccount>, UiState<List<UserAccount>>> { UiState.Success(it) }
                    .catch { error ->
                        val fsErr = error.unwrapFirestoreException()
                        if (fsErr == null && error is CancellationException) throw error
                        emit(UiState.Error((fsErr ?: error).localizedMessage ?: "Erro ao listar usuários."))
                    }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    init {
        viewModelScope.launch {
            repository.ensureUserAccount(pendingPhoneNumber)
                .onFailure { emitEvent("Não foi possível inicializar seu perfil: ${it.localizedMessage}") }
            repository.ensureDefaultAgentSettings()
                .onFailure { emitEvent("Não foi possível carregar configurações do agente.") }
            _isAdmin.value = repository.checkAdminAccess(currentUserId)
        }
    }

    private fun emitEvent(message: String) {
        _events.tryEmit(message)
    }

    fun selectConversation(conversationId: String?) {
        _selectedConversationId.value = conversationId
        if (!conversationId.isNullOrBlank()) {
            viewModelScope.launch {
                repository.updateConversationLead(conversationId, unreadCount = 0L)
            }
        }
    }

    // --- PROFILE & EMAIL VERIFICATION ---

    fun updateUserProfile(displayName: String, phoneNumber: String) {
        viewModelScope.launch {
            _isSaving.value = true
            repository.updateProfile(displayName, phoneNumber)
                .onSuccess { emitEvent("Cadastro atualizado com sucesso.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao atualizar cadastro.") }
            _isSaving.value = false
        }
    }

    fun sendEmailVerification() {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser ?: return@launch
            if (user.isEmailVerified) {
                emitEvent("Seu e-mail já está verificado.")
                return@launch
            }
            try {
                user.sendEmailVerification().await()
                val currentAccount = (accountState.value as? UiState.Success)?.data
                repository.updateProfile(
                    displayName = currentAccount?.displayName ?: user.displayName ?: "Usuário",
                    phoneNumber = currentAccount?.phoneNumber.orEmpty(),
                    verificationNotified = true
                )
                emitEvent("E-mail de verificação enviado para ${user.email}.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitEvent(e.localizedMessage ?: "Não foi possível enviar o e-mail de verificação.")
            }
        }
    }

    fun refreshEmailVerificationStatus() {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser ?: return@launch
            try {
                user.reload().await()
                val currentAccount = (accountState.value as? UiState.Success)?.data
                repository.updateProfile(
                    displayName = currentAccount?.displayName ?: user.displayName ?: "Usuário",
                    phoneNumber = currentAccount?.phoneNumber.orEmpty()
                )
                _isAdmin.value = repository.checkAdminAccess(currentUserId)
                emitEvent(
                    if (user.isEmailVerified) "E-mail confirmado!"
                    else "E-mail ainda pendente de verificação."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitEvent(e.localizedMessage ?: "Erro ao atualizar status de verificação.")
            }
        }
    }

    // --- WHATSAPP CONNECTION (REAL GATEWAY INTEGRATION) ---

    private fun persistGatewayInputs(
        type: WhatsAppGatewayType,
        instanceName: String,
        bridgeToken: String
    ): String {
        secretsStore.saveGatewayType(currentUserId, type)
        _gatewayType.value = type
        secretsStore.saveInstanceName(currentUserId, instanceName)
        _instanceName.value = instanceName.trim()
        val trimmedToken = bridgeToken.trim()
        if (trimmedToken.isNotEmpty()) {
            secretsStore.saveBridgeToken(currentUserId, trimmedToken)
            _bridgeTokenPresent.value = true
        }
        return secretsStore.getBridgeToken(currentUserId)
    }

    fun requestLiveQrOrPairingCode(
        type: WhatsAppGatewayType,
        bridgeUrl: String,
        instanceName: String,
        bridgeToken: String,
        phoneForPairingCode: String,
        mode: String
    ) {
        if (_connectionBusy.value) return
        viewModelScope.launch {
            _connectionBusy.value = true
            _connectionFeedback.value = null
            val token = persistGatewayInputs(type, instanceName, bridgeToken)
            val cleanUrl = bridgeUrl.trim().trimEnd('/').take(300)

            if (type != WhatsAppGatewayType.EVOLUTION && type != WhatsAppGatewayType.TERMUX_LOCAL) {
                val msg = "QR Code e código por número exigem Termux Local ou Evolution API. Para ${type.label}, clique em \"Verificar conexão\"."
                _connectionFeedback.value = false to msg
                emitEvent(msg)
                _connectionBusy.value = false
                return@launch
            }

            if (cleanUrl.isEmpty()) {
                val msg = if (type == WhatsAppGatewayType.TERMUX_LOCAL) {
                    "Informe http://127.0.0.1:3000 (endereço do seu servidor local no Termux)."
                } else {
                    "Informe a URL HTTPS da sua Evolution API antes de gerar o QR Code ou código."
                }
                _connectionFeedback.value = false to msg
                emitEvent(msg)
                _connectionBusy.value = false
                return@launch
            }

            repository.updateAgentSettings(
                mapOf(
                    "whatsappBridgeUrl" to cleanUrl,
                    "whatsappNumber" to phoneForPairingCode.trim().take(32),
                    "whatsappConnectionMode" to mode
                )
            )

            val connectResult = if (type == WhatsAppGatewayType.TERMUX_LOCAL) {
                bridgeClient.requestTermuxConnect(
                    baseUrl = cleanUrl,
                    apiKey = token,
                    phoneForPairingCode = if (mode == "phone_code") phoneForPairingCode else ""
                )
            } else {
                bridgeClient.requestEvolutionConnect(
                    baseUrl = cleanUrl,
                    instanceName = instanceName,
                    apiKey = token,
                    phoneForPairingCode = if (mode == "phone_code") phoneForPairingCode else ""
                )
            }

            connectResult.onSuccess { result ->
                _liveQrBase64.value = result.qrBase64
                val connected = result.state.equals("open", ignoreCase = true)
                val updates = mutableMapOf<String, Any>(
                    "whatsappStatus" to if (connected) "connected" else "pairing",
                    "whatsappConnectionMode" to mode
                )
                if (result.pairingCode.isNotBlank()) {
                    updates["whatsappPairingCode"] = result.pairingCode.take(32)
                }
                repository.updateAgentSettings(updates)
                _connectionFeedback.value = true to result.detail
                emitEvent(result.detail)
            }.onFailure { err ->
                _liveQrBase64.value = ""
                val msg = err.localizedMessage ?: "Falha ao conectar ao servidor WhatsApp."
                _connectionFeedback.value = false to msg
                emitEvent(msg)
            }
            _connectionBusy.value = false
        }
    }

    fun verifyAndSaveGatewayConnection(
        type: WhatsAppGatewayType,
        bridgeUrl: String,
        instanceName: String,
        bridgeToken: String,
        whatsappNumber: String,
        mode: String
    ) {
        if (_connectionBusy.value) return
        viewModelScope.launch {
            _connectionBusy.value = true
            _connectionFeedback.value = null
            val token = persistGatewayInputs(type, instanceName, bridgeToken)
            val cleanUrl = bridgeUrl.trim().trimEnd('/').take(300)

            if (cleanUrl.isEmpty()) {
                val msg = "Preencha a URL HTTPS do seu servidor WhatsApp para conectar de verdade."
                _connectionFeedback.value = false to msg
                emitEvent(msg)
                _connectionBusy.value = false
                return@launch
            }

            repository.updateAgentSettings(
                mapOf(
                    "whatsappBridgeUrl" to cleanUrl,
                    "whatsappNumber" to whatsappNumber.trim().take(32),
                    "whatsappConnectionMode" to mode
                )
            )

            bridgeClient.checkConnectionState(
                gatewayType = type,
                bridgeUrl = cleanUrl,
                instanceName = instanceName,
                token = token
            ).onSuccess { status ->
                if (status.connected) {
                    _liveQrBase64.value = ""
                }
                repository.updateAgentSettings(
                    mapOf("whatsappStatus" to if (status.connected) "connected" else "pairing")
                )
                _connectionFeedback.value = status.connected to status.detail
                emitEvent(status.detail)
            }.onFailure { err ->
                repository.updateAgentSettings(mapOf("whatsappStatus" to "disconnected"))
                val msg = err.localizedMessage ?: "Não foi possível validar a conexão."
                _connectionFeedback.value = false to msg
                emitEvent(msg)
            }
            _connectionBusy.value = false
        }
    }

    fun disconnectWhatsApp() {
        viewModelScope.launch {
            _liveQrBase64.value = ""
            _connectionFeedback.value = null
            repository.updateAgentSettings(
                mapOf(
                    "whatsappStatus" to "disconnected",
                    "whatsappPairingCode" to ""
                )
            ).onSuccess {
                emitEvent("Sessão WhatsApp desconectada do painel.")
            }.onFailure {
                emitEvent(it.localizedMessage ?: "Erro ao desconectar.")
            }
        }
    }

    fun toggleGlobalAutoReply(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAgentSettings(mapOf("autoReplyActive" to enabled))
                .onSuccess {
                    emitEvent(if (enabled) "Auto-resposta com IA ativada." else "Auto-resposta pausada.")
                }
                .onFailure {
                    emitEvent(it.localizedMessage ?: "Erro ao alterar auto-resposta.")
                }
        }
    }

    // --- AGENT PROFILE & AI API CONFIG ---

    fun saveAgentProfile(
        agentName: String,
        businessName: String,
        tone: String,
        systemPrompt: String,
        greetingMessage: String,
        qualificationCriteria: String,
        fallbackMessage: String
    ) {
        if (agentName.isBlank() || systemPrompt.isBlank()) {
            emitEvent("Informe o nome do agente e as instruções principais.")
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            repository.updateAgentSettings(
                mapOf(
                    "agentName" to agentName.trim().take(60),
                    "businessName" to businessName.trim().take(80),
                    "tone" to tone,
                    "systemPrompt" to systemPrompt.trim().take(2000),
                    "greetingMessage" to greetingMessage.trim().take(500),
                    "qualificationCriteria" to qualificationCriteria.trim().take(1000),
                    "fallbackMessage" to fallbackMessage.trim().take(500)
                )
            ).onSuccess {
                emitEvent("Perfil do agente salvo!")
            }.onFailure {
                emitEvent(it.localizedMessage ?: "Erro ao salvar perfil do agente.")
            }
            _isSaving.value = false
        }
    }

    fun saveAiApiSettings(
        provider: String,
        modelName: String,
        customEndpoint: String,
        newRawApiKey: String
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val endpoint = customEndpoint.trim().take(300)
            if (provider == "openai_compatible" && endpoint.isNotEmpty() && !endpoint.startsWith("https://", ignoreCase = true)) {
                emitEvent("O endpoint da API deve começar com https://")
                _isSaving.value = false
                return@launch
            }

            val updates = mutableMapOf<String, Any>(
                "aiProvider" to provider,
                "aiModelName" to modelName.trim().ifBlank { "gemini-4-hydrogen" }.take(80),
                "aiCustomEndpoint" to endpoint
            )

            val rawKey = newRawApiKey.trim()
            if (rawKey.isNotEmpty()) {
                secretsStore.saveExternalAiKey(currentUserId, rawKey)
                _externalKeyPresent.value = true
                updates["aiApiKeyMask"] = AppConstants.maskApiKey(rawKey)
            } else if (provider == "firebase_gemini") {
                updates["aiApiKeyMask"] = ""
            }

            repository.updateAgentSettings(updates)
                .onSuccess { emitEvent("Configuração da API de IA atualizada.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao salvar API de IA.") }
            _isSaving.value = false
        }
    }

    fun clearExternalAiKey() {
        secretsStore.saveExternalAiKey(currentUserId, "")
        _externalKeyPresent.value = false
        viewModelScope.launch {
            repository.updateAgentSettings(
                mapOf(
                    "aiApiKeyMask" to "",
                    "aiProvider" to "firebase_gemini",
                    "aiModelName" to "gemini-4-hydrogen"
                )
            ).onSuccess {
                emitEvent("Chave externa removida. Usando Gemini integrado.")
            }
        }
    }

    // --- KNOWLEDGE BASE ---

    fun saveKnowledge(entryId: String?, title: String, category: String, content: String, enabled: Boolean) {
        viewModelScope.launch {
            _isSaving.value = true
            repository.saveKnowledgeEntry(entryId, title, category, content, enabled)
                .onSuccess { emitEvent("Base de conhecimento salva.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao salvar documento.") }
            _isSaving.value = false
        }
    }

    fun toggleKnowledge(entryId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleKnowledgeEntry(entryId, enabled)
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao atualizar item.") }
        }
    }

    fun deleteKnowledge(entryId: String) {
        viewModelScope.launch {
            repository.deleteKnowledgeEntry(entryId)
                .onSuccess { emitEvent("Item removido da base.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao remover item.") }
        }
    }

    // --- CONVERSATIONS & REAL-TIME MESSAGES ---

    fun createConversationAndOpen(contactName: String, contactPhone: String, initialMessage: String) {
        viewModelScope.launch {
            _isSaving.value = true
            repository.createConversation(contactName, contactPhone, initialMessage)
                .onSuccess { newId ->
                    _selectedConversationId.value = newId
                    emitEvent("Conversa iniciada.")
                }
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao criar conversa.") }
            _isSaving.value = false
        }
    }

    fun sendManualMessage(conversation: Conversation, body: String, asIncomingContact: Boolean = false) {
        val text = body.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            val sender = if (asIncomingContact) "contact" else "agent"
            var status = if (asIncomingContact) "delivered" else "sent"
            val settings = (agentSettingsState.value as? UiState.Success)?.data ?: AgentSettings()

            if (!asIncomingContact && settings.whatsappBridgeUrl.isNotBlank()) {
                val token = secretsStore.getBridgeToken(currentUserId)
                bridgeClient.dispatchOutboundMessage(
                    gatewayType = _gatewayType.value,
                    bridgeUrl = settings.whatsappBridgeUrl,
                    instanceName = _instanceName.value,
                    bridgeToken = token,
                    recipientPhone = conversation.contactPhone,
                    messageBody = text
                ).onSuccess { sent ->
                    status = if (sent) "delivered" else "simulated_bridge"
                }.onFailure { err ->
                    status = "simulated_bridge"
                    emitEvent("Salvo no painel. Falha ao enviar ao WhatsApp: ${err.localizedMessage}")
                }
            } else if (!asIncomingContact) {
                status = "simulated_bridge"
            }

            repository.sendMessage(conversation.id, sender, text, status)
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao enviar mensagem.") }
        }
    }

    fun generateAiReplyForConversation(conversation: Conversation, messages: List<ChatMessage>) {
        if (_aiReplyBusy.value) return
        viewModelScope.launch {
            _aiReplyBusy.value = true
            try {
                val settings = (agentSettingsState.value as? UiState.Success)?.data ?: AgentSettings()
                val knowledge = (knowledgeState.value as? UiState.Success)?.data ?: emptyList()
                val externalKey = secretsStore.getExternalAiKey(currentUserId)

                val result = aiService.generateAutoReplyAndQualify(
                    settings = settings,
                    knowledge = knowledge,
                    conversation = conversation,
                    messages = messages,
                    externalApiKey = externalKey
                )

                var status = "simulated_bridge"
                if (settings.whatsappBridgeUrl.isNotBlank()) {
                    val token = secretsStore.getBridgeToken(currentUserId)
                    bridgeClient.dispatchOutboundMessage(
                        gatewayType = _gatewayType.value,
                        bridgeUrl = settings.whatsappBridgeUrl,
                        instanceName = _instanceName.value,
                        bridgeToken = token,
                        recipientPhone = conversation.contactPhone,
                        messageBody = result.reply
                    ).onSuccess { sent ->
                        if (sent) status = "delivered"
                    }
                }

                repository.sendMessage(conversation.id, "ai", result.reply, status)
                repository.updateConversationLead(
                    conversationId = conversation.id,
                    leadStatus = result.leadStatus,
                    leadScore = result.leadScore,
                    leadSummary = result.leadSummary,
                    unreadCount = 0L
                )
                emitEvent("IA respondeu e atualizou score para ${result.leadScore}/100.")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI auto-reply timeout", e)
                emitEvent("Tempo esgotado na resposta da IA. Tente novamente.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI auto-reply failed", e)
                emitEvent(e.localizedMessage ?: "Erro ao gerar resposta da IA.")
            } finally {
                _aiReplyBusy.value = false
            }
        }
    }

    fun updateConversationLeadStatus(conversationId: String, status: String, aiAutoReply: Boolean? = null) {
        viewModelScope.launch {
            repository.updateConversationLead(
                conversationId = conversationId,
                leadStatus = status,
                aiAutoReply = aiAutoReply
            ).onFailure { emitEvent(it.localizedMessage ?: "Erro ao atualizar lead.") }
        }
    }

    fun toggleConversationAiAutoReply(conversationId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateConversationLead(conversationId = conversationId, aiAutoReply = enabled)
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao atualizar IA da conversa.") }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            repository.deleteConversation(conversationId)
                .onSuccess {
                    if (_selectedConversationId.value == conversationId) {
                        _selectedConversationId.value = null
                    }
                    emitEvent("Conversa excluída.")
                }
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao excluir conversa.") }
        }
    }

    // --- AI LEAD ANALYST CHAT ---

    fun askLeadAnalyst(question: String) {
        val text = question.trim()
        if (text.isEmpty() || _analystState.value is AiTaskState.Loading || _analystState.value is AiTaskState.Streaming) return
        viewModelScope.launch {
            _analystState.value = AiTaskState.Loading
            repository.addAnalystMessage("user", text)
            try {
                val settings = (agentSettingsState.value as? UiState.Success)?.data ?: AgentSettings()
                val conversations = (conversationsState.value as? UiState.Success)?.data ?: emptyList()
                val knowledge = (knowledgeState.value as? UiState.Success)?.data ?: emptyList()
                val history = (analystChatState.value as? UiState.Success)?.data ?: emptyList()
                val externalKey = secretsStore.getExternalAiKey(currentUserId)

                val fullReply = aiService.streamLeadAnalystReply(
                    question = text,
                    settings = settings,
                    conversations = conversations,
                    knowledge = knowledge,
                    chatHistory = history,
                    externalApiKey = externalKey,
                    onChunk = { partial ->
                        _analystState.value = AiTaskState.Streaming(partial)
                    }
                )

                if (fullReply.isNotBlank()) {
                    repository.addAnalystMessage("assistant", fullReply)
                    _analystState.value = AiTaskState.Idle
                } else {
                    _analystState.value = AiTaskState.Error("A IA retornou uma resposta vazia.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Analyst chat timeout", e)
                _analystState.value = AiTaskState.Error("Tempo esgotado. Tente novamente.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Analyst chat failed", e)
                _analystState.value = AiTaskState.Error(e.localizedMessage ?: "Erro ao consultar a IA.")
            }
        }
    }

    fun clearAnalystHistory() {
        viewModelScope.launch {
            repository.clearAnalystChat()
                .onSuccess { emitEvent("Histórico de análise limpo.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Erro ao limpar histórico.") }
        }
    }

    // --- OWNER ADMIN ACTIONS ---

    fun setUserRestricted(targetUserId: String, restrict: Boolean, reason: String) {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            repository.setUserAccountStatus(targetUserId, restrict, reason)
                .onSuccess {
                    emitEvent(if (restrict) "Usuário restringido com sucesso." else "Acesso do usuário reativado.")
                }
                .onFailure {
                    emitEvent(it.localizedMessage ?: "Erro ao atualizar status do usuário.")
                }
        }
    }
}
