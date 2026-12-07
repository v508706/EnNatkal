package com.bruce.ennatkal.stt

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.bruce.ennatkal.R
import com.bruce.ennatkal.ui.MainActivity

/** Keeps on-device transcription running with the screen off. Generic notification text. */
class TranscribeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Processing", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Shown while voice notes are converted to text on this phone"
                setShowBadge(false)
            }
        )
        val open = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Processing")
            .setContentText("Working on this phone, offline")
            .setContentIntent(open)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(this, ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(ID, n)
            }
        } catch (e: Exception) {
            com.bruce.ennatkal.CrashLog.record(this, e, "TranscribeService.startForeground")
        }
        if (!TranscriptionQueue.isBusy) stopSelf()
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "processing"
        private const val ID = 43
    }
}
