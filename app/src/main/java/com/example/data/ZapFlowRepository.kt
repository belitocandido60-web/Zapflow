package com.example.data

import android.content.Context
import com.example.R
import com.example.core.AgentSettings
import com.example.core.AnalystChatMessage
import com.example.core.ChatMessage
import com.example.core.Conversation
import com.example.core.KnowledgeEntry
import com.example.core.OWNER_ADMIN_EMAIL
import com.example.core.OperationType
import com.example.core.UserAccount
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreException
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ZapFlowRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Faça login com Google para acessar o ZapFlow AI.")

    fun isOwnerAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.isEmailVerified && user.email.equals(OWNER_ADMIN_EMAIL, ignoreCase = true)
    }

    // --- ACCOUNT & ADMIN ---

    suspend fun ensureUserAccount(phoneNumber: String = ""): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val path = "users/$uid"
        return try {
            val user = auth.currentUser!!
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeDisplayName = user.displayName?.trim()?.take(80)?.takeIf { it.isNotEmpty() }
                    ?: user.email?.substringBefore("@")?.take(80)?.takeIf { it.isNotEmpty() }
                    ?: "Usuário"
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "email" to (user.email.orEmpty().take(160)),
                    "displayName" to safeDisplayName,
                    "role" to "user",
                    "accountStatus" to "active",
                    "emailVerifiedFlag" to user.isEmailVerified,
                    "emailVerifiedNoticeSent" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (phoneNumber.isNotBlank()) {
                    payload["phoneNumber"] = phoneNumber.trim().take(32)
                }
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "emailVerifiedFlag" to user.isEmailVerified,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (phoneNumber.isNotBlank()) {
                    updates["phoneNumber"] = phoneNumber.trim().take(32)
                }
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureDefaultAgentSettings(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val docRef = db.collection("users").document(uid).collection("settings").document("agent")
        val path = docRef.path
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val defaults = AgentSettings(userId = uid)
                val payload = mapOf(
                    "userId" to uid,
                    "agentName" to defaults.agentName,
                    "businessName" to defaults.businessName,
                    "tone" to defaults.tone,
                    "language" to defaults.language,
                    "systemPrompt" to defaults.systemPrompt,
                    "greetingMessage" to defaults.greetingMessage,
                    "qualificationCriteria" to defaults.qualificationCriteria,
                    "fallbackMessage" to defaults.fallbackMessage,
                    "autoReplyActive" to defaults.autoReplyActive,
                    "whatsappNumber" to defaults.whatsappNumber,
                    "whatsappStatus" to defaults.whatsappStatus,
                    "whatsappConnectionMode" to defaults.whatsappConnectionMode,
                    "whatsappBridgeUrl" to defaults.whatsappBridgeUrl,
                    "whatsappPairingCode" to defaults.whatsappPairingCode,
                    "aiProvider" to defaults.aiProvider,
                    "aiModelName" to defaults.aiModelName,
                    "aiCustomEndpoint" to defaults.aiCustomEndpoint,
                    "aiApiKeyMask" to defaults.aiApiKeyMask,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeCurrentUserAccount(uid: String): Flow<UserAccount?> = flow {
        if (uid.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { it.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = error.unwrapFirestoreException()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateProfile(displayName: String, phoneNumber: String, verificationNotified: Boolean? = null): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val safeName = displayName.trim().take(80)
        if (safeName.isEmpty()) return Result.failure(IllegalArgumentException("Informe seu nome."))
        val path = "users/$uid"
        return try {
            val updates = mutableMapOf<String, Any>(
                "displayName" to safeName,
                "phoneNumber" to phoneNumber.trim().take(32),
                "emailVerifiedFlag" to (auth.currentUser?.isEmailVerified == true),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (verificationNotified != null) {
                updates["emailVerifiedNoticeSent"] = verificationNotified
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun checkAdminAccess(uid: String): Boolean {
        if (isOwnerAdmin()) return true
        if (uid.isBlank()) return false
        return try {
            db.collection("admins").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    fun observeAllUsersForAdmin(): Flow<List<UserAccount>> = flow {
        val uid = requireUserId()
        val path = "users"
        emitAll(
            db.collection("users")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = error.unwrapFirestoreException()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun setUserAccountStatus(targetUserId: String, restrict: Boolean, reason: String): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            requireUserId()
            require(targetUserId.isNotBlank()) { "Usuário inválido." }
            val updates = mapOf(
                "accountStatus" to if (restrict) "restricted" else "active",
                "restrictionReason" to if (restrict) reason.trim().take(300) else "",
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(targetUserId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- AGENT SETTINGS & WHATSAPP CONNECTION ---

    fun observeAgentSettings(uid: String): Flow<AgentSettings> = flow {
        if (uid.isBlank()) {
            emit(AgentSettings())
            return@flow
        }
        val path = "users/$uid/settings/agent"
        emitAll(
            db.collection("users").document(uid).collection("settings").document("agent")
                .snapshots()
                .map { snap ->
                    snap.toObject(AgentSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: AgentSettings(userId = uid)
                }
                .catch { error ->
                    val fsErr = error.unwrapFirestoreException()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updateAgentSettings(fields: Map<String, Any>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val docRef = db.collection("users").document(uid).collection("settings").document("agent")
        val path = docRef.path
        return try {
            val payload = fields.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- KNOWLEDGE BASE ---

    fun observeKnowledge(uid: String): Flow<List<KnowledgeEntry>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/knowledge"
        emitAll(
            db.collection("users").document(uid).collection("knowledge")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(KnowledgeEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = error.unwrapFirestoreException()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveKnowledgeEntry(entryId: String?, title: String, category: String, content: String, enabled: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val safeTitle = title.trim().take(120)
        val safeContent = content.trim().take(4000)
        if (safeTitle.isEmpty() || safeContent.isEmpty()) {
            return Result.failure(IllegalArgumentException("Preencha o título e o conteúdo."))
        }
        val col = db.collection("users").document(uid).collection("knowledge")
        val docRef = if (entryId.isNullOrBlank()) col.document() else col.document(entryId)
        val path = docRef.path
        return try {
            if (entryId.isNullOrBlank()) {
                val payload = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "category" to category,
                    "content" to safeContent,
                    "enabled" to enabled,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "title" to safeTitle,
                    "category" to category,
                    "content" to safeContent,
                    "enabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (entryId.isNullOrBlank()) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleKnowledgeEntry(entryId: String, enabled: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val docRef = db.collection("users").document(uid).collection("knowledge").document(entryId)
        return try {
            docRef.update(mapOf("enabled" to enabled, "updatedAt" to FieldValue.serverTimestamp())).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteKnowledgeEntry(entryId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val docRef = db.collection("users").document(uid).collection("knowledge").document(entryId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    // --- CONVERSATIONS & REAL-TIME MESSAGES ---

    fun observeConversations(uid: String): Flow<List<Conversation>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/conversations"
        emitAll(
            db.collection("users").document(uid).collection("conversations")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = error.unwrapFirestoreException()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(uid: String, conversationId: String): Flow<List<ChatMessage>> = flow {
        if (uid.isBlank() || conversationId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/conversations/$conversationId/messages"
        emitAll(
            db.collection("users").document(uid)
                .collection("conversations").document(conversationId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = error.unwrapFirestoreException()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createConversation(contactName: String, contactPhone: String, initialMessage: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val safeName = contactName.trim().take(80)
        val safePhone = contactPhone.trim().take(32)
        val safeMsg = initialMessage.trim().take(4000)
        if (safeName.isEmpty() || safePhone.length < 3) {
            return Result.failure(IllegalArgumentException("Informe nome e telefone do contato."))
        }
        val convRef = db.collection("users").document(uid).collection("conversations").document()
        return try {
            val payload = mapOf(
                "userId" to uid,
                "contactName" to safeName,
                "contactPhone" to safePhone,
                "lastMessage" to safeMsg.take(1000),
                "leadStatus" to "new",
                "leadScore" to 10L,
                "leadSummary" to "",
                "aiAutoReply" to true,
                "unreadCount" to if (safeMsg.isNotEmpty()) 1L else 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            convRef.set(payload).await()
            if (safeMsg.isNotEmpty()) {
                convRef.collection("messages").document().set(
                    mapOf(
                        "userId" to uid,
                        "conversationId" to convRef.id,
                        "sender" to "contact",
                        "body" to safeMsg,
                        "deliveryStatus" to "delivered",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(convRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, convRef.path)
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        conversationId: String,
        sender: String,
        body: String,
        deliveryStatus: String = "sent"
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val safeBody = body.trim().take(4000)
        if (safeBody.isEmpty()) return Result.failure(IllegalArgumentException("Mensagem vazia."))
        val convRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
        val msgRef = convRef.collection("messages").document()
        return try {
            val batch = db.batch()
            batch.set(
                msgRef,
                mapOf(
                    "userId" to uid,
                    "conversationId" to conversationId,
                    "sender" to sender,
                    "body" to safeBody,
                    "deliveryStatus" to deliveryStatus,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                convRef,
                mapOf(
                    "lastMessage" to safeBody.take(1000),
                    "unreadCount" to if (sender == "contact") FieldValue.increment(1L) else 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateConversationLead(
        conversationId: String,
        leadStatus: String? = null,
        leadScore: Long? = null,
        leadSummary: String? = null,
        aiAutoReply: Boolean? = null,
        unreadCount: Long? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val docRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
        return try {
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (leadStatus != null) updates["leadStatus"] = leadStatus
            if (leadScore != null) updates["leadScore"] = leadScore.coerceIn(0L, 100L)
            if (leadSummary != null) updates["leadSummary"] = leadSummary.take(1000)
            if (aiAutoReply != null) updates["aiAutoReply"] = aiAutoReply
            if (unreadCount != null) updates["unreadCount"] = unreadCount.coerceAtLeast(0L)
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val docRef = db.collection("users").document(uid).collection("conversations").document(conversationId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    // --- AI LEAD ANALYST CHAT ---

    fun observeAnalystChat(uid: String): Flow<List<AnalystChatMessage>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/analystChats"
        emitAll(
            db.collection("users").document(uid).collection("analystChats")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap -> snap.toObjects(AnalystChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = error.unwrapFirestoreException()
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun addAnalystMessage(role: String, content: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val safeContent = content.trim().take(6000)
        if (safeContent.isEmpty()) return Result.failure(IllegalArgumentException("Mensagem vazia."))
        val docRef = db.collection("users").document(uid).collection("analystChats").document()
        return try {
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "role" to role,
                    "content" to safeContent,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun clearAnalystChat(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Não autenticado"))
        val col = db.collection("users").document(uid).collection("analystChats")
        return try {
            val docs = col.get().await().documents
            val batch = db.batch()
            docs.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, col.path)
            Result.failure(e)
        }
    }
}
