package com.example.core

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val OWNER_ADMIN_EMAIL = "belitocandido60@gmail.com"

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data object Loading : AiTaskState
    data class Streaming(val text: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val role: String = "user",
    val accountStatus: String = "active",
    val restrictionReason: String = "",
    val emailVerifiedFlag: Boolean = false,
    val emailVerifiedNoticeSent: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val active: Boolean get() = accountStatus != "restricted"
    val restricted: Boolean get() = accountStatus == "restricted"
}

@Keep
@IgnoreExtraProperties
data class AgentSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val agentName: String = "Sofia AI",
    val businessName: String = "",
    val tone: String = "Consultivo",
    val language: String = "pt-BR",
    val systemPrompt: String = "Você é um agente comercial especialista em atendimento via WhatsApp. Responda com clareza, use apenas dados da base de conhecimento e faça perguntas naturais para qualificar cada lead.",
    val greetingMessage: String = "Olá! Que bom falar com você. Como posso ajudar hoje?",
    val qualificationCriteria: String = "Identificar necessidade principal, orçamento estimado, urgência/prazo e quem toma a decisão.",
    val fallbackMessage: String = "Vou encaminhar seu atendimento para um especialista humano responder em instantes.",
    val autoReplyActive: Boolean = true,
    val whatsappNumber: String = "",
    val whatsappStatus: String = "disconnected",
    val whatsappConnectionMode: String = "qr",
    val whatsappBridgeUrl: String = "",
    val whatsappPairingCode: String = "",
    val aiProvider: String = "firebase_gemini",
    val aiModelName: String = "gemini-4-hydrogen",
    val aiCustomEndpoint: String = "",
    val aiApiKeyMask: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class KnowledgeEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = "Geral",
    val content: String = "",
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val contactName: String = "",
    val contactPhone: String = "",
    val lastMessage: String = "",
    val leadStatus: String = "new",
    val leadScore: Long = 0L,
    val leadSummary: String = "",
    val aiAutoReply: Boolean = true,
    val unreadCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val sender: String = "contact",
    val body: String = "",
    val deliveryStatus: String = "sent",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AnalystChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

object AppConstants {
    val AGENT_TONES = listOf("Consultivo", "Amigável", "Formal", "Direto")
    val KNOWLEDGE_CATEGORIES = listOf("Preços", "Serviços", "FAQ", "Políticas", "Horários", "Geral")
    val LEAD_STATUS_OPTIONS = listOf(
        "new" to "Novo",
        "qualifying" to "Qualificando",
        "qualified" to "Qualificado",
        "human_handoff" to "Atendente",
        "disqualified" to "Descartado"
    )

    fun leadStatusLabel(status: String): String =
        LEAD_STATUS_OPTIONS.firstOrNull { it.first == status }?.second ?: "Novo"

    fun aiProviderLabel(provider: String): String = when (provider) {
        "openai_compatible" -> "API Externa (OpenAI / OpenRouter / Groq)"
        "custom_webhook" -> "Webhook Personalizado"
        else -> "Gemini Integrado (Sem chave necessária)"
    }

    fun maskApiKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= 8) return "••••" + trimmed.takeLast(2)
        return "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
    }
}
