package com.ai.tinymodels.feature.imagegen

import android.content.Context
import com.ai.tinymodels.BuildConfig
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal fun configuredImageReportTransport(context: Context): ImageReportTransport =
    FirestoreImageReportTransport.get(context.applicationContext)

/**
 * No default Firebase app, Analytics, debug admission token, or startup authentication.
 * The named app keeps one anonymous account so the server can throttle submissions.
 */
private class FirestoreImageReportTransport(context: Context) : ImageReportTransport {
    private val app by lazy {
        FirebaseApp.initializeApp(context, FirebaseOptions.Builder()
            .setProjectId(BuildConfig.IMAGE_REPORT_FIREBASE_PROJECT_ID)
            .setApplicationId(BuildConfig.IMAGE_REPORT_FIREBASE_APP_ID)
            .setApiKey(BuildConfig.IMAGE_REPORT_FIREBASE_API_KEY)
            .build(), "TinyModelsImageReports").apply {
            setDataCollectionDefaultEnabled(false)
            // Auth and Firestore obtain App Check tokens automatically when needed.
            FirebaseAppCheck.getInstance(this).installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance(),
                false, // No unnecessary auto-refreshing App Check tokens.
            )
        }
    }
    private val firestore by lazy {
        FirebaseFirestore.getInstance(app).apply {
            // Pending entries need not survive process death. The report body is never persisted.
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        }
    }
    private val batchLock = Mutex()
    // Timeouts cannot cancel a Firestore Task; retries for the same UUID can await
    // the same pending write rather than submit a duplicate. Retain a bounded recent set.
    private val batches = linkedMapOf<UUID, Task<Void>>()

    override suspend fun submit(report: ImageContentReport): Boolean = try {
        withTimeoutOrNull(20_000) {
            val commitTask = batchLock.withLock {
                val previous = batches[report.id]
                if (previous != null && (!previous.isComplete || previous.isSuccessful)) {
                    previous
                } else {
                    val auth = FirebaseAuth.getInstance(app)
                    val user = auth.currentUser ?: auth.signInAnonymously().await().user
                    if (user?.isAnonymous != true) return@withTimeoutOrNull false
                    val batch = firestore.batch()
                    report.firestoreWrites(user.uid, FieldValue.serverTimestamp()).forEach { write ->
                        // Security Rules allow imageReports creates only. HTTP/app-level retries
                        // cannot overwrite a prior report or write the throttle row independently.
                        batch.set(firestore.collection(write.collection).document(write.documentId), write.fields)
                    }
                    batches.entries.removeAll { it.value.isComplete && it.key != report.id }
                    // Avoid unbounded client queues if offline; Security Rules provide real rate limits.
                    if (batches.size >= 4 && report.id !in batches) return@withTimeoutOrNull false
                    batch.commit().also { batches[report.id] = it }
                }
            }
            // WriteBatch.commit completes on backend acknowledgment. Do not read/succeed from a local snapshot.
            commitTask.await()
            true
        } == true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Auth, App Check, SDK/network failure, or rule denial: delivery was not confirmed.
        false
    }

    companion object {
        @Volatile private var instance: FirestoreImageReportTransport? = null
        fun get(context: Context): FirestoreImageReportTransport = instance ?: synchronized(this) {
            instance ?: FirestoreImageReportTransport(context).also { instance = it }
        }
    }
}
