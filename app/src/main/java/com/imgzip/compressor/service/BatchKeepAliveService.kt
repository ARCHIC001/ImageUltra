package com.imgzip.compressor.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.imgzip.compressor.MainActivity
import com.imgzip.compressor.R
import com.imgzip.compressor.data.BatchWorkRunner

/**
 * 批量任务后台保活前台服务：
 * 切到桌面或息屏期间，借助 ForegroundService + PARTIAL_WAKE_LOCK 确保持续执行压缩与时间还原；
 * 若用户从最近任务划掉应用（onTaskRemoved），立即清理任务并停止服务。
 */
class BatchKeepAliveService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        acquireWakeLock()
        promoteForeground("ImageUltra 后台处理中", "切到桌面或息屏仍可持续工作", 0, 0)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCleanly()
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "ImageUltra 正在后台处理"
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: "正在处理中，切到桌面或息屏可继续运行"
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
        val max = intent?.getIntExtra(EXTRA_MAX, 0) ?: 0
        acquireWakeLock()
        promoteForeground(title, text, progress, max)
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        BatchWorkRunner.cancelAll()
        stopCleanly()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun promoteForeground(title: String, text: String, progress: Int, max: Int) {
        val notif = buildNotification(title, text, progress, max)
        val type = if (Build.VERSION.SDK_INT >= 29) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIF_ID, notif, type)
        }
    }

    private fun stopCleanly() {
        releaseWakeLock()
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    private fun acquireWakeLock() {
        val wl = wakeLock ?: run {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ImageUltra::BatchKeepAlive").apply {
                setReferenceCounted(false)
            }.also { wakeLock = it }
        }
        if (!wl.isHeld) {
            // 安全超时 60 分钟，防止极端异常下永久持锁；正常结束在 onDestroy/stopCleanly 主动释放
            runCatching { wl.acquire(60L * 60L * 1000L) }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "后台压缩与时间校准",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "用于在切到桌面或息屏时保持批量图片处理持续运行"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(title: String, text: String, progress: Int, max: Int): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 0, launchIntent, piFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pendingIntent)
            .apply {
                if (max > 0) {
                    setProgress(max, progress.coerceIn(0, max), false)
                } else {
                    setProgress(0, 0, true)
                }
            }
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "imgzip_batch_keepalive"
        private const val NOTIF_ID = 1001
        private const val ACTION_START_OR_UPDATE = "com.imgzip.compressor.action.KEEPALIVE_UPDATE"
        private const val ACTION_STOP = "com.imgzip.compressor.action.KEEPALIVE_STOP"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_MAX = "extra_max"

        fun startOrUpdate(ctx: Context, title: String, text: String, progress: Int = 0, max: Int = 0) {
            val appCtx = ctx.applicationContext
            val intent = Intent(appCtx, BatchKeepAliveService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
                putExtra(EXTRA_PROGRESS, progress)
                putExtra(EXTRA_MAX, max)
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }

        fun stop(ctx: Context) {
            val appCtx = ctx.applicationContext
            val intent = Intent(appCtx, BatchKeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                appCtx.stopService(intent)
            }
        }
    }
}
