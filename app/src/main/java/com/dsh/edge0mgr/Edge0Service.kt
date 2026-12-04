package com.dsh.edge0mgr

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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** 跨 Activity / Service 共享的运行状态（同进程单例）。 */
object Edge0Runtime {
    val running = MutableStateFlow(false)
    val busy = MutableStateFlow(false)
    val pid = MutableStateFlow<Long?>(null)
    val log = MutableStateFlow("")

    fun append(line: String) {
        log.value = (log.value + "\n" + line).takeLast(8000).trimStart('\n')
    }

    fun clearLog() { log.value = "" }
}

/**
 * 前台服务：持有 serve 子进程的生命周期。
 * 关键点：onTaskRemoved 不停止 —— 划掉最近任务后模型继续跑。
 */
class Edge0Service : Service() {

    companion object {
        private const val CHANNEL_ID = "edge0_server"
        private const val NOTIF_ID = 1001

        const val ACTION_START = "com.dsh.edge0mgr.action.START"
        const val ACTION_RESTART = "com.dsh.edge0mgr.action.RESTART"
        const val ACTION_STOP = "com.dsh.edge0mgr.action.STOP"

        private const val EXTRA_PORT = "port"
        private const val EXTRA_MAX_TOKENS = "maxTokens"
        private const val EXTRA_CONTEXT = "context"
        private const val EXTRA_EXPERT = "expertSlots"
        private const val EXTRA_THINK_OFF = "thinkOff"

        private fun intent(ctx: Context, action: String, p: LaunchParams?): Intent =
            Intent(ctx, Edge0Service::class.java).apply {
                this.action = action
                if (p != null) {
                    putExtra(EXTRA_PORT, p.port)
                    putExtra(EXTRA_MAX_TOKENS, p.maxTokens)
                    putExtra(EXTRA_CONTEXT, p.context)
                    putExtra(EXTRA_EXPERT, p.expertSlots)
                    putExtra(EXTRA_THINK_OFF, p.thinkingOff)
                }
            }

        fun start(ctx: Context, p: LaunchParams) {
            ContextCompat.startForegroundService(ctx, intent(ctx, ACTION_START, p))
        }

        fun restart(ctx: Context, p: LaunchParams) {
            ContextCompat.startForegroundService(ctx, intent(ctx, ACTION_RESTART, p))
        }

        fun stop(ctx: Context) {
            ctx.startService(intent(ctx, ACTION_STOP, null))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                scope.launch {
                    Edge0Runtime.busy.value = true
                    runCatching { ServerManager.stop { Edge0Runtime.append(it) } }
                    Edge0Runtime.running.value = false
                    Edge0Runtime.pid.value = null
                    Edge0Runtime.busy.value = false
                    Edge0Runtime.append("服务已停止")
                    ServiceCompat.stopForeground(this@Edge0Service, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }

        val port = intent?.getIntExtra(EXTRA_PORT, ServerManager.DEFAULT_PORT) ?: ServerManager.DEFAULT_PORT
        val params = LaunchParams(
            port = port,
            maxTokens = intent?.getIntExtra(EXTRA_MAX_TOKENS, 0) ?: 0,
            context = intent?.getIntExtra(EXTRA_CONTEXT, 0) ?: 0,
            expertSlots = intent?.getIntExtra(EXTRA_EXPERT, 4) ?: 4,
            thinkingOff = intent?.getBooleanExtra(EXTRA_THINK_OFF, true) ?: true
        )
        val isRestart = intent?.action == ACTION_RESTART
        val modelDir = ModelStore.currentDir(this)

        // 必须 5 秒内进入前台
        startForegroundCompat(if (isRestart) "正在重启…" else "正在启动…", port)

        scope.launch {
            Edge0Runtime.busy.value = true
            val result = if (isRestart) {
                ServerManager.restart(modelDir, port, params) { line -> Edge0Runtime.append(line) }
            } else {
                ServerManager.start(modelDir, port, params) { line -> Edge0Runtime.append(line) }
            }
            Edge0Runtime.busy.value = false
            if (result.isSuccess) {
                Edge0Runtime.running.value = true
                Edge0Runtime.pid.value = ServerManager.queryPid()
                startForegroundCompat("运行中 · 端口 $port", port)
            } else {
                Edge0Runtime.running.value = false
                Edge0Runtime.append("失败: " + (result.exceptionOrNull()?.message ?: "未知错误"))
                startForegroundCompat("启动失败", port)
                ServiceCompat.stopForeground(this@Edge0Service, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    /** 划掉最近任务：刻意不停止服务与子进程。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        Edge0Runtime.append("App 任务被移除，服务继续运行")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ---------------- 通知 ----------------

    private fun createChannel() {
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Edge0 模型服务",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "本地推理服务的运行状态"
            setShowBadge(false)
            enableVibration(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun buildNotification(text: String, port: Int): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, Edge0Service::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_edge0)
            .setContentTitle("Edge0 模型服务")
            .setContentText(text)
            .setSubText("端口 $port · 35B MoE · CPU")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .addAction(0, "停止", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun startForegroundCompat(text: String, port: Int) {
        val n = buildNotification(text, port)
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(
                this, NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, n)
        }
    }
}
