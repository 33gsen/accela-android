package com.tachibanalabs.accela.service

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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tachibanalabs.accela.MainActivity
import com.tachibanalabs.accela.data.formatSpeed
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr

/**
 * Ponte para o botão "Cancelar" da notificação falar com o [AppController] (mesmo processo).
 */
private const val ACTION_START = "com.tachibanalabs.accela.download.START"
private const val ACTION_UPDATE = "com.tachibanalabs.accela.download.UPDATE"
private const val ACTION_FINISH = "com.tachibanalabs.accela.download.FINISH"
private const val ACTION_STOP = "com.tachibanalabs.accela.download.STOP"
private const val ACTION_CANCEL = "com.tachibanalabs.accela.download.CANCEL"

private const val EXTRA_JOB_ID = "job_id"
private const val EXTRA_TITLE = "title"
private const val EXTRA_FILE = "file"
private const val EXTRA_PROGRESS = "progress"
private const val EXTRA_BYTES_DONE = "bytes_done"
private const val EXTRA_BYTES_TOTAL = "bytes_total"
private const val EXTRA_SPEED = "speed"
private const val EXTRA_DETAIL = "detail"
private const val EXTRA_NOTIFS = "notifs"
private const val EXTRA_SUCCESS = "success"
private const val EXTRA_MESSAGE = "message"
private const val EXTRA_TO_INSTALL = "to_install"
private const val EXTRA_CANCELLED = "cancelled"
private const val EXTRA_KEEP_WIFI = "keep_wifi"

/**
 * Cria os canais de notificação do ACCELA. Chamado no `Application.onCreate` e pelo serviço.
 *
 * No Android 13 com targetSdk 28, o sistema só mostra o diálogo de permissão de notificações
 * quando o app cria seu primeiro canal — por isso criamos os canais já na abertura do app,
 * junto com o fluxo de permissões da primeira execução.
 */
fun ensureAccelaNotificationChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    // O processo já inicializa o AppText no Application; garantimos aqui também (serviço pode
    // ser criado em contextos de teste/restauração sem passar pelo onCreate do app).
    AppText.init(context)
    val mgr = context.getSystemService(NotificationManager::class.java) ?: return
    val download = NotificationChannel(
        "accela_download",
        tr("Download in progress", "Download em andamento"),
        NotificationManager.IMPORTANCE_LOW,
    ).apply {
        description = tr(
            "ACCELA download progress (required foreground service notification).",
            "Progresso do download do ACCELA (notificação obrigatória do serviço em primeiro plano).",
        )
        setShowBadge(false)
        enableVibration(false)
        setSound(null, null)
    }
    val results = NotificationChannel(
        "accela_results_silent",
        tr("Download complete", "Download concluído"),
        NotificationManager.IMPORTANCE_DEFAULT,
    ).apply {
        description = tr(
            "Notifies when a game finishes downloading (or fails), without sound or vibration.",
            "Avisa quando um jogo termina de baixar (ou falha), sem som nem vibração.",
        )
        setShowBadge(true)
        enableVibration(false)
        setSound(null, null)
    }
    val appUpdates = NotificationChannel(
        CHANNEL_APP_UPDATES,
        tr("ACCELA updates", "Atualizações do ACCELA"),
        NotificationManager.IMPORTANCE_LOW,
    ).apply {
        description = tr(
            "One quiet notice when a new ACCELA version is published.",
            "Um aviso silencioso quando sai uma versão nova do ACCELA.",
        )
        setShowBadge(true)
    }
    mgr.createNotificationChannels(listOf(download, results, appUpdates))
    // ACCELA used to have one with sound.
    mgr.deleteNotificationChannel("accela_results")
}

object DownloadControl {
    @Volatile
    var onCancel: (() -> Unit)? = null
}

/**
 * Fachada usada pelo AppController para manter o download em primeiro plano:
 *  - [start] inicia o Foreground Service e a notificação persistente de progresso;
 *  - [update] atualiza progresso/detalhe (throttled no serviço);
 *  - [finish] encerra o FGS e (se notificações habilitadas) posta a notificação de
 *    concluído/erro com som/vibração;
 *  - [stop] encerra sem notificação (ex.: app fechando).
 *
 * O serviço NÃO baixa nada: o motor proot continua rodando no processo do app; o FGS + wakelock +
 * Wi-Fi lock mantêm o download vivo em segundo plano/tela apagada.
 */
object AccelaDownloads {

    fun start(
        context: Context,
        jobId: String,
        title: String,
        fileName: String,
        notificationsEnabled: Boolean,
        keepWifi: Boolean,
    ) {
        val intent = Intent(context, AccelaDownloadService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_JOB_ID, jobId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_FILE, fileName)
            putExtra(EXTRA_KEEP_WIFI, keepWifi)
            putExtra(EXTRA_NOTIFS, notificationsEnabled)
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    fun update(
        context: Context,
        jobId: String,
        title: String,
        progress: Float?,
        bytesDone: Long,
        bytesTotal: Long,
        speedBps: Long,
        detail: String,
        notificationsEnabled: Boolean,
    ) {
        val intent = Intent(context, AccelaDownloadService::class.java).apply {
            action = ACTION_UPDATE
            putExtra(EXTRA_JOB_ID, jobId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_PROGRESS, progress?.takeIf { !it.isNaN() } ?: -1f)
            putExtra(EXTRA_BYTES_DONE, bytesDone)
            putExtra(EXTRA_BYTES_TOTAL, bytesTotal)
            putExtra(EXTRA_SPEED, speedBps)
            putExtra(EXTRA_DETAIL, detail)
            putExtra(EXTRA_NOTIFS, notificationsEnabled)
        }
        runCatching { context.startService(intent) }
    }

    fun finish(
        context: Context,
        jobId: String,
        title: String,
        success: Boolean,
        message: String,
        notificationsEnabled: Boolean,
        cancelled: Boolean = false,
        /** Everything is here, but Android still has to install the game's app. */
        toInstall: Boolean = false,
    ) {
        val intent = Intent(context, AccelaDownloadService::class.java).apply {
            action = ACTION_FINISH
            putExtra(EXTRA_JOB_ID, jobId)
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_SUCCESS, success)
            putExtra(EXTRA_MESSAGE, message)
            putExtra(EXTRA_NOTIFS, notificationsEnabled)
            putExtra(EXTRA_CANCELLED, cancelled)
            putExtra(EXTRA_TO_INSTALL, toInstall)
        }
        runCatching { context.startService(intent) }
    }

    fun stop(context: Context) {
        runCatching { context.stopService(Intent(context, AccelaDownloadService::class.java)) }
    }
}

class AccelaDownloadService : Service() {

    private data class Snapshot(
        val jobId: String,
        val title: String,
        val fileName: String,
        val progress: Float?,
        val bytesDone: Long,
        val bytesTotal: Long,
        val speedBps: Long,
        val detail: String,
        val notificationsEnabled: Boolean,
    )

    private var snapshot: Snapshot? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var awakeSince = 0L
    private var lastNotifyAt: Long = 0L
    private var lastPct: Int = -1
    private var lastDetail: String = ""

    private val notificationManager: NotificationManager
        get() = getSystemService(NotificationManager::class.java)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopForegroundCompat()
            letSleep()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_START -> {
                snapshot = Snapshot(
                    jobId = intent.getStringExtra(EXTRA_JOB_ID).orEmpty(),
                    title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Download" },
                    fileName = intent.getStringExtra(EXTRA_FILE).orEmpty(),
                    progress = null,
                    bytesDone = 0L,
                    bytesTotal = 0L,
                    speedBps = 0L,
                    detail = tr("Starting engine…", "Iniciando motor…"),
                    notificationsEnabled = intent.getBooleanExtra(EXTRA_NOTIFS, true),
                )
                ensureChannels()
                stayAwake()
                if (intent.getBooleanExtra(EXTRA_KEEP_WIFI, true)) DownloadWifi.start(this) else DownloadWifi.stop()
                startForegroundCompat(buildProgressNotification(snapshot!!))
                lastNotifyAt = System.currentTimeMillis()
                lastPct = -1
                lastDetail = ""
            }

            ACTION_UPDATE -> {
                val cur = snapshot ?: Snapshot(
                    jobId = intent.getStringExtra(EXTRA_JOB_ID).orEmpty(),
                    title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Download" },
                    fileName = "",
                    progress = null,
                    bytesDone = 0L,
                    bytesTotal = 0L,
                    speedBps = 0L,
                    detail = "",
                    notificationsEnabled = intent.getBooleanExtra(EXTRA_NOTIFS, true),
                )
                val progress = intent.getFloatExtra(EXTRA_PROGRESS, -1f).takeIf { it >= 0f }
                val next = cur.copy(
                    title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: cur.title,
                    progress = progress,
                    bytesDone = intent.getLongExtra(EXTRA_BYTES_DONE, cur.bytesDone),
                    bytesTotal = intent.getLongExtra(EXTRA_BYTES_TOTAL, cur.bytesTotal),
                    speedBps = intent.getLongExtra(EXTRA_SPEED, cur.speedBps),
                    detail = intent.getStringExtra(EXTRA_DETAIL).orEmpty(),
                    notificationsEnabled = intent.getBooleanExtra(EXTRA_NOTIFS, cur.notificationsEnabled),
                )
                // The system took the service down and the download went on: back to the foreground with it.
                if (snapshot == null) startForegroundCompat(buildProgressNotification(next))
                snapshot = next
                stayAwake()
                val now = System.currentTimeMillis()
                val pct = next.progress?.let { (it * 100).toInt().coerceIn(0, 100) } ?: -1
                val detailChanged = next.detail != lastDetail
                val progressChanged = pct != lastPct
                if (detailChanged || progressChanged || now - lastNotifyAt >= 1000L) {
                    lastNotifyAt = now
                    lastPct = pct
                    lastDetail = next.detail
                    runCatching { notificationManager.notify(ONGOING_ID, buildProgressNotification(next)) }
                }
            }

            ACTION_FINISH -> {
                val cur = snapshot
                val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: cur?.title ?: "Download"
                val success = intent.getBooleanExtra(EXTRA_SUCCESS, false)
                val message = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
                val notificationsEnabled = intent.getBooleanExtra(EXTRA_NOTIFS, true)
                val cancelled = intent.getBooleanExtra(EXTRA_CANCELLED, false)

                stopForegroundCompat()
                letSleep()
                snapshot = null
                if (notificationsEnabled && cur != null) {
                    postResultNotification(title, success, message, cancelled, toInstall = intent.getBooleanExtra(EXTRA_TO_INSTALL, false))
                }
                // Android only heeds the newest id: a download that starts meanwhile keeps the service.
                stopSelf(startId)
            }

            ACTION_CANCEL -> {
                handleCancelAction()
            }

            ACTION_STOP -> {
                stopForegroundCompat()
                letSleep()
                snapshot = null
                stopSelf()
            }

            else -> {
                // Serviço reiniciado sem intent? Encerra sem deixar FGS órfão.
                stopForegroundCompat()
                letSleep()
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        letSleep()
        super.onDestroy()
    }

    /** App removido dos recentes: mantém o download (FGS) rodando; não para o serviço. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // Intencionalmente vazio: o usuário quer que o download continue em segundo plano.
    }

    // ---------------------------------------------------------------------------------------
    // Notificações
    // ---------------------------------------------------------------------------------------

    private fun ensureChannels() {
        ensureAccelaNotificationChannels(this)
    }

    private fun buildProgressNotification(s: Snapshot): Notification {
        val pct = s.progress?.let { (it * 100).toInt().coerceIn(0, 100) }
        val text = buildString {
            if (s.detail.isNotBlank()) append(s.detail)
            if (pct != null) {
                if (isNotEmpty()) append(" · ")
                append("$pct%")
            }
            if (s.speedBps > 0L) {
                if (isNotEmpty()) append(" · ")
                append(formatSpeed(s.speedBps))
            }
        }.ifBlank { tr("Preparing…", "Preparando…") }

        val builder = NotificationCompat.Builder(this, CHANNEL_DOWNLOAD)
            .setSmallIcon(R.drawable.ic_stat_accela)
            .setContentTitle(s.title)
            .setContentText(text)
            .setContentIntent(openAppIntent("home"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0,
                tr("Cancel", "Cancelar"),
                PendingIntent.getService(
                    this,
                    1,
                    Intent(this, AccelaDownloadService::class.java).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        if (pct != null) builder.setProgress(100, pct, false) else builder.setProgress(0, 0, true)
        return builder.build()
    }

    private fun postResultNotification(
        title: String,
        success: Boolean,
        message: String,
        cancelled: Boolean,
        toInstall: Boolean = false,
    ) {
        ensureChannels()
        val notifTitle = when {
            cancelled -> tr("Download cancelled: $title", "Download cancelado: $title")
            success && toInstall -> tr("Downloaded: $title", "Baixado: $title")
            success -> tr("Ready to play: $title", "Pronto para jogar: $title")
            else -> tr("Download failed: $title", "Falha no download: $title")
        }
        val body = when {
            cancelled -> message.ifBlank { tr("The download was cancelled.", "O download foi cancelado.") }
            success && toInstall -> tr("Tap to install it.", "Toque para instalar.")
            success -> message.ifBlank { tr("Tap to open the Library.", "Toque para abrir a Biblioteca.") }
            else -> message.ifBlank { tr("Tap to see the error and try again.", "Toque para ver o erro e tentar de novo.") }
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_accela)
            .setContentTitle(notifTitle)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(openAppIntent(if (success) "library" else "home"))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(true)
            .addAction(
                0,
                if (success) tr("Open Library", "Abrir Biblioteca") else tr("Open ACCELA", "Abrir ACCELA"),
                openAppIntent(if (success) "library" else "home"),
            )
        runCatching { notificationManager.notify(RESULT_ID, builder.build()) }
    }

    private fun openAppIntent(route: String): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("accela_route", route)
        }
        return PendingIntent.getActivity(
            this,
            route.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    ONGOING_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(ONGOING_ID, notification)
            }
        }
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    /**
     * Keeps the phone working with the screen off: the processor and the Wi-Fi, which many devices put to sleep
     * (or switch off) with it. Asked again along the way, so a download longer than [AWAKE_MS] never loses it.
     */
    private fun stayAwake() {
        val now = SystemClock.elapsedRealtime()
        if (wakeLock != null && now - awakeSince < AWAKE_RENEW_MS) return
        awakeSince = now
        runCatching {
            val lock = wakeLock ?: getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "accela:download").apply { setReferenceCounted(false) }.also { wakeLock = it }
            lock.acquire(AWAKE_MS)
        }
        runCatching {
            @Suppress("DEPRECATION") // The one that replaces it only counts with the screen on.
            val lock = wifiLock ?: (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "accela:download").apply { setReferenceCounted(false) }.also { wifiLock = it }
            lock.acquire()
        }
    }

    private fun letSleep() {
        DownloadWifi.stop()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wakeLock = null
        wifiLock = null
    }

    private fun handleCancelAction() {
        val cb = DownloadControl.onCancel
        if (cb != null) {
            runCatching { cb.invoke() }
        } else {
            // Sem controller vivo: encerra o FGS e posta cancelamento.
            val cur = snapshot
            stopForegroundCompat()
            letSleep()
            snapshot = null
            if (cur != null) {
                postResultNotification(cur.title, success = false, message = tr("Download cancelled.", "Download cancelado."), cancelled = true)
            }
            stopSelf()
        }
    }

    companion object {
        private const val AWAKE_MS = 6 * 60 * 60 * 1000L
        private const val AWAKE_RENEW_MS = 30 * 60 * 1000L
        private const val ONGOING_ID = 4101
        private const val RESULT_ID = 4102
        private const val CHANNEL_DOWNLOAD = "accela_download"
        private const val CHANNEL_RESULTS = "accela_results_silent"
    }
}
