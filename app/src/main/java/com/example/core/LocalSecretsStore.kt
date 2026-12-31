package com.example.core

import android.content.Context

enum class WhatsAppGatewayType(val id: String, val label: String) {
    TERMUX_LOCAL("termux", "Termux Local"),
    EVOLUTION("evolution", "Evolution API"),
    META_CLOUD("meta_cloud", "Meta Cloud API"),
    GENERIC_WEBHOOK("webhook", "Webhook HTTPS");

    companion object {
        fun fromId(id: String?): WhatsAppGatewayType =
            entries.firstOrNull { it.id == id } ?: TERMUX_LOCAL
    }
}

/**
 * Stores user-entered external API credentials and gateway configuration exclusively
 * on-device in private app storage. Raw API keys/tokens are never persisted to Firestore or logs.
 */
class LocalSecretsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveExternalAiKey(uid: String, rawKey: String) {
        if (uid.isBlank()) return
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(aiKeyPref(uid)).apply()
        } else {
            prefs.edit().putString(aiKeyPref(uid), trimmed).apply()
        }
    }

    fun getExternalAiKey(uid: String): String =
        if (uid.isBlank()) "" else prefs.getString(aiKeyPref(uid), "").orEmpty()

    fun saveBridgeToken(uid: String, rawToken: String) {
        if (uid.isBlank()) return
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(bridgeTokenPref(uid)).apply()
        } else {
            prefs.edit().putString(bridgeTokenPref(uid), trimmed).apply()
        }
    }

    fun getBridgeToken(uid: String): String =
        if (uid.isBlank()) "" else prefs.getString(bridgeTokenPref(uid), "").orEmpty()

    fun saveGatewayType(uid: String, type: WhatsAppGatewayType) {
        if (uid.isBlank()) return
        prefs.edit().putString(gatewayTypePref(uid), type.id).apply()
    }

    fun getGatewayType(uid: String): WhatsAppGatewayType =
        if (uid.isBlank()) WhatsAppGatewayType.EVOLUTION
        else WhatsAppGatewayType.fromId(prefs.getString(gatewayTypePref(uid), WhatsAppGatewayType.EVOLUTION.id))

    fun saveInstanceName(uid: String, name: String) {
        if (uid.isBlank()) return
        val trimmed = name.trim().take(80)
        if (trimmed.isEmpty()) {
            prefs.edit().remove(instanceNamePref(uid)).apply()
        } else {
            prefs.edit().putString(instanceNamePref(uid), trimmed).apply()
        }
    }

    fun getInstanceName(uid: String): String =
        if (uid.isBlank()) "" else prefs.getString(instanceNamePref(uid), "").orEmpty()

    private fun aiKeyPref(uid: String) = "ext_ai_key_$uid"
    private fun bridgeTokenPref(uid: String) = "wa_bridge_token_$uid"
    private fun gatewayTypePref(uid: String) = "wa_gateway_type_$uid"
    private fun instanceNamePref(uid: String) = "wa_instance_name_$uid"

    companion object {
        private const val PREFS_NAME = "zapflow_local_credentials"
    }
}
