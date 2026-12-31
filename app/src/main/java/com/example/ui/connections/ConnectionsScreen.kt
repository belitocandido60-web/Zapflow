package com.example.ui.connections

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AgentSettings
import com.example.core.UserAccount
import com.example.core.WhatsAppGatewayType
import com.example.ui.components.StatusDot
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.WhatsappMint

@Composable
fun ConnectionsScreen(
    account: UserAccount?,
    agentSettings: AgentSettings,
    gatewayType: WhatsAppGatewayType,
    instanceName: String,
    liveQrBase64: String,
    bridgeTokenPresent: Boolean,
    connectionBusy: Boolean,
    connectionFeedback: Pair<Boolean, String>?,
    isAdmin: Boolean,
    isSaving: Boolean,
    onRequestLiveQrOrCode: (
        type: WhatsAppGatewayType,
        bridgeUrl: String,
        instanceName: String,
        bridgeToken: String,
        phone: String,
        mode: String
    ) -> Unit,
    onVerifyConnection: (
        type: WhatsAppGatewayType,
        bridgeUrl: String,
        instanceName: String,
        bridgeToken: String,
        phone: String,
        mode: String
    ) -> Unit,
    onDisconnect: () -> Unit,
    onUpdateProfile: (displayName: String, phone: String) -> Unit,
    onSendVerificationEmail: () -> Unit,
    onRefreshVerification: () -> Unit,
    onSignOut: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current

    var selectedGateway by remember(gatewayType) { mutableStateOf(gatewayType) }
    var mode by remember(agentSettings.whatsappConnectionMode) { mutableStateOf(agentSettings.whatsappConnectionMode) }
    var waPhone by remember(agentSettings.whatsappNumber) { mutableStateOf(agentSettings.whatsappNumber) }
    var bridgeUrl by remember(agentSettings.whatsappBridgeUrl) { mutableStateOf(agentSettings.whatsappBridgeUrl) }
    var editedInstance by remember(instanceName) { mutableStateOf(instanceName) }
    var bridgeToken by remember { mutableStateOf("") }

    var profileName by remember(account?.displayName) { mutableStateOf(account?.displayName.orEmpty()) }
    var profilePhone by remember(account?.phoneNumber) { mutableStateOf(account?.phoneNumber.orEmpty()) }

    val isConnected = agentSettings.whatsappStatus == "connected"
    val qrBitmap = remember(liveQrBase64) { decodeBase64Bitmap(liveQrBase64) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Conexão & Conta",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        // Real WhatsApp Connection Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusDot(
                            color = when (agentSettings.whatsappStatus) {
                                "connected" -> WhatsappMint
                                "pairing" -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.outline
                            },
                            size = 10.dp
                        )
                        Text(
                            text = when (agentSettings.whatsappStatus) {
                                "connected" -> "WhatsApp conectado"
                                "pairing" -> "Aguardando pareamento real"
                                else -> "WhatsApp desconectado"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = selectedGateway.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Clear, honest architectural explanation banner
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Para conectar seu WhatsApp real sem API paga, use o modo Termux Local (Baileys rodando no próprio celular em http://127.0.0.1:3000). Você também pode usar Evolution API ou Meta Cloud API.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                // Step 1: Gateway selector
                Text(
                    text = "1. Servidor / Ponte do WhatsApp",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WhatsAppGatewayType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedGateway == type,
                            onClick = {
                                selectedGateway = type
                                if (type == WhatsAppGatewayType.TERMUX_LOCAL && bridgeUrl.isBlank()) {
                                    bridgeUrl = "http://127.0.0.1:3000"
                                }
                            },
                            label = { Text(type.label) },
                            modifier = Modifier.testTag("gateway_chip_${type.id}")
                        )
                    }
                }

                OutlinedTextField(
                    value = bridgeUrl,
                    onValueChange = { bridgeUrl = it.take(300) },
                    label = {
                        Text(
                            when (selectedGateway) {
                                WhatsAppGatewayType.TERMUX_LOCAL -> "Endereço local do Termux"
                                WhatsAppGatewayType.EVOLUTION -> "URL HTTPS da Evolution API"
                                WhatsAppGatewayType.META_CLOUD -> "Endpoint Graph API (/messages)"
                                WhatsAppGatewayType.GENERIC_WEBHOOK -> "URL HTTPS do Webhook"
                            }
                        )
                    },
                    placeholder = {
                        Text(
                            when (selectedGateway) {
                                WhatsAppGatewayType.TERMUX_LOCAL -> "http://127.0.0.1:3000"
                                WhatsAppGatewayType.EVOLUTION -> "https://api.seusite.com"
                                WhatsAppGatewayType.META_CLOUD -> "https://graph.facebook.com/v21.0/ID/messages"
                                WhatsAppGatewayType.GENERIC_WEBHOOK -> "https://seu-servidor.com/webhook"
                            }
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("whatsapp_gateway_url_input")
                )

                if (selectedGateway == WhatsAppGatewayType.EVOLUTION) {
                    OutlinedTextField(
                        value = editedInstance,
                        onValueChange = { editedInstance = it.take(80) },
                        label = { Text("Nome da instância") },
                        placeholder = { Text("minha-empresa") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("whatsapp_instance_input")
                    )
                }

                OutlinedTextField(
                    value = bridgeToken,
                    onValueChange = { bridgeToken = it.take(240) },
                    label = {
                        Text(
                            when (selectedGateway) {
                                WhatsAppGatewayType.TERMUX_LOCAL -> "Token local (opcional)"
                                WhatsAppGatewayType.EVOLUTION -> "API Key da Evolution"
                                WhatsAppGatewayType.META_CLOUD -> "Access Token da Meta"
                                WhatsAppGatewayType.GENERIC_WEBHOOK -> "Token Bearer (opcional)"
                            }
                        )
                    },
                    placeholder = {
                        Text(if (bridgeTokenPresent) "Chave salva neste aparelho" else "Opcional no Termux local")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("whatsapp_token_input")
                )

                // Step 2: Pairing method for Termux Local & Evolution API
                if (selectedGateway == WhatsAppGatewayType.TERMUX_LOCAL || selectedGateway == WhatsAppGatewayType.EVOLUTION) {
                    Text(
                        text = "2. Método de pareamento",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = mode == "qr",
                            onClick = { mode = "qr" },
                            leadingIcon = { Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("QR Code real") }
                        )
                        FilterChip(
                            selected = mode == "phone_code",
                            onClick = { mode = "phone_code" },
                            leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Código por Número") }
                        )
                    }

                    if (mode == "qr") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (qrBitmap != null) {
                                Box(
                                    modifier = Modifier
                                        .width(230.dp)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color.White)
                                        .border(1.5.dp, WhatsappMint, RoundedCornerShape(20.dp))
                                        .padding(12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = qrBitmap,
                                        contentDescription = "QR Code real do WhatsApp",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Text(
                                    text = "QR Code real da Evolution API! Abra WhatsApp > Aparelhos conectados > Conectar um aparelho.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.QrCode2,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Text(
                                            text = "Nenhum QR Code carregado",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (selectedGateway == WhatsAppGatewayType.TERMUX_LOCAL) {
                                                "Inicie seu servidor Baileys no Termux em http://127.0.0.1:3000 e toque em \"Buscar QR Code real\"."
                                            } else {
                                                "Preencha a URL, instância e API Key acima e toque em \"Buscar QR Code real\"."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    onRequestLiveQrOrCode(
                                        selectedGateway, bridgeUrl, editedInstance, bridgeToken, waPhone, "qr"
                                    )
                                    bridgeToken = ""
                                },
                                enabled = !connectionBusy,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("fetch_real_qr_button")
                            ) {
                                if (connectionBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("Buscar QR Code real")
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = waPhone,
                                onValueChange = { waPhone = it.take(32) },
                                label = { Text("Número WhatsApp com DDI e DDD") },
                                placeholder = { Text("5511999998888") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    onRequestLiveQrOrCode(
                                        selectedGateway, bridgeUrl, editedInstance, bridgeToken, waPhone, "phone_code"
                                    )
                                    bridgeToken = ""
                                },
                                enabled = !connectionBusy && waPhone.filter { it.isDigit() }.length >= 8,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("generate_pairing_code_button")
                            ) {
                                if (connectionBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text("Solicitar código real ao servidor")
                            }
                            if (agentSettings.whatsappPairingCode.isNotBlank() && !agentSettings.whatsappPairingCode.startsWith("QR-")) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = agentSettings.whatsappPairingCode,
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 22.sp,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("pairing_code", agentSettings.whatsappPairingCode))
                                            onShowMessage("Código copiado!")
                                        }) {
                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar código")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (selectedGateway == WhatsAppGatewayType.META_CLOUD) {
                                "Use a URL oficial Graph API com seu Phone Number ID e Access Token permanente."
                            } else {
                                "Use um endpoint HTTPS próprio que aceite POST JSON { to, message, source }."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Inline real diagnostic feedback banner
                AnimatedVisibility(visible = connectionFeedback != null) {
                    connectionFeedback?.let { (ok, msg) ->
                        Surface(
                            color = if (ok) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (ok) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ok) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onVerifyConnection(
                                selectedGateway, bridgeUrl, editedInstance, bridgeToken, waPhone, mode
                            )
                            bridgeToken = ""
                        },
                        enabled = !connectionBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("verify_whatsapp_connection_button")
                    ) {
                        Text("Verificar conexão")
                    }
                    if (isConnected) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Desconectar")
                        }
                    }
                }
            }
        }

        // User Profile & Email Verification Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Cadastro & Verificação",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isAdmin) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text("Admin", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }

                val verified = account?.emailVerifiedFlag == true
                Surface(
                    color = if (verified) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (verified) Icons.Filled.CheckCircle else Icons.Filled.MarkEmailUnread,
                            contentDescription = null,
                            tint = if (verified) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = account?.email.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (verified) "E-mail verificado com segurança" else "Verificação de e-mail pendente",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!verified) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onSendVerificationEmail,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Enviar verificação", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = onRefreshVerification,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Já confirmei", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it.take(80) },
                    label = { Text("Nome completo") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = profilePhone,
                    onValueChange = { profilePhone = it.take(32) },
                    label = { Text("Telefone / WhatsApp cadastrado") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onUpdateProfile(profileName, profilePhone) },
                    enabled = !isSaving && profileName.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Salvar dados do cadastro")
                }

                OutlinedButton(
                    onClick = onSignOut,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sair da conta")
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

private fun decodeBase64Bitmap(raw: String): androidx.compose.ui.graphics.ImageBitmap? {
    val clean = raw.substringAfter("base64,", raw).trim()
    if (clean.isEmpty()) return null
    return try {
        val bytes = Base64.decode(clean, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
