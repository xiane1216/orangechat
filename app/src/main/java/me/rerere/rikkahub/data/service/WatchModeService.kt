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
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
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
        // 服务重启后回看多久的事件来恢复"当前前台"感知
        private const val CATCH_UP_LOOKBACK_MS = 60 * 60_000L
        // 状态持久化文件与键
        private const val STATE_PREFS = "watch_mode_state"
        private const val PREF_WATERMARK = "eventWatermark"
        private const val WATCHDOG_WORK_NAME = "watch_mode_watchdog"

        // 服务是否存活（看门狗判断用）
        @Volatile
        var isRunning = false
            private set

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
                // 用户主动关闭监测: 连看门狗一起取消, 否则 15 分钟后又被拉起来
                runCatching { WorkManager.getInstance(context).cancelUniqueWork(WATCHDOG_WORK_NAME) }
                context.stopService(Intent(context, WatchModeService::class.java))
                Log.d(TAG, "stop: service stopped")
            } catch (e: Exception) {
                Log.e(TAG, "stop: failed", e)
            }
        }

        /**
         * 看门狗: 15 分钟周期检查服务是否存活, 被系统杀了就重新拉起。
         * WorkManager 任务独立于进程存活, 服务 onCreate 时注册(KEEP), 用户关闭监测时取消。
         */
        fun scheduleWatchdog(context: Context) {
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WATCHDOG_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<WatchModeWatchdogWorker>(15, TimeUnit.MINUTES).build()
                )
            }.onFailure { Log.e(TAG, "scheduleWatchdog failed", it) }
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

    // 每个应用上次触发提醒的时间 / 最近一次离开前台的时间。
    // 熄屏广播在主线程回调、轮询在 IO 线程读写，用 ConcurrentHashMap 保证长跑安全；
    // 同时持久化到 SharedPreferences，服务被系统杀掉重建后冷却/离开状态不丢
    private val watchLastTriggerAt = ConcurrentHashMap<String, Long>()
    private val watchLeftAt = ConcurrentHashMap<String, Long>()

    // 已处理事件的时间水位线：只处理比它新的事件。
    // 熄屏后轮询窗口重叠会把熄屏前的旧事件重报一次，没有水位线会错误"复活"前台状态
    @Volatile
    private var eventWatermark = 0L

    private val statePrefs by lazy {
        getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
    }

    private fun loadPersistedState() {
        runCatching {
            statePrefs.all.forEach { (key, value) ->
                val ts = value as? Long ?: return@forEach
                when {
                    key.startsWith("lastTrigger.") ->
                        watchLastTriggerAt[key.removePrefix("lastTrigger.")] = ts
                    key.startsWith("leftAt.") ->
                        watchLeftAt[key.removePrefix("leftAt.")] = ts
                }
            }
            eventWatermark = statePrefs.getLong(PREF_WATERMARK, 0L)
            Log.d(TAG, "Restored state: triggers=${watchLastTriggerAt.size}, lefts=${watchLeftAt.size}, watermark=$eventWatermark")
        }.onFailure { Log.w(TAG, "loadPersistedState failed", it) }
    }

    private fun persistTrigger(pkg: String, ts: Long) {
        statePrefs.edit().putLong("lastTrigger.$pkg", ts).apply()
    }

    private fun persistLeft(pkg: String, ts: Long) {
        statePrefs.edit().putLong("leftAt.$pkg", ts).apply()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        // 看门狗: WorkManager 任务独立于进程, 服务被杀后 15 分钟内拉起
        scheduleWatchdog(this)
        loadPersistedState()
        try {
            // 熄屏后不存在"停留"一说，注册锁屏广播用于取消未确认的候选
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                        cancelWatchCandidate()
                        // 熄屏也算离开：从熄屏时刻开始计"离开时长"
                        lastForegroundPackage?.let {
                            watchLeftAt[it] = System.currentTimeMillis()
                            persistLeft(it, watchLeftAt[it]!!)
                        }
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
        isRunning = false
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

            // 重启盲区修复: 服务被系统杀掉后(看门狗/START_STICKY)复活时, 轮询只看"新增前台事件",
            // 不知道复活那一刻前台是谁——如果复活发生在用户已进入名单应用之后, 只要用户不切走就永远不触发。
            // 这里回看最近 1 小时事件取最后一条前台事件当作"当前前台", 是名单内应用就走正常的
            // 5 秒确认 + 冷却/离开检查(状态已从持久化恢复, 不会多提醒)
            runCatching {
                val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                if (usm != null) {
                    val now0 = System.currentTimeMillis()
                    val events = usm.queryEvents(now0 - CATCH_UP_LOOKBACK_MS, now0)
                    val ev = UsageEvents.Event()
                    var fg: String? = null
                    while (events.hasNextEvent()) {
                        events.getNextEvent(ev)
                        if (ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) fg = ev.packageName
                    }
                    // 熄屏中不存在"正在前台"
                    val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                    if (pm?.isInteractive != true) fg = null
                    if (fg != null) {
                        val setting = runCatching {
                            settingsStore.settingsFlowRaw.first().proactiveMessageSetting
                        }.getOrNull()
                        if (setting != null) {
                            handleForegroundChange(
                                pkg = fg,
                                watchEnabled = setting.watchModeEnabled,
                                watchPackages = setting.watchPackages,
                            )
                        }
                    }
                    // 水位线只追到"现在": 历史事件已由上面的追赶消化, 不再重复处理
                    eventWatermark = now0
                    statePrefs.edit().putLong(PREF_WATERMARK, now0).apply()
                    lastPollTimeMs = now0
                    Log.d(TAG, "Catch-up done: foreground=$fg")
                }
            }.onFailure { Log.w(TAG, "Catch-up failed, fallback to normal polling", it) }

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
                        var maxTs = eventWatermark
                        while (events.hasNextEvent()) {
                            events.getNextEvent(event)
                            if (event.timeStamp > maxTs) maxTs = event.timeStamp
                            // 水位线之前的事件已处理过, 跳过(防熄屏后窗口重叠重报复活前台状态)
                            if (event.timeStamp <= eventWatermark) continue
                            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && event.packageName != fg) {
                                fg = event.packageName
                                changedTo = event.packageName
                            }
                        }
                        if (maxTs > eventWatermark) {
                            eventWatermark = maxTs
                            statePrefs.edit().putLong(PREF_WATERMARK, maxTs).apply()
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
        watchPackages.forEach { a ->
            if (a != pkg) {
                watchLeftAt[a] = now
                persistLeft(a, now)
            }
        }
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
            persistTrigger(pkg, now)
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

/**
 * 监测模式看门狗: 15 分钟周期检查服务是否存活, 被系统杀了就重新拉起。
 * 只在监测开关仍是开启状态时拉起; 用户在设置页关闭时 stop() 会连同取消本任务。
 */
class WatchModeWatchdogWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val settingsStore = GlobalContext.get().get<SettingsStore>()
            val enabled = runCatching {
                settingsStore.settingsFlowRaw.first().proactiveMessageSetting.watchModeEnabled
            }.getOrDefault(false)
            if (enabled && !WatchModeService.isRunning) {
                Log.i("WatchModeWatchdog", "Service not running, restarting")
                ContextCompat.startForegroundService(
                    applicationContext,
                    Intent(applicationContext, WatchModeService::class.java)
                )
            }
            Result.success()
        } catch (e: Exception) {
            // 下个周期还会再查, 不 retry 轰炸
            Log.w("WatchModeWatchdog", "watchdog check failed", e)
            Result.success()
        }
    }
}
