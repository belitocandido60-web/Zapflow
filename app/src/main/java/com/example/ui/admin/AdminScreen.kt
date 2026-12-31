package com.example.ui.admin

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.OWNER_ADMIN_EMAIL
import com.example.core.UiState
import com.example.core.UserAccount
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.InitialsAvatar
import com.example.ui.components.MetricCard
import com.example.ui.theme.BadgeQualified
import com.example.ui.theme.MonoFontFamily

@Composable
fun AdminScreen(
    currentUserId: String,
    usersState: UiState<List<UserAccount>>,
    onSetUserRestricted: (targetUid: String, restrict: Boolean, reason: String) -> Unit
) {
    val users = (usersState as? UiState.Success)?.data ?: emptyList()
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var pendingTarget by remember { mutableStateOf<UserAccount?>(null) }

    val activeCount = users.count { it.active }
    val restrictedCount = users.count { it.restricted }
    val verifiedCount = users.count { it.emailVerifiedFlag }

    val filtered by remember(users, search, filter) {
        derivedStateOf {
            users.filter { u ->
                val matchesFilter = when (filter) {
                    "active" -> u.active
                    "restricted" -> u.restricted
                    else -> true
                }
                val q = search.trim().lowercase()
                val matchesQuery = q.isEmpty() ||
                    u.displayName.lowercase().contains(q) ||
                    u.email.lowercase().contains(q) ||
                    u.phoneNumber.lowercase().contains(q)
                matchesFilter && matchesQuery
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.AdminPanelSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column {
                Text(
                    text = "Painel Administrativo",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Visível apenas para $OWNER_ADMIN_EMAIL",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // KPI grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricCard(
                label = "Total",
                value = users.size.toString(),
                icon = Icons.Filled.Group,
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Ativos",
                value = activeCount.toString(),
                icon = Icons.Filled.CheckCircle,
                accent = BadgeQualified,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Restritos",
                value = restrictedCount.toString(),
                icon = Icons.Filled.Block,
                accent = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Verif.",
                value = verifiedCount.toString(),
                icon = Icons.Filled.MarkEmailRead,
                accent = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Buscar usuário por nome, e-mail ou número...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filter == "all",
                onClick = { filter = "all" },
                label = { Text("Todos (${users.size})") }
            )
            FilterChip(
                selected = filter == "active",
                onClick = { filter = "active" },
                label = { Text("Ativos ($activeCount)") }
            )
            FilterChip(
                selected = filter == "restricted",
                onClick = { filter = "restricted" },
                label = { Text("Restritos ($restrictedCount)") }
            )
        }

        when (usersState) {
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
                    icon = Icons.Filled.AdminPanelSettings,
                    title = "Erro ao carregar usuários",
                    subtitle = usersState.message
                )
            }
            is UiState.Success -> {
                if (filtered.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Filled.Group,
                        title = "Nenhum usuário encontrado",
                        subtitle = "Os usuários aparecerão aqui automaticamente após o login no ZapFlow AI."
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(filtered, key = { it.userId.ifBlank { it.id } }) { user ->
                            AdminUserCard(
                                user = user,
                                isSelf = user.userId == currentUserId,
                                onToggleRestrict = { pendingTarget = user }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingTarget?.let { target ->
        RestrictUserDialog(
            user = target,
            onDismiss = { pendingTarget = null },
            onConfirm = { restrict, reason ->
                onSetUserRestricted(target.userId.ifBlank { target.id }, restrict, reason)
                pendingTarget = null
            }
        )
    }
}

@Composable
private fun AdminUserCard(
    user: UserAccount,
    isSelf: Boolean,
    onToggleRestrict: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .border(
                    width = 1.dp,
                    color = if (user.restricted) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(18.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                InitialsAvatar(
                    name = user.displayName,
                    containerColor = if (user.restricted) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (user.restricted) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = user.displayName + if (isSelf) " (Você)" else "",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = user.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (user.phoneNumber.isNotBlank()) {
                        Text(
                            text = user.phoneNumber,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = if (user.restricted) MaterialTheme.colorScheme.errorContainer
                        else BadgeQualified.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (user.restricted) "Restrito" else "Ativo",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (user.restricted) MaterialTheme.colorScheme.onErrorContainer else BadgeQualified,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (user.emailVerifiedFlag) "E-mail verif." else "Pendente",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (!isSelf) {
                    if (user.restricted) {
                        Button(
                            onClick = onToggleRestrict,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("reactivate_user_${user.userId}")
                        ) {
                            Text("Reativar", style = MaterialTheme.typography.labelSmall)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onToggleRestrict,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("restrict_user_${user.userId}")
                        ) {
                            Text("Restringir", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (user.restricted && user.restrictionReason.isNotBlank()) {
                Text(
                    text = "Motivo: ${user.restrictionReason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun RestrictUserDialog(
    user: UserAccount,
    onDismiss: () -> Unit,
    onConfirm: (restrict: Boolean, reason: String) -> Unit
) {
    val willRestrict = user.active
    var reason by remember { mutableStateOf(user.restrictionReason) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (willRestrict) "Restringir ${user.displayName}?" else "Reativar ${user.displayName}?")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (willRestrict) {
                        "O usuário perderá imediatamente o acesso ao painel do ZapFlow AI até que você reative a conta."
                    } else {
                        "O usuário poderá voltar a usar normalmente o aplicativo."
                    }
                )
                if (willRestrict) {
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it.take(300) },
                        label = { Text("Motivo (opcional)") },
                        placeholder = { Text("Ex.: Assinatura expirada ou uso indevido") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(willRestrict, reason) },
                colors = if (willRestrict) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Text(if (willRestrict) "Confirmar restrição" else "Confirmar reativação")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
