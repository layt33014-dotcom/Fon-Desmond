package com.example.data.remote

import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.FirestoreVideoProject
import com.example.model.VideoClipRecord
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

class FirestoreVideoRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserVideos(userId: String): Flow<List<FirestoreVideoProject>> = flow {
        val signedInUid = requireUserId()
        check(signedInUid == userId) { "Signed-in user mismatch; refusing cross-user query." }
        val path = "users/$userId/videos"
        emitAll(
            db.collection("users")
                .document(userId)
                .collection("videos")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FirestoreVideoProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveVideoProject(clip: VideoClipRecord): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/videos/${clip.id}"
        return try {
            val uid = requireUserId()
            require(clip.id.isNotBlank() && clip.id.length <= 128) { "Invalid video ID" }
            val safePrompt = clip.prompt.trim().take(500).ifBlank { "AI Video" }
            val safeTitle = clip.title.trim().take(120).ifBlank { "AI Clip" }
            val safeNarration = clip.narrationScript.trim().take(2000).ifBlank { safePrompt }
            val sceneCount = clip.storyboard.scenes.size.coerceIn(1, 10).toLong()
            val durationSeconds = clip.duration.seconds.toLong()

            val docRef = db.collection("users").document(uid)
                .collection("videos").document(clip.id)
            docPath = docRef.path

            val payload = mapOf(
                "userId" to uid,
                "prompt" to safePrompt,
                "title" to safeTitle,
                "style" to clip.style.name,
                "durationSeconds" to durationSeconds,
                "aspectRatio" to clip.aspectRatio.name,
                "narrationScript" to safeNarration,
                "sceneCount" to sceneCount,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun renameVideoProject(userId: String, videoId: String, newTitle: String): Result<Unit> {
        var docPath = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val safeTitle = newTitle.trim().take(120)
            require(safeTitle.isNotEmpty()) { "Title cannot be empty" }
            val docRef = db.collection("users").document(uid)
                .collection("videos").document(videoId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "title" to safeTitle,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVideoProject(userId: String, videoId: String): Result<Unit> {
        var docPath = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
            val docRef = db.collection("users").document(uid)
                .collection("videos").document(videoId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
