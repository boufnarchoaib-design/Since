package com.since.timetracker.backup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.since.timetracker.MainActivity
import com.since.timetracker.R
import com.since.timetracker.data.DateMath
import com.since.timetracker.data.MomentRepository
import com.since.timetracker.data.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

data class BackupStatus(val enabled: Boolean = false, val lastSuccess: Long = 0L, val failed: Boolean = false)

enum class BackupResult { SAVED, NOTHING_TO_SAVE, FAILED }

/** Saves a backup file once a week to a folder the user chose, and keeps the newest few. */
object AutoBackup {
    private const val WORK_NAME = "weekly-backup"
    private const val PREFS = "since_backup"
    private const val KEY_FOLDER = "folder"
    private const val KEY_FILES = "files"
    private const val KEY_LAST = "last"
    private const val KEY_FAILED = "failed"
    private const val CHANNEL_ID = "since_backup"
    private const val NOTIFICATION_ID = 99_995
    const val KEEP = 4

    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun status(context: Context): BackupStatus = prefs(context).let {
        BackupStatus(it.contains(KEY_FOLDER), it.getLong(KEY_LAST, 0L), it.getBoolean(KEY_FAILED, false))
    }

    /** Starts weekly backups into [folder]. Throws SecurityException if access can't be kept. */
    fun enable(context: Context, folder: Uri) {
        context.contentResolver.takePersistableUriPermission(folder, ACCESS)
        val previous = prefs(context).getString(KEY_FOLDER, null)
        val edit = prefs(context).edit().putString(KEY_FOLDER, folder.toString())
        // Files in the old folder are out of reach once its access is given back, so forget them
        if (previous != folder.toString()) edit.remove(KEY_FILES)
        edit.apply()
        if (previous != null && previous != folder.toString()) release(context, previous)
        schedule(context)
    }

    /** Stops the weekly backups. Files already saved stay where they are. */
    fun disable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        val folder = prefs(context).getString(KEY_FOLDER, null)
        prefs(context).edit().clear().apply()
        if (folder != null) release(context, folder)
    }

    private fun release(context: Context, folder: String) {
        try {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(folder), ACCESS)
        } catch (_: SecurityException) {
            // Access was already gone
        }
    }

    private fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<BackupWorker>(7, TimeUnit.DAYS)
            .setInitialDelay(7, TimeUnit.DAYS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Call off the main thread. */
    @Synchronized
    fun run(context: Context): BackupResult {
        val prefs = prefs(context)
        val folder = prefs.getString(KEY_FOLDER, null)?.let(Uri::parse) ?: return BackupResult.FAILED
        val repo = MomentRepository(context)
        val moments = repo.loadMoments()
        // An empty or damaged list must never push good backups out
        if (moments.isEmpty() || repo.lastLoadIncomplete) return BackupResult.NOTHING_TO_SAVE

        val resolver = context.contentResolver
        var created: Uri? = null
        try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
            val name = "since-backup-${DateMath.today().toIso()}.json"
            created = DocumentsContract.createDocument(resolver, parent, "application/json", name)
                ?: throw IOException("Could not create the file")
            val out = resolver.openOutputStream(created, "wt") ?: throw IOException("Could not open the file")
            out.use { it.write(repo.exportJson(moments).toByteArray()) }
        } catch (e: Exception) {
            // Storage apps throw many kinds of exceptions when a folder is gone or full
            Log.w("SinceBackup", "Backup failed", e)
            created?.let { delete(context, it) }
            prefs.edit().putBoolean(KEY_FAILED, true).apply()
            return BackupResult.FAILED
        }

        // Only files made here are ever removed, never others in the folder
        val files = prefs.getString(KEY_FILES, null).orEmpty().lines().filter { it.isNotEmpty() } + created.toString()
        files.dropLast(KEEP).forEach { delete(context, Uri.parse(it)) }
        prefs.edit()
            .putString(KEY_FILES, files.takeLast(KEEP).joinToString("\n"))
            .putLong(KEY_LAST, System.currentTimeMillis())
            .putBoolean(KEY_FAILED, false)
            .apply()
        return BackupResult.SAVED
    }

    private fun delete(context: Context, file: Uri) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, file)
        } catch (e: Exception) {
            Log.w("SinceBackup", "Could not remove an old backup", e)
        }
    }

    fun notifyFailed(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, tr("Backups"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = tr("The weekly backup could not be saved. Choose the folder again in Settings.")
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_since)
            .setContentTitle(tr("Backup failed"))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (AutoBackup.run(applicationContext) != BackupResult.FAILED) return@withContext Result.success()
        if (runAttemptCount < 3) return@withContext Result.retry()
        AutoBackup.notifyFailed(applicationContext)
        Result.success()
    }
}
