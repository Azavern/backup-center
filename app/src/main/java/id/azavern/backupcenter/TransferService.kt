package id.azavern.backupcenter

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class TransferService : Service() {
    private val transfers get() = (application as BackupApp).transfers
    private val notifications by lazy { requireNotNull(getSystemService(NotificationManager::class.java)) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null
    private var current: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.action.orEmpty()
        val progress = transfers.pending(id)
        val control = intent?.getStringExtra(CONTROL)
        if (progress == null || control != null) {
            if (progress != null) when (control) {
                CANCEL -> transfers.cancel()
                PAUSE -> transfers.setPaused(true)
                RESUME -> transfers.setPaused(false)
            }
            if (current == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (current == id) return START_NOT_STICKY
        current = id
        observer?.cancel()
        try {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.transfer_channel), NotificationManager.IMPORTANCE_LOW)
            )
            startForeground(NOTIFICATION_ID, notification(id, progress), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: RuntimeException) {
            transfers.interrupt(id, R.string.transfer_launch)
            stopSelf()
            return START_NOT_STICKY
        }
        transfers.ready(id)
        observer = scope.launch {
            var lastUpdate = 0L
            var waiting = false
            var pause = PauseState.ACTIVE
            transfers.state.collect { next ->
                if (next == null || next.job.status != "running" || transfers.pending(id) == null) {
                    current = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    cancel()
                } else {
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUpdate >= UPDATE_INTERVAL || waiting != next.waiting || pause != next.pause) {
                        lastUpdate = now
                        waiting = next.waiting
                        pause = next.pause
                        updateNotification(id, next)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun updateNotification(id: String, progress: Progress) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        try {
            notifications.notify(NOTIFICATION_ID, notification(id, progress))
        } catch (_: SecurityException) {
            // The user can revoke notifications while the transfer remains visible in the app.
        }
    }

    private fun notification(id: String, progress: Progress): Notification {
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun action(control: String, label: Int): Notification.Action {
            // Extras are not part of PendingIntent identity. Give each action its own code
            // and keep the session ID in the intent action to ignore stale notifications.
            val intent = Intent(this, TransferService::class.java).setAction(id).putExtra(CONTROL, control)
            return Notification.Action.Builder(
                null, getString(label), PendingIntent.getService(this, label, intent, PendingIntent.FLAG_IMMUTABLE)
            ).build()
        }
        val title = when (progress.job.kind) {
            "restore" -> R.string.transfer_restore
            "sync" -> R.string.transfer_sync
            "quarterly" -> R.string.transfer_quarterly
            else -> R.string.transfer_upload
        }
        val percent = if (progress.total > 0) {
            (progress.totalSent.toDouble() / progress.total * 100).toInt().coerceIn(0, 100)
        } else 0
        val text = when {
            progress.paused -> getString(checkNotNull(progress.statusOverride))
            progress.waiting -> getString(R.string.transfer_waiting)
            progress.file.isBlank() -> getString(R.string.transfer_preparing)
            progress.total <= 0 -> progress.file
            progress.totalSent >= progress.total -> getString(R.string.job_finishing)
            else -> getString(R.string.transfer_progress, progress.file, percent)
        }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(if (progress.job.kind == "restore") R.drawable.ic_restore else R.drawable.ic_upload)
            .setContentTitle(getString(title, progress.displayName))
            .setContentText(text)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setProgress(100, percent, !progress.paused && (progress.total <= 0 || progress.totalSent >= progress.total))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(action(if (progress.paused) RESUME else PAUSE, progress.pauseAction))
            .addAction(action(CANCEL, R.string.cancel))
            .build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        current?.let { transfers.interrupt(it, R.string.transfer_timeout) }
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        current?.let { transfers.interrupt(it, R.string.transfer_interrupted) }
        super.onDestroy()
    }

    private companion object {
        const val NOTIFICATION_ID = 1
        const val CHANNEL = "transfers"
        const val CONTROL = "control"
        const val PAUSE = "pause"
        const val RESUME = "resume"
        const val CANCEL = "cancel"
        const val UPDATE_INTERVAL = 500L
    }
}
