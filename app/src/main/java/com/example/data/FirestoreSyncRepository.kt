package com.example.data

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class SyncedWorkflowDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = "",
    val promptTemplate: String = "",
    val stepsJson: String = "[]",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SyncedTextNowLogDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val activityType: String = "CHECK_IN",
    val pointsEarned: Long = 0L,
    val note: String? = null,
    val loggedDay: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SyncedMissionDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val prompt: String = "",
    val planTitle: String = "",
    val sourceLabel: String = "",
    val stepsJson: String = "[]",
    val latencyMs: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

class FirestoreSyncRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In required before accessing Cloud Sync.")
    }

    private fun sanitizeDocId(rawId: String): String {
        return rawId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { "doc_item" }
    }

    fun observeWorkflows(uid: String): Flow<List<SyncedWorkflowDoc>> = flow {
        if (uid.isBlank() || auth.currentUser?.uid != uid) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/workflows"
        emitAll(
            db.collection("users").document(uid).collection("workflows")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SyncedWorkflowDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeTextNowLogs(uid: String): Flow<List<SyncedTextNowLogDoc>> = flow {
        if (uid.isBlank() || auth.currentUser?.uid != uid) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/textnowLogs"
        emitAll(
            db.collection("users").document(uid).collection("textnowLogs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SyncedTextNowLogDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertWorkflow(workflow: SavedWorkflowEntity): Result<Unit> {
        val docId = sanitizeDocId(workflow.id)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/workflows/$docId"
        return try {
            val uid = requireUserId()
            val title = workflow.title.trim().take(120)
            val category = workflow.category.trim().take(40)
            val promptTemplate = workflow.promptTemplate.trim().take(2000)
            val stepsJson = workflow.stepsJson.take(32000)
            require(title.isNotEmpty() && category.isNotEmpty() && promptTemplate.isNotEmpty() && stepsJson.length >= 2) {
                "Invalid workflow payload bounds."
            }
            val docRef = db.collection("users").document(uid).collection("workflows").document(docId)
            path = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "title" to title,
                        "category" to category,
                        "promptTemplate" to promptTemplate,
                        "stepsJson" to stepsJson,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "title" to title,
                        "category" to category,
                        "promptTemplate" to promptTemplate,
                        "stepsJson" to stepsJson,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWorkflow(workflowId: String): Result<Unit> {
        val docId = sanitizeDocId(workflowId)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/workflows/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("workflows").document(docId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertTextNowLog(log: TextNowPointLogEntity): Result<Unit> {
        val docId = sanitizeDocId(log.id)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/textnowLogs/$docId"
        return try {
            val uid = requireUserId()
            val points = log.pointsEarned.coerceIn(1, 100000)
            val note = log.note.trim().take(240).ifEmpty { null }
            require(log.loggedDay.matches(Regex("^\\d{4}-\\d{2}-\\d{2}$"))) {
                "Invalid loggedDay format."
            }
            val docRef = db.collection("users").document(uid).collection("textnowLogs").document(docId)
            path = docRef.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "activityType" to log.activityType,
                "pointsEarned" to points,
                "note" to note,
                "loggedDay" to log.loggedDay,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun uploadMission(mission: MissionHistoryEntity): Result<Unit> {
        val docId = sanitizeDocId(mission.id)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/missions/$docId"
        return try {
            val uid = requireUserId()
            val prompt = mission.prompt.trim().take(2000)
            val planTitle = mission.planTitle.trim().take(140)
            val sourceLabel = mission.sourceLabel.trim().take(60)
            val stepsJson = mission.stepsJson.take(32000)
            val latencyMs = mission.latencyMs.coerceIn(0L, 600000L)
            require(prompt.isNotEmpty() && planTitle.isNotEmpty() && stepsJson.length >= 2) {
                "Invalid mission bounds."
            }
            val docRef = db.collection("users").document(uid).collection("missions").document(docId)
            path = docRef.path
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "prompt" to prompt,
                    "planTitle" to planTitle,
                    "sourceLabel" to sourceLabel,
                    "stepsJson" to stepsJson,
                    "latencyMs" to latencyMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
