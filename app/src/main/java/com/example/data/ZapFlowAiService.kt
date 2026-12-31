package com.example.data

import android.util.Log
import com.example.core.AgentSettings
import com.example.core.AnalystChatMessage
import com.example.core.ChatMessage
import com.example.core.Conversation
import com.example.core.KnowledgeEntry
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

private const val TAG = "ZapFlowAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class AutoReplyQualification(
    val reply: String,
    val leadStatus: String,
    val leadScore: Long,
    val leadSummary: String
)

class ZapFlowAiService {

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val qualificationSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "reply" to Schema.string(description = "Resposta natural em português para enviar ao cliente no WhatsApp."),
                "leadStatus" to Schema.enumeration(
                    values = listOf("new", "qualifying", "qualified", "disqualified", "human_handoff"),
                    description = "Estágio atual de qualificação do lead."
                ),
                "leadScore" to Schema.integer(description = "Pontuação do lead de 0 a 100."),
                "leadSummary" to Schema.string(description = "Resumo objetivo de até 2 frases do perfil e necessidade do lead.")
            )
        )
    }

    private fun buildTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private fun buildQualificationModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = qualificationSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryTextModel by lazy {
        buildTextModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }
    private val fallbackTextModel by lazy {
        buildTextModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val primaryQualModel by lazy {
        buildQualificationModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }
    private val fallbackQualModel by lazy {
        buildQualificationModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over to gemini-3.5-flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun formatKnowledgeBlock(knowledge: List<KnowledgeEntry>): String {
        val active = knowledge.filter { it.enabled }
        if (active.isEmpty()) return "Nenhum documento ativo na base de conhecimento."
        return active.joinToString("\n\n") { entry ->
            "[${entry.category}] ${entry.title}:\n${entry.content}"
        }
    }

    /**
     * Generates a contextual WhatsApp auto-reply and lead qualification score/summary.
     * Supports Gemini via Firebase AI Logic (default, no API key needed) or user's own
     * OpenAI-compatible API endpoint/key stored strictly on-device.
     */
    suspend fun generateAutoReplyAndQualify(
        settings: AgentSettings,
        knowledge: List<KnowledgeEntry>,
        conversation: Conversation,
        messages: List<ChatMessage>,
        externalApiKey: String
    ): AutoReplyQualification {
        val historyText = messages.takeLast(16).joinToString("\n") { msg ->
            val who = when (msg.sender) {
                "contact" -> conversation.contactName
                "ai" -> settings.agentName
                else -> "Atendente Humano"
            }
            "$who: ${msg.body}"
        }

        val prompt = """
            Você é ${settings.agentName}, agente virtual de atendimento no WhatsApp da empresa "${settings.businessName.ifBlank { "nossa empresa" }}".
            Tom de voz: ${settings.tone}. Idioma: ${settings.language}.
            Instruções do agente: ${settings.systemPrompt}
            Critérios de qualificação de lead: ${settings.qualificationCriteria}
            Mensagem de fallback caso não saiba responder: ${settings.fallbackMessage}

            BASE DE CONHECIMENTO (use prioritariamente estas informações):
            ${formatKnowledgeBlock(knowledge)}

            CONTATO: ${conversation.contactName} (${conversation.contactPhone})
            HISTÓRICO DA CONVERSA:
            $historyText

            Gere a próxima resposta para enviar ao contato no WhatsApp e avalie a qualificação do lead.
            Se o cliente pedir atendimento humano explícito ou assunto fora da base, use leadStatus "human_handoff".
        """.trimIndent()

        if (settings.aiProvider == "openai_compatible" &&
            settings.aiCustomEndpoint.isNotBlank() &&
            externalApiKey.isNotBlank()
        ) {
            return callOpenAiCompatibleQualification(
                endpoint = settings.aiCustomEndpoint,
                modelName = settings.aiModelName,
                apiKey = externalApiKey,
                prompt = prompt
            )
        }

        val jsonText = runWithFallback(primaryQualModel, fallbackQualModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("A IA retornou uma resposta vazia.")
        }

        val json = JSONObject(jsonText)
        val reply = json.optString("reply").trim()
        val rawStatus = json.optString("leadStatus", "qualifying")
        val validStatuses = setOf("new", "qualifying", "qualified", "disqualified", "human_handoff")
        val status = if (rawStatus in validStatuses) rawStatus else "qualifying"
        val score = json.optLong("leadScore", 50L).coerceIn(0L, 100L)
        val summary = json.optString("leadSummary").trim().take(1000)

        return AutoReplyQualification(
            reply = if (reply.isNotEmpty()) reply else settings.fallbackMessage,
            leadStatus = status,
            leadScore = score,
            leadSummary = summary
        )
    }

    /**
     * Streams a response from the internal AI Lead Analyst chat using live CRM data.
     */
    suspend fun streamLeadAnalystReply(
        question: String,
        settings: AgentSettings,
        conversations: List<Conversation>,
        knowledge: List<KnowledgeEntry>,
        chatHistory: List<AnalystChatMessage>,
        externalApiKey: String,
        onChunk: (String) -> Unit
    ): String {
        val leadsDigest = if (conversations.isEmpty()) {
            "Nenhum contato ou lead registrado até o momento."
        } else {
            conversations.joinToString("\n") { c ->
                "- ${c.contactName} (${c.contactPhone}) | status=${c.leadStatus} | score=${c.leadScore}/100 | autoIA=${if (c.aiAutoReply) "on" else "off"} | resumo=\"${c.leadSummary.ifBlank { "sem resumo" }}\" | última=\"${c.lastMessage.take(140)}\""
            }
        }

        val recentHistory = chatHistory.takeLast(8).joinToString("\n") { msg ->
            "${if (msg.role == "user") "Gestor" else "Analista IA"}: ${msg.content}"
        }

        val qualifiedCount = conversations.count { it.leadStatus == "qualified" }
        val qualifyingCount = conversations.count { it.leadStatus == "qualifying" }
        val handoffCount = conversations.count { it.leadStatus == "human_handoff" }

        val prompt = """
            Você é o Analista de Leads e CRM do ZapFlow AI, falando diretamente com o gestor em português do Brasil.
            Responda de forma executiva, objetiva e prática, destacando nomes, scores, motivos e próximos passos.
            Use formatação limpa em texto simples (sem tabelas Markdown complexas).

            RESUMO ATUAL DO FUNIL:
            - Total de conversas: ${conversations.size}
            - Leads qualificados: $qualifiedCount
            - Em qualificação: $qualifyingCount
            - Aguardando atendente humano: $handoffCount
            - Agente configurado: ${settings.agentName} (tom ${settings.tone})
            - Documentos ativos na base de conhecimento: ${knowledge.count { it.enabled }}

            LISTA DE CONVERSAS E LEADS:
            $leadsDigest

            HISTÓRICO DA ANÁLISE:
            $recentHistory

            PERGUNTA DO GESTOR:
            $question
        """.trimIndent()

        if (settings.aiProvider == "openai_compatible" &&
            settings.aiCustomEndpoint.isNotBlank() &&
            externalApiKey.isNotBlank()
        ) {
            val reply = callOpenAiCompatibleText(
                endpoint = settings.aiCustomEndpoint,
                modelName = settings.aiModelName,
                apiKey = externalApiKey,
                prompt = prompt
            )
            onChunk(reply)
            return reply
        }

        return runWithFallback(primaryTextModel, fallbackTextModel) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    private suspend fun callOpenAiCompatibleText(
        endpoint: String,
        modelName: String,
        apiKey: String,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        val url = validateExternalUrl(endpoint)
        val bodyJson = JSONObject().apply {
            put("model", modelName.ifBlank { "gpt-4o-mini" })
            put("temperature", 0.4)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    }
                )
            )
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val respBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Erro HTTP ${response.code} na API externa configurada.")
            }
            val parsed = JSONObject(respBody)
            parsed.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
        }
    }

    private suspend fun callOpenAiCompatibleQualification(
        endpoint: String,
        modelName: String,
        apiKey: String,
        prompt: String
    ): AutoReplyQualification {
        val strictPrompt = """
            $prompt

            Retorne SOMENTE um objeto JSON válido com as chaves:
            {"reply": string, "leadStatus": "new"|"qualifying"|"qualified"|"disqualified"|"human_handoff", "leadScore": integer 0..100, "leadSummary": string}
        """.trimIndent()
        val raw = callOpenAiCompatibleText(endpoint, modelName, apiKey, strictPrompt)
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val json = JSONObject(raw)
        return AutoReplyQualification(
            reply = json.optString("reply").ifBlank { "Obrigado pela mensagem! Em instantes retornamos." },
            leadStatus = json.optString("leadStatus", "qualifying"),
            leadScore = json.optLong("leadScore", 50L).coerceIn(0L, 100L),
            leadSummary = json.optString("leadSummary").take(1000)
        )
    }

    private fun validateExternalUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase().orEmpty()
        require(scheme == "https") { "A URL da API externa deve começar com https://" }
        val host = uri.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "Endereço de servidor inválido." }
        require(
            host != "localhost" &&
                host != "127.0.0.1" &&
                !host.startsWith("10.") &&
                !host.startsWith("192.168.") &&
                !host.startsWith("169.254.")
        ) { "Endereços locais ou privados não são permitidos." }
        return trimmed
    }
}
