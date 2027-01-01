package com.tdm.android.miner

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.tdm.android.MainActivity
import com.tdm.android.R
import com.tdm.android.data.AuthStorage
import com.tdm.android.data.MinerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MinerForegroundService : Service() {

    private data class StatusNotifSnapshot(
        val title: String,
        val text: String,
        val progress: Int,
        val maxProgress: Int
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateObserveJob: Job? = null
    private var wakeLockJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastNotifiedClaimSeq: Long = 0L
    private var lastNotifSnapshot: StatusNotifSnapshot? = null
    private var notifiedAuthExpired: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        lastNotifiedClaimSeq = MinerRepository.state.value.lastClaimedSeq
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            MinerRepository.pauseMiningByUser()
            releaseWakeLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        notifiedAuthExpired = false
        val initialSnapshot = createSnapshot(MinerRepository.state.value)
        lastNotifSnapshot = initialSnapshot
        val initialNotif = buildStatusNotification(initialSnapshot)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, initialNotif, fgType)
        acquireWakeLocks()

        val session = AuthStorage(this).getSavedSession()
        if (session == null) {
            MinerRepository.addLog("Не найдена сессия для фонового запуска.")
            releaseWakeLocks()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        MinerRepository.startMining(applicationContext, session)

        if (stateObserveJob == null) {
            stateObserveJob = serviceScope.launch {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                MinerRepository.state.collect { uiState ->
                    val snapshot = createSnapshot(uiState)
                    if (snapshot != lastNotifSnapshot) {
                        lastNotifSnapshot = snapshot
                        nm.notify(NOTIFICATION_ID, buildStatusNotification(snapshot))
                    }

                    if (uiState.lastClaimedSeq > lastNotifiedClaimSeq) {
                        lastNotifiedClaimSeq = uiState.lastClaimedSeq
                        val claimNotifId = CLAIM_NOTIF_BASE_ID + (uiState.lastClaimedSeq % 50).toInt()
                        nm.notify(
                            claimNotifId,
                            buildAlertNotification(
                                uiState.lastClaimedTitle.ifBlank { "Дроп получен!" },
                                uiState.lastClaimedBody
                            )
                        )
                    }

                    if (uiState.isAuthExpired && !notifiedAuthExpired) {
                        notifiedAuthExpired = true
                        nm.notify(
                            AUTH_EXPIRED_NOTIF_ID,
                            buildAlertNotification(
                                "Сессия Twitch истекла",
                                "Откройте приложение и войдите в аккаунт заново."
                            )
                        )
                        releaseWakeLocks()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        stateObserveJob?.cancel()
        stateObserveJob = null
        MinerRepository.stopMining()
        releaseWakeLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLocks() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TwitchDropsMiner::WakeLock").apply {
                setReferenceCounted(false)
            }
        }
        runCatching { wakeLock?.acquire(12 * 60 * 60 * 1000L) }

        if (wifiLock == null) {
            runCatching {
                val wm = applicationContext.getSystemService(WifiManager::class.java)
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(lockMode, "TwitchDropsMiner::WifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
        }
        runCatching {
            if (wifiLock?.isHeld == false) wifiLock?.acquire()
        }

        if (wakeLockJob?.isActive != true) {
            wakeLockJob = serviceScope.launch {
                while (isActive) {
                    delay(6 * 60 * 60 * 1000L)
                    runCatching { wakeLock?.acquire(12 * 60 * 60 * 1000L) }
                }
            }
        }
    }

    private fun releaseWakeLocks() {
        wakeLockJob?.cancel()
        wakeLockJob = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val statusChannel = NotificationChannel(
            CHANNEL_ID,
            "Фоновый майнинг дропов",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Показывает статус и прогресс текущего Twitch Drop"
        }

        val claimChannel = NotificationChannel(
            CLAIM_CHANNEL_ID,
            "Полученные награды и предупреждения",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Уведомления о каждом собранном дропе и важных событиях"
        }

        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(claimChannel)
    }

    private fun createSnapshot(state: MinerUiState): StatusNotifSnapshot {
        val title = if (!state.activeGameName.isNullOrBlank()) {
            val ch = state.activeChannelLogin?.takeIf { it.isNotBlank() }
            if (ch != null) "${state.activeGameName} • $ch" else state.activeGameName
        } else {
            "Twitch Drops Miner"
        }

        val drop = state.activeDrop
        return if (drop != null && drop.requiredMinutes > 0 && state.isRunning) {
            val pct = drop.progressPercent.toInt().coerceIn(0, 100)
            StatusNotifSnapshot(
                title = title,
                text = "${drop.benefitName}: ${drop.watchedClamped}/${drop.requiredMinutes} мин ($pct%)",
                progress = drop.watchedClamped,
                maxProgress = drop.requiredMinutes
            )
        } else {
            StatusNotifSnapshot(
                title = title,
                text = state.statusText,
                progress = 0,
                maxProgress = 0
            )
        }
    }

    private fun buildStatusNotification(snapshot: StatusNotifSnapshot): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MinerForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(snapshot.title)
            .setContentText(snapshot.text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Остановить", stopPending)

        if (snapshot.maxProgress > 0) {
            builder.setProgress(snapshot.maxProgress, snapshot.progress, false)
        }

        return builder.build()
    }

    private fun buildAlertNotification(title: String, body: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            this,
            2,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CLAIM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()
    }

    companion object {
        const val ACTION_START = "com.tdm.android.action.START"
        const val ACTION_STOP = "com.tdm.android.action.STOP"
        private const val CHANNEL_ID = "tdm_miner_channel"
        private const val CLAIM_CHANNEL_ID = "tdm_claimed_channel"
        private const val NOTIFICATION_ID = 1001
        private const val CLAIM_NOTIF_BASE_ID = 2000
        private const val AUTH_EXPIRED_NOTIF_ID = 1002
    }
}
