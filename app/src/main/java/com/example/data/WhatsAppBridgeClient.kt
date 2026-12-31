package com.example.data

import com.example.core.WhatsAppGatewayType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WhatsAppConnectResult(
    val qrBase64: String = "",
    val pairingCode: String = "",
    val state: String = "connecting",
    val detail: String = ""
)

data class WhatsAppStateResult(
    val connected: Boolean,
    val state: String,
    val detail: String
)

/**
 * Real WhatsApp gateway client supporting:
 * 1) Evolution API (v1/v2) — live QR Code (base64 PNG), live 8-digit pairing code, status check & sendText
 * 2) Meta WhatsApp Business Cloud API — official Graph API text delivery
 * 3) Generic HTTPS Webhook — custom bridge POST endpoint
 *
 * Enforces HTTPS and rejects loopback/private/metadata addresses.
 */
class WhatsAppBridgeClient {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private fun validateGatewayUrl(rawUrl: String, gatewayType: WhatsAppGatewayType): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        require(trimmed.isNotEmpty()) {
            if (gatewayType == WhatsAppGatewayType.TERMUX_LOCAL) {
                "Informe o endereço local do Termux (ex.: http://127.0.0.1:3000)."
            } else {
                "Informe a URL HTTPS do seu servidor WhatsApp."
            }
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            throw IllegalArgumentException("URL inválida.")
        }
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "Endereço de servidor inválido." }

        if (gatewayType == WhatsAppGatewayType.TERMUX_LOCAL) {
            require(scheme == "http" || scheme == "https") {
                "Use http://127.0.0.1:3000 para conectar ao Termux neste celular."
            }
            require(host == "127.0.0.1" || host == "localhost") {
                "No modo Termux Local, use apenas http://127.0.0.1:<porta> ou http://localhost:<porta>."
            }
            return trimmed
        }

        require(scheme == "https") {
            "A URL do servidor WhatsApp remoto deve começar com https://"
        }
        require(
            host != "localhost" &&
                host != "127.0.0.1" &&
                host != "0.0.0.0" &&
                !host.startsWith("10.") &&
                !host.startsWith("192.168.") &&
                !host.startsWith("169.254.") &&
                !isPrivate172(host)
        ) {
            "Por segurança, endereços locais ou privados não são permitidos neste modo. Use Termux Local ou um domínio HTTPS público."
        }
        return trimmed
    }

    private fun isPrivate172(host: String): Boolean {
        if (!host.startsWith("172.")) return false
        val second = host.split(".").getOrNull(1)?.toIntOrNull() ?: return false
        return second in 16..31
    }

    private fun normalizePhoneDigits(rawPhone: String): String =
        rawPhone.filter { it.isDigit() }

    /**
     * Requests a REAL WhatsApp QR Code (base64 PNG) or 8-digit pairing code from a local
     * Termux Baileys script running on the same device (http://127.0.0.1:3000).
     */
    suspend fun requestTermuxConnect(
        baseUrl: String,
        apiKey: String = "",
        phoneForPairingCode: String = ""
    ): Result<WhatsAppConnectResult> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = validateGatewayUrl(baseUrl, WhatsAppGatewayType.TERMUX_LOCAL)
            val digits = normalizePhoneDigits(phoneForPairingCode)
            val url = if (digits.length >= 8) "$cleanBase/qr?number=$digits" else "$cleanBase/qr"

            val builder = Request.Builder().url(url).get()
            if (apiKey.isNotBlank()) {
                builder.addHeader("Authorization", "Bearer ${apiKey.trim()}")
            }

            client.newCall(builder.build()).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Servidor Termux respondeu HTTP ${resp.code}: ${bodyStr.take(160)}")
                    )
                }
                val json = JSONObject(bodyStr.ifBlank { "{}" })
                val qrBase64 = extractQrBase64(json)
                val pairingCode = json.optString("pairingCode").ifBlank {
                    json.optString("code")
                }
                val state = json.optString("state").ifBlank {
                    if (json.optBoolean("connected", false)) "open" else "connecting"
                }
                Result.success(
                    WhatsAppConnectResult(
                        qrBase64 = qrBase64,
                        pairingCode = pairingCode,
                        state = state,
                        detail = when {
                            state.equals("open", ignoreCase = true) -> "Termux local conectado ao WhatsApp!"
                            pairingCode.isNotBlank() -> "Código real recebido do Termux! Digite no WhatsApp > Aparelhos conectados."
                            qrBase64.isNotBlank() -> "QR Code real recebido do Termux! Escaneie no WhatsApp > Aparelhos conectados."
                            else -> "Termux respondeu (estado: $state). Aguarde o QR ser gerado e toque novamente."
                        }
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Não foi possível falar com o Termux em $baseUrl. Confirme se o script Node/Baileys está rodando. (${e.localizedMessage ?: "sem conexão"})"
                )
            )
        }
    }

    /**
     * Requests a REAL WhatsApp QR Code (base64 PNG) or 8-digit pairing code from Evolution API.
     */
    suspend fun requestEvolutionConnect(
        baseUrl: String,
        instanceName: String,
        apiKey: String,
        phoneForPairingCode: String = ""
    ): Result<WhatsAppConnectResult> = withContext(Dispatchers.IO) {
        try {
            val cleanBase = validateGatewayUrl(baseUrl, WhatsAppGatewayType.EVOLUTION)
            val cleanInstance = instanceName.trim()
            require(cleanInstance.isNotEmpty()) { "Informe o nome da instância da Evolution API." }
            require(apiKey.isNotBlank()) { "Informe a API Key da Evolution API." }

            val encodedInstance = URLEncoder.encode(cleanInstance, "UTF-8")
            val digits = normalizePhoneDigits(phoneForPairingCode)
            val url = if (digits.length >= 8) {
                "$cleanBase/instance/connect/$encodedInstance?number=$digits"
            } else {
                "$cleanBase/instance/connect/$encodedInstance"
            }

            val req = Request.Builder()
                .url(url)
                .addHeader("apikey", apiKey.trim())
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val hint = when (resp.code) {
                        401, 403 -> "API Key inválida ou sem permissão (HTTP ${resp.code})."
                        404 -> "Instância \"$cleanInstance\" não encontrada no servidor (HTTP 404)."
                        else -> "Servidor respondeu HTTP ${resp.code}: ${bodyStr.take(180)}"
                    }
                    return@withContext Result.failure(IllegalStateException(hint))
                }

                val json = JSONObject(bodyStr.ifBlank { "{}" })
                val qrBase64 = extractQrBase64(json)
                val pairingCode = json.optString("pairingCode").ifBlank {
                    json.optJSONObject("qrcode")?.optString("pairingCode").orEmpty()
                }
                val state = json.optString("state").ifBlank {
                    json.optJSONObject("instance")?.optString("state").orEmpty()
                }.ifBlank { "connecting" }

                Result.success(
                    WhatsAppConnectResult(
                        qrBase64 = qrBase64,
                        pairingCode = pairingCode,
                        state = state,
                        detail = when {
                            state.equals("open", ignoreCase = true) -> "WhatsApp já está conectado nesta instância."
                            pairingCode.isNotBlank() -> "Código real recebido! Digite no WhatsApp > Aparelhos conectados > Conectar com número."
                            qrBase64.isNotBlank() -> "QR Code real recebido! Escaneie agora no WhatsApp > Aparelhos conectados."
                            else -> "Resposta recebida do servidor (estado: $state). Verifique se a instância está iniciada."
                        }
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun extractQrBase64(json: JSONObject): String {
        val direct = json.optString("base64").ifBlank {
            json.optJSONObject("qrcode")?.optString("base64").orEmpty()
        }
        return direct.substringAfter("base64,", direct).trim()
    }

    /**
     * Checks live connection state on the configured gateway.
     */
    suspend fun checkConnectionState(
        gatewayType: WhatsAppGatewayType,
        bridgeUrl: String,
        instanceName: String,
        token: String
    ): Result<WhatsAppStateResult> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = validateGatewayUrl(bridgeUrl, gatewayType)
            when (gatewayType) {
                WhatsAppGatewayType.TERMUX_LOCAL -> {
                    val builder = Request.Builder().url("$cleanUrl/status").get()
                    if (token.isNotBlank()) {
                        builder.addHeader("Authorization", "Bearer ${token.trim()}")
                    }
                    client.newCall(builder.build()).execute().use { resp ->
                        val bodyStr = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            return@withContext Result.failure(
                                IllegalStateException("Termux respondeu HTTP ${resp.code}.")
                            )
                        }
                        val json = JSONObject(bodyStr.ifBlank { "{}" })
                        val state = json.optString("state").ifBlank {
                            if (json.optBoolean("connected", false)) "open" else "connecting"
                        }
                        val open = state.equals("open", ignoreCase = true) || json.optBoolean("connected", false)
                        Result.success(
                            WhatsAppStateResult(
                                connected = open,
                                state = state,
                                detail = if (open) "Termux conectado ao WhatsApp e pronto!"
                                else "Termux ativo, aguardando pareamento (estado: $state)."
                            )
                        )
                    }
                }

                WhatsAppGatewayType.EVOLUTION -> {
                    val cleanInstance = instanceName.trim()
                    require(cleanInstance.isNotEmpty()) { "Informe o nome da instância." }
                    require(token.isNotBlank()) { "Informe a API Key da Evolution API." }
                    val encodedInstance = URLEncoder.encode(cleanInstance, "UTF-8")
                    val req = Request.Builder()
                        .url("$cleanUrl/instance/connectionState/$encodedInstance")
                        .addHeader("apikey", token.trim())
                        .get()
                        .build()

                    client.newCall(req).execute().use { resp ->
                        val bodyStr = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val hint = when (resp.code) {
                                401, 403 -> "API Key recusada (HTTP ${resp.code})."
                                404 -> "Instância \"$cleanInstance\" não encontrada (HTTP 404)."
                                else -> "Falha ao verificar status (HTTP ${resp.code})."
                            }
                            return@withContext Result.failure(IllegalStateException(hint))
                        }
                        val json = JSONObject(bodyStr.ifBlank { "{}" })
                        val state = json.optJSONObject("instance")?.optString("state").orEmpty()
                            .ifBlank { json.optString("state") }
                            .ifBlank { "unknown" }
                        val open = state.equals("open", ignoreCase = true)
                        Result.success(
                            WhatsAppStateResult(
                                connected = open,
                                state = state,
                                detail = if (open) "Conectado e pronto para enviar/receber!"
                                else "Servidor alcançado, mas WhatsApp está no estado \"$state\"."
                            )
                        )
                    }
                }

                WhatsAppGatewayType.META_CLOUD -> {
                    require(token.isNotBlank()) { "Informe o Access Token da Meta Cloud API." }
                    val pingReq = Request.Builder()
                        .url(cleanUrl)
                        .addHeader("Authorization", "Bearer ${token.trim()}")
                        .get()
                        .build()
                    client.newCall(pingReq).execute().use { resp ->
                        // Graph API /messages rejects GET with 400/405 when URL & token are reachable, 401 on bad token
                        if (resp.code == 401 || resp.code == 403) {
                            return@withContext Result.failure(
                                IllegalStateException("Token da Meta inválido ou expirado (HTTP ${resp.code}).")
                            )
                        }
                        if (resp.code >= 500) {
                            return@withContext Result.failure(
                                IllegalStateException("Meta Graph API indisponível (HTTP ${resp.code}).")
                            )
                        }
                        Result.success(
                            WhatsAppStateResult(
                                connected = true,
                                state = "open",
                                detail = "Endpoint Meta Cloud API acessível e autenticado."
                            )
                        )
                    }
                }

                WhatsAppGatewayType.GENERIC_WEBHOOK -> {
                    val payload = JSONObject().apply {
                        put("type", "ping")
                        put("source", "zapflow_ai")
                    }
                    val builder = Request.Builder()
                        .url(cleanUrl)
                        .addHeader("Content-Type", "application/json")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    if (token.isNotBlank()) {
                        builder.addHeader("Authorization", "Bearer ${token.trim()}")
                    }
                    client.newCall(builder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            return@withContext Result.failure(
                                IllegalStateException("Webhook respondeu HTTP ${resp.code}. Verifique a URL e o token.")
                            )
                        }
                        Result.success(
                            WhatsAppStateResult(
                                connected = true,
                                state = "open",
                                detail = "Webhook respondeu OK (HTTP ${resp.code})."
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Dispatches an outbound WhatsApp message using the selected real gateway format.
     */
    suspend fun dispatchOutboundMessage(
        gatewayType: WhatsAppGatewayType,
        bridgeUrl: String,
        instanceName: String,
        bridgeToken: String,
        recipientPhone: String,
        messageBody: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val trimmedUrl = bridgeUrl.trim()
        if (trimmedUrl.isEmpty()) {
            return@withContext Result.success(false)
        }
        try {
            val cleanUrl = validateGatewayUrl(trimmedUrl, gatewayType)
            val digits = normalizePhoneDigits(recipientPhone)
            require(digits.length >= 8) { "Número do destinatário inválido." }

            val request: Request = when (gatewayType) {
                WhatsAppGatewayType.TERMUX_LOCAL -> {
                    val payload = JSONObject().apply {
                        put("to", digits)
                        put("message", messageBody)
                    }
                    val builder = Request.Builder()
                        .url("$cleanUrl/send")
                        .addHeader("Content-Type", "application/json")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    if (bridgeToken.isNotBlank()) {
                        builder.addHeader("Authorization", "Bearer ${bridgeToken.trim()}")
                    }
                    builder.build()
                }

                WhatsAppGatewayType.EVOLUTION -> {
                    val cleanInstance = instanceName.trim()
                    require(cleanInstance.isNotEmpty()) { "Nome da instância Evolution ausente." }
                    require(bridgeToken.isNotBlank()) { "API Key Evolution ausente." }
                    val encodedInstance = URLEncoder.encode(cleanInstance, "UTF-8")
                    val payload = JSONObject().apply {
                        put("number", digits)
                        put("text", messageBody)
                    }
                    Request.Builder()
                        .url("$cleanUrl/message/sendText/$encodedInstance")
                        .addHeader("apikey", bridgeToken.trim())
                        .addHeader("Content-Type", "application/json")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                }

                WhatsAppGatewayType.META_CLOUD -> {
                    require(bridgeToken.isNotBlank()) { "Access Token da Meta ausente." }
                    val payload = JSONObject().apply {
                        put("messaging_product", "whatsapp")
                        put("to", digits)
                        put("type", "text")
                        put("text", JSONObject().put("body", messageBody))
                    }
                    Request.Builder()
                        .url(cleanUrl)
                        .addHeader("Authorization", "Bearer ${bridgeToken.trim()}")
                        .addHeader("Content-Type", "application/json")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                }

                WhatsAppGatewayType.GENERIC_WEBHOOK -> {
                    val payload = JSONObject().apply {
                        put("to", recipientPhone)
                        put("message", messageBody)
                        put("source", "zapflow_ai")
                    }
                    val reqBuilder = Request.Builder()
                        .url(cleanUrl)
                        .addHeader("Content-Type", "application/json")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    if (bridgeToken.isNotBlank()) {
                        reqBuilder.addHeader("Authorization", "Bearer ${bridgeToken.trim()}")
                    }
                    reqBuilder.build()
                }
            }

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty().take(160)
                    return@withContext Result.failure(
                        IllegalStateException("Gateway retornou HTTP ${resp.code}: $errText")
                    )
                }
            }
            Result.success(true)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
