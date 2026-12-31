package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AgentSettings
import com.example.core.LocalSecretsStore
import com.example.core.UiState
import com.example.core.configureAppCheck
import com.example.data.WhatsAppBridgeClient
import com.example.data.ZapFlowAiService
import com.example.data.ZapFlowRepository
import com.example.ui.MainViewModel
import com.example.ui.admin.AdminScreen
import com.example.ui.agent.AgentKnowledgeScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.RestrictedAccountScreen
import com.example.ui.auth.signOutUser
import com.example.ui.connections.ConnectionsScreen
import com.example.ui.inbox.InboxScreen
import com.example.ui.leads.LeadsAnalystScreen
import com.example.ui.theme.ZapFlowTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class AppTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    INBOX("inbox", "Chats", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    LEADS("leads", "Leads", Icons.Filled.Insights, Icons.Outlined.Insights),
    AGENT("agent", "Agente", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    CONNECT("connect", "Conectar", Icons.Filled.QrCode2, Icons.Outlined.QrCode2),
    ADMIN("admin", "Admin", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // MUST run before Compose UI, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            ZapFlowTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ZapFlowRoot()
                }
            }
        }
    }
}

@Composable
private fun ZapFlowRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var pendingPhone by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (currentUser == null) {
        AuthScreen(
            onAuthSuccess = { phone ->
                pendingPhone = phone
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        val uid = currentUser!!.uid
        key(uid) {
            ZapFlowWorkspace(
                currentUserId = uid,
                pendingPhone = pendingPhone
            )
        }
    }
}

@Composable
private fun ZapFlowWorkspace(
    currentUserId: String,
    pendingPhone: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: MainViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                MainViewModel(
                    currentUserId = currentUserId,
                    pendingPhoneNumber = pendingPhone,
                    repository = ZapFlowRepository(context),
                    aiService = ZapFlowAiService(),
                    bridgeClient = WhatsAppBridgeClient(),
                    secretsStore = LocalSecretsStore(context)
                )
            }
        }
    )

    val accountState by vm.accountState.collectAsStateWithLifecycle()
    val agentState by vm.agentSettingsState.collectAsStateWithLifecycle()
    val knowledgeState by vm.knowledgeState.collectAsStateWithLifecycle()
    val conversationsState by vm.conversationsState.collectAsStateWithLifecycle()
    val selectedConvId by vm.selectedConversationId.collectAsStateWithLifecycle()
    val messagesState by vm.selectedMessagesState.collectAsStateWithLifecycle()
    val analystChatState by vm.analystChatState.collectAsStateWithLifecycle()
    val analystState by vm.analystState.collectAsStateWithLifecycle()
    val adminUsersState by vm.adminUsersState.collectAsStateWithLifecycle()
    val isAdmin by vm.isAdmin.collectAsStateWithLifecycle()
    val aiReplyBusy by vm.aiReplyBusy.collectAsStateWithLifecycle()
    val isSaving by vm.isSaving.collectAsStateWithLifecycle()
    val externalKeyPresent by vm.externalKeyPresent.collectAsStateWithLifecycle()
    val bridgeTokenPresent by vm.bridgeTokenPresent.collectAsStateWithLifecycle()
    val gatewayType by vm.gatewayType.collectAsStateWithLifecycle()
    val instanceName by vm.instanceName.collectAsStateWithLifecycle()
    val liveQrBase64 by vm.liveQrBase64.collectAsStateWithLifecycle()
    val connectionBusy by vm.connectionBusy.collectAsStateWithLifecycle()
    val connectionFeedback by vm.connectionFeedback.collectAsStateWithLifecycle()

    val account = (accountState as? UiState.Success)?.data
    val agentSettings = (agentState as? UiState.Success)?.data ?: AgentSettings(userId = currentUserId)

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.events.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Immediate real-time lockout if the admin restricts this user
    if (account != null && account.restricted && !isAdmin) {
        RestrictedAccountScreen(
            email = account.email,
            reason = account.restrictionReason,
            onSignOut = {
                signOutUser(credentialManager, scope)
            }
        )
        return
    }

    val visibleTabs = remember(isAdmin) {
        if (isAdmin) AppTab.entries else AppTab.entries.filter { it != AppTab.ADMIN }
    }
    var currentTabName by rememberSaveable { mutableStateOf(AppTab.INBOX.name) }
    val currentTab = visibleTabs.firstOrNull { it.name == currentTabName } ?: AppTab.INBOX

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        visibleTabs.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTabName = tab.name },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                        modifier = Modifier.size(22.dp)
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        visibleTabs.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTabName = tab.name },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_tab_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
                        AppTab.INBOX -> InboxScreen(
                            conversationsState = conversationsState,
                            agentSettings = agentSettings,
                            selectedConversationId = selectedConvId,
                            messagesState = messagesState,
                            aiReplyBusy = aiReplyBusy,
                            isSaving = isSaving,
                            onSelectConversation = vm::selectConversation,
                            onCreateConversation = vm::createConversationAndOpen,
                            onSendMessage = vm::sendManualMessage,
                            onTriggerAiReply = vm::generateAiReplyForConversation,
                            onToggleConversationAi = vm::toggleConversationAiAutoReply,
                            onUpdateLeadStatus = { id, status -> vm.updateConversationLeadStatus(id, status) },
                            onDeleteConversation = vm::deleteConversation
                        )

                        AppTab.LEADS -> LeadsAnalystScreen(
                            conversationsState = conversationsState,
                            analystChatState = analystChatState,
                            analystState = analystState,
                            onAskAnalyst = vm::askLeadAnalyst,
                            onClearChat = vm::clearAnalystHistory
                        )

                        AppTab.AGENT -> AgentKnowledgeScreen(
                            agentSettings = agentSettings,
                            knowledgeState = knowledgeState,
                            externalKeyPresent = externalKeyPresent,
                            isSaving = isSaving,
                            onToggleGlobalAutoReply = vm::toggleGlobalAutoReply,
                            onSaveAgentProfile = vm::saveAgentProfile,
                            onSaveAiApi = vm::saveAiApiSettings,
                            onClearExternalAiKey = vm::clearExternalAiKey,
                            onSaveKnowledge = vm::saveKnowledge,
                            onToggleKnowledge = vm::toggleKnowledge,
                            onDeleteKnowledge = vm::deleteKnowledge
                        )

                        AppTab.CONNECT -> ConnectionsScreen(
                            account = account,
                            agentSettings = agentSettings,
                            gatewayType = gatewayType,
                            instanceName = instanceName,
                            liveQrBase64 = liveQrBase64,
                            bridgeTokenPresent = bridgeTokenPresent,
                            connectionBusy = connectionBusy,
                            connectionFeedback = connectionFeedback,
                            isAdmin = isAdmin,
                            isSaving = isSaving,
                            onRequestLiveQrOrCode = vm::requestLiveQrOrPairingCode,
                            onVerifyConnection = vm::verifyAndSaveGatewayConnection,
                            onDisconnect = vm::disconnectWhatsApp,
                            onUpdateProfile = vm::updateUserProfile,
                            onSendVerificationEmail = vm::sendEmailVerification,
                            onRefreshVerification = vm::refreshEmailVerificationStatus,
                            onSignOut = { signOutUser(credentialManager, scope) },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            }
                        )

                        AppTab.ADMIN -> if (isAdmin) {
                            AdminScreen(
                                currentUserId = currentUserId,
                                usersState = adminUsersState,
                                onSetUserRestricted = vm::setUserRestricted
                            )
                        }
                    }
                }
            }
        }
    }
}
