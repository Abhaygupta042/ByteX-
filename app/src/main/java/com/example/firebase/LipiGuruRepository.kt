package com.example.firebase

import android.content.Context
import com.example.R
import com.example.data.AnalyzedBlock
import com.example.data.ErrorEventDoc
import com.example.data.FlywheelSampleDoc
import com.example.data.NotebookAnalysisResult
import com.example.data.NotebookScanDoc
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LipiGuruRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeScans(userId: String): Flow<List<NotebookScanDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/scans"
        emitAll(
            db.collection("users").document(uid).collection("scans")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        NotebookScanDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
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

    fun observeErrorEvents(userId: String): Flow<List<ErrorEventDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/error_events"
        emitAll(
            db.collection("users").document(uid).collection("error_events")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ErrorEventDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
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

    fun observeFlywheelSamples(userId: String): Flow<List<FlywheelSampleDoc>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/flywheel_samples"
        emitAll(
            db.collection("users").document(uid).collection("flywheel_samples")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FlywheelSampleDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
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

    suspend fun saveScanWithErrors(
        userId: String,
        result: NotebookAnalysisResult
    ): Result<String> {
        var currentPath = "users/$userId/scans"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }

            val safeStudent = result.studentName.trim().ifBlank { "Student" }.take(80)
            val safeSubject = result.subject.trim().ifBlank { "General" }.take(50)
            val safeLang = result.language.displayName
            val safeSummary = result.overallSummaryVernacular.trim().take(1500)

            val scanRef = db.collection("users").document(uid).collection("scans").document()
            currentPath = scanRef.path
            val scanId = scanRef.id

            val batch = db.batch()
            val scanPayload = mapOf(
                "userId" to uid,
                "studentName" to safeStudent,
                "subject" to safeSubject,
                "language" to safeLang,
                "overallSummary" to safeSummary,
                "redCount" to result.redCount.coerceIn(0, 500),
                "yellowCount" to result.yellowCount.coerceIn(0, 500),
                "greenCount" to result.greenCount.coerceIn(0, 500),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(scanRef, scanPayload)

            val redBlocks = result.blocks.filter { it.category.isRedMistake }
            for (block in redBlocks) {
                val errRef = db.collection("users").document(uid).collection("error_events").document()
                val errPayload = mapOf(
                    "userId" to uid,
                    "scanId" to scanId,
                    "studentName" to safeStudent,
                    "subject" to safeSubject,
                    "category" to block.category.wireValue,
                    "rawText" to block.activeText.trim().ifBlank { "Unreadable span" }.take(300),
                    "vernacularFeedback" to block.vernacularFeedback.trim()
                        .ifBlank { "Check this step carefully." }
                        .take(1000),
                    "language" to safeLang,
                    "resolved" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(errRef, errPayload)
            }

            batch.commit().await()
            Result.success(scanId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, currentPath)
            Result.failure(e)
        }
    }

    suspend fun updateScanCounts(
        userId: String,
        scanId: String,
        redCount: Int,
        yellowCount: Int,
        greenCount: Int
    ): Result<Unit> {
        val path = "users/$userId/scans/$scanId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed." }
            require(scanId.isNotBlank()) { "Scan ID required" }

            db.collection("users").document(uid)
                .collection("scans").document(scanId)
                .update(
                    mapOf(
                        "redCount" to redCount.coerceIn(0, 500),
                        "yellowCount" to yellowCount.coerceIn(0, 500),
                        "greenCount" to greenCount.coerceIn(0, 500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveFlywheelSample(
        userId: String,
        studentName: String,
        subject: String,
        block: AnalyzedBlock,
        confirmedLabel: String,
        language: String,
        verificationMethod: String,
        cropBase64: String?
    ): Result<String> {
        var path = "users/$userId/flywheel_samples"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed." }

            val safeLabel = confirmedLabel.trim().take(300)
            require(safeLabel.isNotBlank()) { "Confirmed label cannot be blank." }
            val safeOriginal = block.rawText.trim().ifBlank { safeLabel }.take(300)
            val safeStudent = studentName.trim().ifBlank { "Student" }.take(80)
            val safeSubject = subject.trim().ifBlank { "General" }.take(50)
            val safeMethod = when (verificationMethod) {
                "tap_chip", "custom_edit", "voice_confirm" -> verificationMethod
                else -> "tap_chip"
            }
            val safeCrop = cropBase64?.takeIf { it.isNotBlank() && it.length <= 65_000 }

            val docRef = db.collection("users").document(uid)
                .collection("flywheel_samples").document()
            path = docRef.path

            val rawMap = mutableMapOf<String, Any?>(
                "userId" to uid,
                "studentName" to safeStudent,
                "subject" to safeSubject,
                "originalOcrText" to safeOriginal,
                "confirmedLabel" to safeLabel,
                "language" to language,
                "verificationMethod" to safeMethod,
                "confidenceBefore" to block.confidence.coerceIn(0.0, 1.0),
                "cropBase64" to safeCrop,
                "createdAt" to FieldValue.serverTimestamp()
            )
            @Suppress("UNCHECKED_CAST")
            val payload = rawMap.filterValues { it != null } as Map<String, Any>

            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleErrorResolved(
        userId: String,
        eventId: String,
        resolved: Boolean
    ): Result<Unit> {
        val path = "users/$userId/error_events/$eventId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed." }
            require(eventId.isNotBlank()) { "Error event ID required." }

            db.collection("users").document(uid)
                .collection("error_events").document(eventId)
                .update(
                    mapOf(
                        "resolved" to resolved,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
