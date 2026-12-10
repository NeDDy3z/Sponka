package com.neddy.nnotes.platform

import android.os.Build
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.neddy.nnotes.R
import com.neddy.nnotes.core.util.DocumentKind
import com.neddy.nnotes.res.*

/**
 * Keeps the process alive while [PdfExports] works, which Android only does for an app that is
 * off screen when a foreground service runs, and that service must show itself: the Saving PDF
 * notification. The work is [PdfExports]'s; this holds the process and nothing else.
 */
class PdfExportService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PdfExports.init(this)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        // Once asked to start in the foreground it has to, even when there turns out to be nothing left to do.
        val shown = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, PdfExportKeepAlive.notification(this), type) }.isSuccess
        if (shown) PdfExportKeepAlive.attached(this) else finish()
        return START_NOT_STICKY
    }

    /** Android's daily allowance for this kind of service has run out: whatever is left waits for the next launch. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        finish()
    }

    override fun onDestroy() {
        PdfExportKeepAlive.detached(this)
        super.onDestroy()
    }

    internal fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

}

private const val NOTIFICATION_ID = 42
private const val CHANNEL = "pdf_export"

internal actual object PdfExportKeepAlive {
    @Volatile private var service: PdfExportService? = null
    @Volatile private var starting = false

    actual fun start(context: PlatformContext) {
        if (service != null || starting) return
        starting = true
        // Refused once the app has been off screen for a few seconds. The work goes on without it then.
        runCatching { ContextCompat.startForegroundService(context, Intent(context, PdfExportService::class.java)) }
            .onFailure { starting = false }
    }

    actual fun refresh(context: PlatformContext) {
        service?.let { s -> runCatching { context.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(s)) } }
    }

    actual fun idle() {
        service?.finish()
    }

    fun attached(s: PdfExportService) {
        service = s
        starting = false
        if (PdfExports.idle) s.finish()
    }

    fun detached(s: PdfExportService) {
        if (service === s) service = null
        starting = false
    }

    fun notification(context: Context): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, str(Res.string.pdf_export_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val name = PdfExports.currentName
        val fraction = PdfExports.currentFraction
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_pdf)
            .setContentTitle(str(Res.string.pdf_export_saving))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(open)
        if (name != null) b.setContentText(DocumentKind.stripSuffix(name))
        if (fraction != null) b.setProgress(1000, (fraction * 1000).toInt(), false) else b.setProgress(0, 0, true)
        return b.build()
    }
}
