/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.DEVICE_EVENT_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.ui.hooks.readStringPreference
import me.rerere.rikkahub.service.ChatService
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.context.GlobalContext

private const val TAG = "WatchModeService"

/**
 * 监测模式独立前台服务（与激进模式的 DeviceEventAiTriggerService 完全分开，互不影响）：
 * - 每 3 秒轮询 UsageStatsManager.queryEvents 检测前台应用变化
 * - 只有相对上一状态的"前台变化"才算一次打开：同一包名的重复前台事件
 *   （应用内新开 Activity / 轮询窗口重叠重报）不算重新打开，防止停留时反复触发
 * - 名单内应用被打开后开始 5 秒停留确认，期间切走/熄屏/回桌面则取消
 * - 确认停留后检查双重条件，都满足才触发：
 *   1) 距上次提醒至少 10 分钟（绝对冷却，与设置页文案一致）
 *   2) 上次触发之后曾真正离开过该应用（切走/熄屏）且离开超过 3 分钟
 *      （一直停在应用里刷 → 永不重复提醒）
 *   "[监测提醒] 宝宝打开了「X」。" —— 走正常聊天 sendMessage 链路：
 *   消息留痕进历史、AI 自动回复、App 不在前台时回复完成发系统通知，全程不跳转界面
 */
class WatchModeService : Service(), KoinComponent {

    companion object {
        const val NOTIFICATION_ID = 20006
        private const val POLL_INTERVAL_MS = 3000L
        // 应用需稳定停留多久才触发
        private const val WATCH_STABLE_MS = 5_000L
        // 同一应用的绝对冷却（两次提醒最短间隔，与设置页"10 分钟"文案一致）
        private const val WATCH_COOLDOWN_MS = 10 * 60_000L
        // 触发过后，需要连续离开该应用这么久才允许再次提醒（短暂切走不算重新打开）
        private const val WATCH_REARM_MS = 3 * 60_000L

        fun startIfEnabled(context: Context) {
            try {
                CoroutineScope(Dispatchers.IO).launch {
                    val settingsStore = GlobalContext.get().get<SettingsStore>()
                    val enabled = runCatching {
                        settingsStore.settingsFlowRaw.first().proactiveMessageSetting.watchModeEnabled
                    }.getOrDefault(false)
                    if (enabled) {
                        try {
                            context.startForegroundService(Intent(context, WatchModeService::class.java))
                            Log.d(TAG, "startIfEnabled: started foreground service")
                        } catch (e: Exception) {
                            Log.e(TAG, "startIfEnabled: startForegroundService failed", e)
                        }
                    } else {
                        Log.d(TAG, "startIfEnabled: watch mode disabled, skip")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "startIfEnabled: failed", e)
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, WatchModeService::class.java))
                Log.d(TAG, "stop: service stopped")
            } catch (e: Exception) {
                Log.e(TAG, "stop: failed", e)
            }
        }
    }

    private val settingsStore: SettingsStore by inject()
    private val chatService: ChatService by inject()
    private val conversationRepository: ConversationRepository by inject()

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var screenReceiver: BroadcastReceiver? = null
    private var pollJob: Job? = null

    // 轮询器维护的最新前台包名
    @Volatile
    private var lastForegroundPackage: String? = null
    private var lastPollTimeMs: Long = 0L

    // 当前停留确认中的候选应用（打开后还没满 5 秒）
    @Volatile
    private var watchCandidatePkg: String? = null
    private var watchStableJob: Job? = null

    // 每个应用上次触发提醒的时间（内存态：服务被杀重建最多多提醒一次）。
    // 熄屏广播在主线程回调、轮询在 IO 线程读写，用 ConcurrentHashMap 保证长跑安全
    private val watchLastTriggerAt = ConcurrentHashMap<String, Long>()
    // 每个应用最近一次离开前台的时间（用于"离开超过 3 分钟才重新武装"）
    private val watchLeftAt = ConcurrentHashMap<String, Long>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        try {
            // 熄屏后不存在"停留"一说，注册锁屏广播用于取消未确认的候选
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                        cancelWatchCandidate()
                        // 熄屏也算离开：从熄屏时刻开始计"离开时长"
                        lastForegroundPackage?.let { watchLeftAt[it] = System.currentTimeMillis() }
                        // 清掉前台状态：解锁后回到同一个应用也走一次"打开"流程
                        // （是否提醒仍由冷却 + 离开时长把关）
                        lastForegroundPackage = null
                    }
                }
            }
            val filter = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF) }
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenReceiver = receiver

            startPolling()
            Log.d(TAG, "WatchModeService created")
        } catch (e: Exception) {
            Log.e(TAG, "onCreate: failed", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForegroundCompat()
        } catch (e: Exception) {
            Log.e(TAG, "onStartCommand: startForeground failed", e)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            screenReceiver?.let { runCatching { unregisterReceiver(it) } }
            screenReceiver = null
        } catch (e: Exception) {
            Log.w(TAG, "onDestroy: error during unregister", e)
        }
        pollJob?.cancel()
        pollJob = null
        watchStableJob?.cancel()
        watchStableJob = null
        runCatching { serviceScope.cancel() }
    }

    private fun startPolling() {
        pollJob = serviceScope.launch {
            lastPollTimeMs = System.currentTimeMillis()
            while (true) {
                val now = System.currentTimeMillis()
                val windowStart = lastPollTimeMs - 5000
                // 先推进窗口游标：本轮即使抛异常，下一轮的扫描窗也不会越拖越大
                lastPollTimeMs = now
                try {
                    val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                    if (usm != null) {
                        val events = usm.queryEvents(windowStart, now)
                        val event = UsageEvents.Event()
                        // 按时间顺序把事件流当状态机：只有相对上一状态的"前台变化"才算一次打开。
                        // 同包名的重复 MOVE_TO_FOREGROUND（应用内新开 Activity / 窗口重叠重报）
                        // 不算重新打开——否则停留在应用里刷也会被反复当成"刚打开"
                        var fg = lastForegroundPackage
                        var changedTo: String? = null
                        while (events.hasNextEvent()) {
                            events.getNextEvent(event)
                            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && event.packageName != fg) {
                                fg = event.packageName
                                changedTo = event.packageName
                            }
                        }
                        if (fg != lastForegroundPackage) {
                            lastForegroundPackage = fg
                        }
                        if (changedTo != null) {
                            // 每轮读一次设置：UI/AI 工具改了名单后无需重启服务即可生效
                            val setting = runCatching {
                                settingsStore.settingsFlowRaw.first().proactiveMessageSetting
                            }.getOrNull()
                            if (setting != null) {
                                handleForegroundChange(
                                    pkg = changedTo,
                                    watchEnabled = setting.watchModeEnabled,
                                    watchPackages = setting.watchPackages,
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "App poll error", e)
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun getAppName(pkg: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun isLauncherPackage(pkg: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolveInfo = packageManager.resolveActivity(intent, 0)
            resolveInfo?.activityInfo?.packageName == pkg
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 真正的前台应用变化时刷新监测候选。只盯"打开"：
     * 名单内应用进入前台后开始 5 秒停留确认，期间切走/熄屏/回桌面则取消。
     */
    private fun handleForegroundChange(
        pkg: String,
        watchEnabled: Boolean,
        watchPackages: List<String>,
    ) {
        val now = System.currentTimeMillis()
        // 前台切到 pkg：其余名单应用都记一次"离开"，离开时长从这里起算
        watchPackages.forEach { a -> if (a != pkg) watchLeftAt[a] = now }
        val inList = watchEnabled &&
            watchPackages.contains(pkg) &&
            pkg != packageName && // 自己（AI 回复时切屏）不监测
            !isLauncherPackage(pkg) // 回桌面不算
        if (!inList) {
            cancelWatchCandidate()
            return
        }
        // 同一应用的重复前台事件不重置计时（轮询窗口边界可能重报）
        if (watchCandidatePkg == pkg) return
        watchCandidatePkg = pkg
        watchStableJob?.cancel()
        watchStableJob = serviceScope.launch {
            delay(WATCH_STABLE_MS)
            confirmAndTriggerWatch(pkg)
        }
        Log.d(TAG, "Watch candidate: $pkg, confirm in ${WATCH_STABLE_MS / 1000}s")
    }

    private fun cancelWatchCandidate() {
        watchStableJob?.cancel()
        watchStableJob = null
        watchCandidatePkg = null
    }

    /**
     * 停留确认到期：冷却检查后以用户身份注入一条监测提醒消息。
     * 走正常聊天 sendMessage 链路——消息留在历史里、AI 自动回复、
     * App 不在前台时回复完成会发系统通知；全程不跳转界面。
     */
    private suspend fun confirmAndTriggerWatch(pkg: String) {
        watchCandidatePkg = null
        try {
            val setting = settingsStore.settingsFlowRaw.first().proactiveMessageSetting
            if (!setting.watchModeEnabled || !setting.watchPackages.contains(pkg)) return
            // 轮询间隙漏报的安全网: 5 秒后前台已经不是它了就不触发
            if (lastForegroundPackage != pkg) {
                Log.d(TAG, "Watch skip: foreground changed to $lastForegroundPackage")
                return
            }
            val now = System.currentTimeMillis()
            // 双重条件：绝对冷却 + 上次触发后必须真正离开过（>3 分钟）才重新提醒
            val last = watchLastTriggerAt[pkg] ?: 0L
            if (now - last < WATCH_COOLDOWN_MS) {
                Log.d(TAG, "Watch cooldown, skip $pkg (${(now - last) / 1000}s since last)")
                return
            }
            if (last > 0L) {
                // leftAt 只在切走/熄屏时更新：一直停留在应用里时 leftAt <= last（从未离开），
                // 直接不提醒——这是"刷同一个应用隔几分钟又提醒"的关键防线
                val leftAt = watchLeftAt[pkg] ?: 0L
                if (leftAt <= last) {
                    Log.d(TAG, "Watch never left since last trigger, skip $pkg")
                    return
                }
                val awayFor = now - leftAt
                if (awayFor < WATCH_REARM_MS) {
                    Log.d(TAG, "Watch not rearmed, skip $pkg (away ${(awayFor / 1000)}s < ${WATCH_REARM_MS / 1000}s)")
                    return
                }
            }
            watchLastTriggerAt[pkg] = now
            val appName = getAppName(pkg)
            Log.d(TAG, "Watch trigger: $pkg ($appName)")

            val settings = settingsStore.settingsFlowRaw.first()
            val assistant = settings.getCurrentAssistant()
            // 目标会话: 她最后打开的会话 → 最近更新的会话; 只有一个会话都没有才新建
            val conversationId = conversationRepository.resolveBackgroundTargetConversationId(
                assistant.id, readStringPreference("lastConversationId")
            ) ?: kotlin.uuid.Uuid.random().also {
                    runCatching { chatService.initializeConversation(it) }
                        .onFailure { e -> Log.e(TAG, "新建监测目标会话失败", e) }
                }
            // 上一条提醒的回复还在生成就跳过本轮: 她没理上一条, 连发无意义;
            // 而且 sendMessage 会 cancel 上一条生成, 回复半路被吞、消息互相覆盖
            runCatching { chatService.getOrCreateSession(conversationId).getJob() }.getOrNull()
                ?.let { if (it.isActive) {
                    Log.d(TAG, "Watch skip: previous generation still active")
                    return
                } }
            // 纯事件本身, 不带任何行为引导
            chatService.sendMessage(
                conversationId,
                listOf(UIMessagePart.Text("[监测提醒] 宝宝打开了「$appName」。"))
            )
        } catch (e: Exception) {
            Log.e(TAG, "confirmAndTriggerWatch failed", e)
        }
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun buildNotification(): Notification {
        val launchPendingIntent = PendingIntent.getActivity(
            this,
            0,
            packageManager.getLaunchIntentForPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, DEVICE_EVENT_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.small_icon)
            .setContentTitle("监测模式运行中")
            .setContentText("AI 正在关注你打开了哪些应用")
            .setContentIntent(launchPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }
}
