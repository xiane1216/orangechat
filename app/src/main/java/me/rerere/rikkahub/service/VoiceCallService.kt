/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessagePart
import me.rerere.asr.appendAmplitude
import me.rerere.rikkahub.R
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.VOICE_CALL_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.utils.hasCantonese
import me.rerere.rikkahub.utils.hasCjk
import me.rerere.rikkahub.utils.needsTranslation
import me.rerere.rikkahub.utils.stripTtsMarkup
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.ui.hooks.CustomAsrState
import me.rerere.rikkahub.ui.hooks.CustomTtsState
import me.rerere.rikkahub.ui.hooks.createCustomAsrState
import me.rerere.rikkahub.ui.hooks.createCustomTtsState
import me.rerere.rikkahub.ui.pages.voice.VoiceCallStatus
import me.rerere.rikkahub.ui.pages.voice.VoiceCallUiState
import okhttp3.OkHttpClient
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.uuid.Uuid

private const val TAG = "VoiceCallService"

/**
 * 语音通话后台服务
 *
 * 把原来 VoiceCallVM 里的业务逻辑迁移成"独立运行、跟随 Service 生命周期"的形式.
 * 用户在 VoiceCallPage 手动开始通话后, 切到后台/退出页面, 通话依然继续跑,
 * 有持续通知栏, 点通知能回到通话页面. 只有用户主动点"挂断"才真正结束.
 *
 * 同一时刻只允许存在一路通话 (由 _activeConversationId 这个 companion object 级别的
 * StateFlow 做单例保护).
 */
class VoiceCallService : Service(), KoinComponent {
    private val chatService: ChatService by inject()
    private val httpClient: OkHttpClient by inject()
    private val settingsStore: SettingsStore by inject()

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e ->
            Log.e(TAG, "VoiceCallService coroutine exception", e)
        }
    )

    private lateinit var conversationId: Uuid
    private lateinit var asr: CustomAsrState
    private lateinit var tts: CustomTtsState

    private val _uiState = MutableStateFlow(VoiceCallUiState())
    val uiState: StateFlow<VoiceCallUiState> = _uiState.asStateFlow()

    val conversation: StateFlow<Conversation>
        get() = chatService.getConversationFlow(conversationId)

    // 任务协程
    private var vadJob: Job? = null
    private var speakingMonitorJob: Job? = null
    private var conversationMonitorJob: Job? = null
    private var asrMonitorJob: Job? = null
    private var interruptDetectJob: Job? = null
    private var lastSpokenText: String = ""

    // 跟踪 AI 消息的增量, 用于流式 TTS
    private var lastAssistantText: String = ""
    private var hasSentCurrentMessage = false

    // 本轮发送前最后一条 AI 消息 id: 生成完成后校验"是否真的产生了新回复",
    // 防止生成失败时把上一轮的旧回复重新朗读一遍 (重复读 bug 来源之一)
    private var preSendLastAssistantId: kotlin.uuid.Uuid? = null

    // 流式 TTS: 记录已发送给 TTS 的文本长度
    private var ttsSentLength: Int = 0

    // 跟踪当前 AI 消息的 ID, 当消息切换(如工具调用后新消息)时重置 ttsSentLength
    private var lastMessageId: kotlin.uuid.Uuid? = null

    // 静音状态 (独立于 _uiState.isMuted, 检测循环里直接读这个字段更快)
    private var isMuted: Boolean = false

    // ASR 原始累计转写, 以及显示/发送时要跳过的前缀长度.
    // 打断时不清空 ASR (否则她用来打断的那几个字会被一起清掉, 识别不全),
    // 而是跳过打断前 AI 回声那段, 只保留她自己说的部分.
    private var rawAsrTranscript: String = ""

    // 系统级悬浮小窗: App 退到后台时显示, 回到前台收起 (需要悬浮窗权限)
    private val floatWindow by lazy {
        CallFloatWindow(
            this,
            conversationIdProvider = { _activeConversationId.value },
            callStartTimeProvider = { _uiState.value.callStartTime },
        )
    }
    private var appLifecycleRegistered = false
    private val appLifecycleObserver = object : androidx.lifecycle.DefaultLifecycleObserver {
        override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
            if (_activeConversationId.value != null) floatWindow.show()
        }

        override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
            floatWindow.hide()
        }
    }

    private fun registerAppLifecycle() {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (appLifecycleRegistered) return@post
            runCatching {
                androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(appLifecycleObserver)
                appLifecycleRegistered = true
            }.onFailure { Log.e(TAG, "注册前后台监听失败", it) }
        }
    }

    private fun unregisterAppLifecycle() {
        floatWindow.hide()
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (!appLifecycleRegistered) return@post
            runCatching {
                androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.removeObserver(appLifecycleObserver)
            }
            appLifecycleRegistered = false
        }
    }
    private var asrDropPrefix: Int = 0

    private fun onAsrTranscript(t: String) {
        rawAsrTranscript = t
        if (asrDropPrefix > t.length) asrDropPrefix = 0
        val shown = t.substring(asrDropPrefix)
        _uiState.update { it.copy(userTranscript = shown) }
    }

    private fun resetAsrTranscript() {
        asr.resetTranscript()
        rawAsrTranscript = ""
        asrDropPrefix = 0
    }

    // 翻译任务
    private var translationJob: Job? = null
    // 句子级翻译缓存: 已翻译过的句子直接复用, 流式期间只翻译新增句子.
    // 避免每次对全文重新翻译导致实时字幕译文反复改写 (回跳/闪烁).
    // 并发安全: 主线程读 + IO 协程写
    private val translationCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    // 这通电话他说过粤语就一直按粤语处理: 之后每句都翻成普通话,
    // 不再逐句靠特征字判断 (「讲埋落去啦，爸爸等紧你」没命中特征字, 译文整句是粤语原文)
    @Volatile private var callSpeaksCantonese = false

    /** 这段 (已去掉 TTS 标记的) 文字要不要翻译 */
    private fun needsCallTranslation(clean: String): Boolean {
        if (clean.isBlank()) return false
        if (clean.hasCantonese()) callSpeaksCantonese = true
        return clean.needsTranslation() || (callSpeaksCantonese && clean.hasCjk())
    }

    // 本次通话是否由 AI 主动发起 (request_voice_call → 她点了接听).
    // 决定: 1) 接通后 AI 先开口; 2) 挂断后通话记录显示在谁那一侧.
    private var aiInitiated: Boolean = false

    // 挂断时的通话记录只写一次 (通知栏挂断会先 endCall 再 onDestroy 里再 endCall 一次)
    private var callRecordWritten: Boolean = false

    // AI 来电接通时, 发起来电的那轮生成可能还没结束 (模型可能 思考→说话→调用工具→再思考→再输出,
    // 顺序由它自己决定). 这时不另起一轮, 而是"接管"这轮: 只朗读接通之后新输出的文字.
    // adoptMessageId/adoptBaseline: 接通那一刻那条消息已有的文字长度, 之前的部分不念、不进字幕.
    private var adoptMessageId: kotlin.uuid.Uuid? = null
    private var adoptBaseline: Int = 0
    // 正在等接管的那轮生成结束 (结束时若没有新文字, 改为轻量生成第一句)
    private var adoptPending: Boolean = false

    // 轻量生成第一句的任务 (挂断时取消)
    private var greetJob: Job? = null
    // 第一句由通话服务自己朗读, 期间对话监听不再朗读新追加的那条消息, 防止念两遍
    @Volatile
    private var greetingInProgress: Boolean = false

    companion object {
        private val _activeConversationId = MutableStateFlow<String?>(null)
        val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

        fun isRunning(): Boolean = _activeConversationId.value != null

        /**
         * 启动服务: 调用方 (VoiceCallPage) 负责在自己判断"没有冲突"之后才调这个方法.
         *
         * @param aiInitiated 是否为 AI 主动来电后她点了接听 (只有来电卡片的接听传 true).
         *   为 true 时接通后由 AI 先开口; 她自己拨出的通话保持原行为 (等她先说).
         */
        fun start(context: Context, conversationId: String, aiInitiated: Boolean = false) {
            val intent = Intent(context, VoiceCallService::class.java).apply {
                putExtra(EXTRA_CONVERSATION_ID, conversationId)
                putExtra(EXTRA_AI_INITIATED, aiInitiated)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.e(TAG, "启动 VoiceCallService 失败, conversationId=$conversationId", e)
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, VoiceCallService::class.java))
            } catch (e: Exception) {
                Log.e(TAG, "停止 VoiceCallService 失败", e)
            }
        }

        const val EXTRA_CONVERSATION_ID = "conversationId"
        const val EXTRA_AI_INITIATED = "aiInitiated"

        const val ACTION_HANG_UP = "me.rerere.rikkahub.VOICE_CALL_HANG_UP"
        const val NOTIFICATION_ID = 40001
    }

    // Binder, 供 VoiceCallPage bindService 用
    inner class LocalBinder : Binder() {
        fun getService(): VoiceCallService = this@VoiceCallService
    }

    private val binder = LocalBinder()

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 用户点了通知栏上的"挂断"按钮
        if (intent?.action == ACTION_HANG_UP) {
            endCall()
            stopSelf()
            return START_NOT_STICKY
        }

        val convIdStr = intent?.getStringExtra(EXTRA_CONVERSATION_ID)
        if (convIdStr == null) {
            Log.e(TAG, "onStartCommand 缺少 conversationId 参数, 无法启动通话")
            stopSelf()
            return START_NOT_STICKY
        }

        // 已经在跑同一个对话的通话: 不要重复 startCall, 只刷新前台通知
        if (_activeConversationId.value == convIdStr) {
            return START_NOT_STICKY
        }

        // 兜底: 已经在跑别的对话的通话, 防御性丢弃
        if (_activeConversationId.value != null && _activeConversationId.value != convIdStr) {
            Log.w(
                TAG,
                "已有通话 ${_activeConversationId.value} 在进行, 忽略新的 start 请求 $convIdStr"
            )
            return START_NOT_STICKY
        }

        try {
            conversationId = Uuid.parse(convIdStr)
        } catch (e: Exception) {
            Log.e(TAG, "conversationId 解析失败: $convIdStr", e)
            stopSelf()
            return START_NOT_STICKY
        }

        _activeConversationId.value = convIdStr
        registerAppLifecycle()
        aiInitiated = intent?.getBooleanExtra(EXTRA_AI_INITIATED, false) == true
        callRecordWritten = false
        adoptMessageId = null
        adoptBaseline = 0
        adoptPending = false
        greetingInProgress = false

        // 关键修复: 必须先同步调用 startForeground, 用一个初始状态的通知占位.
        // Android 要求 startForegroundService() 调用后 5 秒内必须调用 startForeground(),
        // 否则触发 ForegroundServiceDidNotStartInTimeException 崩溃.
        // 不能等 ASR/TTS 异步初始化完成后才调用, 真正的初始化放到下面的协程里做.
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(_uiState.value),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } catch (e: Exception) {
            Log.e(TAG, "startForeground 失败, conversationId=$conversationId", e)
            _activeConversationId.value = null
            stopSelf()
            return START_NOT_STICKY
        }

        serviceScope.launch {
            try {
                // 关键修复: 两个工厂函数现在是 suspend 函数, 会真正挂起等待
                // provider 设置完成后才返回实例, 消除了之前 controller 为 null 的竞态.
                asr = createCustomAsrState(applicationContext, httpClient, settingsStore)
                tts = createCustomTtsState(applicationContext, settingsStore)

                startCall()

                // AI 主动来电被接通: 让 AI 先开口 (她自己拨出的通话不触发)
                if (aiInitiated) {
                    launch { onAiCallAnswered() }
                } else {
                    launch { onUserCallConnected() }
                }

                // 订阅 uiState 变化, 实时刷新通知内容
                // 关键: 只在"通话状态/错误文案"实际变化时才重建通知 —
                // uiState 里的 amplitudes/字幕/转写字段每秒变化几十次,
                // 直接 collect 会导致通知风暴 (通知栏被高频刷新, 卡顿 + 耗电)
                launch {
                    uiState
                        .map { it.status to (it.errorMessage ?: "") }
                        .distinctUntilChanged()
                        .collect {
                            try {
                                val manager =
                                    getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                manager.notify(NOTIFICATION_ID, buildNotification(_uiState.value))
                            } catch (e: Exception) {
                                Log.e(TAG, "刷新通话通知失败", e)
                            }
                        }
                }

                // Service 自己订阅 asr.state, 同步振幅数据 + 捕获底层 ASR 错误
                launch {
                    asr.state.collect { asrState ->
                        // Speaking 期间振幅由 TTS 播放侧提供 (见下方 tts.audioAmplitude 订阅),
                        // 不再覆盖成 ASR 的旧数据 — 之前 AI 说话时音波冻住/乱跳就是这两路混用导致.
                        if (_uiState.value.status != VoiceCallStatus.Speaking) {
                            updateAmplitudes(asrState.amplitudes)
                        }
                        if (asrState.status == me.rerere.asr.ASRStatus.Error) {
                            val msg = asrState.errorMessage ?: "语音识别发生未知错误"
                            Log.e(TAG, "ASR 底层报错, conversationId=$conversationId, msg=$msg")
                            // 偶发网络抖动等瞬时错误: 在 Listening 状态下尝试自动重启 ASR,
                            // 不让整通通话卡死在 Error; 重启失败才真正进入 Error.
                            // 其他状态 (Speaking/Processing) 的 ASR 错误不打断对话流,
                            // 等回到 Listening 时 startListening() 会重启 ASR.
                            if (_uiState.value.status == VoiceCallStatus.Listening && !isMuted) {
                                val recovered = runCatching {
                                    resetAsrTranscript()
                                    asr.start { transcript ->
                                        onAsrTranscript(transcript)
                                    }
                                }.isSuccess
                                if (recovered) {
                                    Log.w(TAG, "ASR error auto-recovered: $msg")
                                    return@collect
                                }
                            }
                            _uiState.update {
                                it.copy(
                                    status = VoiceCallStatus.Error,
                                    errorMessage = "语音识别错误: $msg"
                                )
                            }
                        }
                    }
                }

                // 订阅 TTS 播放振幅: AI 说话时音波按正在播放的音频真实 RMS 起伏.
                // AudioPlayer 入队每个分片时预计算了 50ms 一窗的振幅表, 播放时按
                // currentPosition 实时吐出当前值, 这里滚动进 uiState.amplitudes
                // (32 条环形缓冲, 与 ASR 侧一致), 供 VoiceOrb / WaveformBars 使用.
                launch {
                    tts.audioAmplitude.collect { amp ->
                        if (_uiState.value.status == VoiceCallStatus.Speaking) {
                            _uiState.update {
                                it.copy(amplitudes = it.amplitudes.appendAmplitude(amp))
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "初始化语音通话失败, conversationId=$conversationId", e)
                _uiState.update {
                    it.copy(
                        status = VoiceCallStatus.Error,
                        errorMessage = "初始化失败: ${e.message}"
                    )
                }
            }
        }

        // 不用 START_STICKY: 通话被系统杀死不应该自动重启接着录音
        return START_NOT_STICKY
    }

    /**
     * 开始语音通话
     *
     * ASR 在整个通话期间持续录音 (不再像原来那样只在 Listening 状态开启).
     * 这里只调用一次 asr.start(), 作为整场通话唯一的录音启动点
     * (除非用户中途静音又取消).
     */
    fun startCall() {
        if (_uiState.value.status != VoiceCallStatus.Idle) return
        callSpeaksCantonese = false
        lastAssistantText = ""
        lastSpokenText = ""
        hasSentCurrentMessage = false
        ttsSentLength = 0
        lastMessageId = null
        isMuted = false

        _uiState.update {
            it.copy(
                status = VoiceCallStatus.Listening,
                userTranscript = "",
                errorMessage = null,
                isMuted = false,
                toolCallInfo = null,
                callStartTime = System.currentTimeMillis(),
                subtitleHistory = emptyList(),
            )
        }

        try {
            asr.start { transcript ->
                onAsrTranscript(transcript)
            }
        } catch (e: Exception) {
            Log.e(TAG, "启动 ASR 失败, conversationId=$conversationId", e)
            _uiState.update {
                it.copy(
                    status = VoiceCallStatus.Error,
                    errorMessage = "麦克风启动失败: ${e.message}"
                )
            }
            return
        }

        startVadDetection()
        startAsrMonitor()
        startConversationMonitor()
    }

    /**
     * AI 来电被接通:
     * - 发起来电的那轮生成还在跑 (工具调用后还在思考/输出): 接管它, 接通后新输出的话直接朗读;
     *   如果它最后没再输出文字, 再补一句轻量生成的开场白.
     * - 那轮已经结束: 轻量生成一句开场白 (不走工具, 不占聊天生成任务, 不会和主生成抢位置).
     */
    private suspend fun onAiCallAnswered() {
        runCatching { chatService.resetVoiceCallDeclineStreak(conversationId) }
        delay(300)
        val job = chatService.getGenerationJobStateFlow(conversationId).first()
        if (job != null && job.isActive) {
            adoptOngoingGeneration()
        } else {
            greetLight()
        }
    }

    /**
     * 她主动打过去: 他接起电话先开口 ("怎么突然给我打电话啦").
     * 如果聊天侧这时还在生成, 先等它结束 (最多 30 秒), 免得两轮抢位置;
     * 期间她已经先说话了就不抢.
     */
    private suspend fun onUserCallConnected() {
        runCatching { chatService.resetVoiceCallDeclineStreak(conversationId) }
        delay(600)
        withTimeoutOrNull(30_000L) {
            chatService.getGenerationJobStateFlow(conversationId)
                .first { it == null || !it.isActive }
        }
        delay(300)
        if (_uiState.value.status != VoiceCallStatus.Listening) return
        if (_uiState.value.userTranscript.isNotBlank()) return
        greetLight(userInitiated = true)
    }

    private fun adoptOngoingGeneration() {
        val st = _uiState.value
        if (st.status != VoiceCallStatus.Listening) return
        if (st.userTranscript.isNotBlank()) return

        val last = chatService.getConversationFlow(conversationId).value.currentMessages.lastOrNull()
        if (last?.role == MessageRole.ASSISTANT) {
            adoptMessageId = last.id
            adoptBaseline = extractVoiceText(last).length
        } else {
            adoptMessageId = null
            adoptBaseline = 0
        }
        adoptPending = true
        vadJob?.cancel()
        // 不设"旧消息守卫": 接管的就是这条消息本身, 靠 adoptBaseline 只取新文字
        preSendLastAssistantId = null
        lastMessageId = adoptMessageId
        ttsSentLength = 0
        lastAssistantText = ""
        translationCache.clear()
        _uiState.update {
            it.copy(
                status = VoiceCallStatus.Processing,
                assistantText = "",
                assistantTranslation = "",
                toolCallInfo = null,
            )
        }

        // 兜底: 那轮生成恰好在接管前一刻结束, generationDone 已经错过 → 不会再来.
        // 等它结束后 1.5 秒还没被处理, 就自己走一遍完成流程.
        serviceScope.launch {
            withTimeoutOrNull(180_000L) {
                chatService.getGenerationJobStateFlow(conversationId)
                    .first { it == null || !it.isActive }
            }
            delay(1500)
            if (adoptPending && _uiState.value.status != VoiceCallStatus.Idle) {
                Log.w(TAG, "adopt: generationDone missed, finishing manually")
                onGenerationDone()
            }
        }
    }

    /**
     * 轻量生成开场白并朗读. 文字会作为普通 AI 消息进聊天记录.
     */
    private fun greetLight(userInitiated: Boolean = false) {
        val st = _uiState.value
        if (st.status != VoiceCallStatus.Listening && st.status != VoiceCallStatus.Processing) return
        if (st.userTranscript.isNotBlank()) {
            if (st.status == VoiceCallStatus.Processing) startListening()
            return
        }

        vadJob?.cancel()
        greetingInProgress = true
        _uiState.update {
            it.copy(
                status = VoiceCallStatus.Processing,
                assistantText = "",
                assistantTranslation = "",
                toolCallInfo = null,
            )
        }
        greetJob?.cancel()
        greetJob = serviceScope.launch {
            try {
                val text = runCatching { chatService.generateVoiceCallGreeting(conversationId, userInitiated) }
                    .onFailure { Log.e(TAG, "开场白生成失败, conversationId=$conversationId", it) }
                    .getOrNull()
                    ?.trim()
                if (_uiState.value.status != VoiceCallStatus.Processing) return@launch
                if (text.isNullOrBlank()) {
                    startListening()
                    return@launch
                }
                // 朗读用原文 (带声音标签), 字幕用去掉标签的文字
                val subtitle = text.stripTtsMarkup().trim().ifBlank { text }
                val translation = if (_uiState.value.translationEnabled) {
                    runCatching { assembleTranslationFast(text) }.getOrDefault("")
                } else ""
                if (_uiState.value.status != VoiceCallStatus.Processing) return@launch
                _uiState.update {
                    it.copy(
                        status = VoiceCallStatus.Speaking,
                        assistantText = "",
                        assistantTranslation = "",
                        subtitleHistory = (it.subtitleHistory + me.rerere.rikkahub.ui.pages.voice.SubtitleEntry(
                            role = me.rerere.rikkahub.ui.pages.voice.SubtitleRole.Assistant,
                            text = subtitle,
                            translation = translation,
                            isAssistant = true,
                        )).takeLast(100),
                    )
                }
                tts.enqueueText(text)
                startInterruptDetection()
                waitForTtsToFinish()
                if (_uiState.value.status == VoiceCallStatus.Speaking) {
                    startListening()
                }
            } finally {
                greetingInProgress = false
            }
        }
    }

    /** 朗读用文字: 接管的那条消息去掉接通前已经有的部分 */
    private fun voiceTextOf(message: me.rerere.ai.ui.UIMessage): String {
        val text = extractVoiceText(message)
        return if (message.id == adoptMessageId && adoptBaseline > 0) {
            if (text.length > adoptBaseline) text.substring(adoptBaseline) else ""
        } else text
    }

    /**
     * 从别的状态切回 Listening 时复位状态 + VAD 计时器.
     * 不再调用 asr.stop()/asr.start() (ASR 现在贯穿全程).
     */
    private fun startListening(keepFromRaw: Int? = null) {
        tts.stop()
        ttsSentLength = 0
        lastAssistantText = ""
        lastMessageId = null
        hasSentCurrentMessage = false
        translationCache.clear()
        translationJob?.cancel()

        _uiState.update {
            it.copy(
                status = VoiceCallStatus.Listening,
                userTranscript = if (keepFromRaw != null)
                    rawAsrTranscript.substring(keepFromRaw.coerceIn(0, rawAsrTranscript.length)) else "",
                assistantTranslation = "",
                errorMessage = null,
                toolCallInfo = null
            )
        }

        // 清空 ASR 内部累积的转写文本.
        // ASR 贯穿全程不重启, 但每一轮对话开始时必须把上一轮的文字清掉,
        // 否则 publishTranscript 会把历史一起拼出来 (说"2"显示"12").
        // 打断进来的: 不清, 只跳过打断前的回声, 保住她已经说出的字.
        if (keepFromRaw != null) {
            asrDropPrefix = keepFromRaw.coerceIn(0, rawAsrTranscript.length)
        } else {
            resetAsrTranscript()
        }

        // 停止"打断检测"协程 (Speaking 状态才需要它)
        interruptDetectJob?.cancel()

        // 重启 ASR: 非流式 ASR (SiliconFlow) 是“录一段→停”的一次性模式,
        // AI 说完话回到 Listening 时它已停, 不重启则音波球不动、说话发不出去.
        // 流式 ASR 的 start() 有 isRecording 守卫, 重复调用无副作用.
        if (!isMuted) {
            runCatching {
                asr.start { transcript ->
                    onAsrTranscript(transcript)
                }
            }.onFailure { Log.e(TAG, it.toString(), it) }
        }

        startVadDetection()
    }

    /**
     * VAD: 检测用户停顿后自动发送 (仅 Listening 状态生效).
     *
     * 优化: 更快的响应时间, 更灵敏的检测.
     * 阈值参数 (800ms / 2 字符 / 2 秒音量超时) 保持不变, 不要动.
     */
    private fun startVadDetection() {
        vadJob?.cancel()
        vadJob = serviceScope.launch {
            var lastTranscript = ""
            var silenceStartTime: Long = 0L
            var lastAmplitudeTime: Long = System.currentTimeMillis()
            val silenceThresholdMs = 1500L
            val minTranscriptLength = 1 // 降低到 1, 避免短回复发不出去
            val amplitudeTimeoutMs = 3000L
            val maxListenMs = 120_000L // 最长听 2 分钟, 避免 ASR 异常时永远卡在 Listening
            val vadStartTime = System.currentTimeMillis()

            while (true) {
                delay(100)
                if (_uiState.value.status != VoiceCallStatus.Listening) break
                if (isMuted) continue // 静音期间不检测, 也不发送
                if (!_uiState.value.autoSendEnabled) continue

                val currentTranscript = _uiState.value.userTranscript
                val amplitudes = _uiState.value.amplitudes
                val recentAmplitude = amplitudes.takeLast(3).average().toFloat()

                // 检测音量活动 - 如果有声音就重置计时
                if (recentAmplitude > 0.05f) {
                    lastAmplitudeTime = System.currentTimeMillis()
                }

                if (currentTranscript != lastTranscript) {
                    // 转写还在变化, 重置静音计时
                    lastTranscript = currentTranscript
                    silenceStartTime = 0L
                } else if (currentTranscript.length >= minTranscriptLength) {
                    // 转写稳定且有内容, 开始/继续计时
                    if (silenceStartTime == 0L) {
                        silenceStartTime = System.currentTimeMillis()
                    }
                    val silentFor = System.currentTimeMillis() - silenceStartTime
                    val amplitudeSilentFor = System.currentTimeMillis() - lastAmplitudeTime

                    // 触发条件: 转写稳定且静音足够, 或音量持续低迷
                    if (silentFor >= silenceThresholdMs || amplitudeSilentFor >= amplitudeTimeoutMs) {
                        Log.d(
                            TAG,
                            "VAD triggered auto-send: $currentTranscript (silentFor=$silentFor, ampSilent=$amplitudeSilentFor)"
                        )
                        sendCurrentMessage()
                        break
                    }
                }

                // 超时保护: 听了 2 分钟还没触发, 重置 ASR 重来
                if (System.currentTimeMillis() - vadStartTime > maxListenMs) {
                    Log.w(TAG, "VAD max listen time exceeded, resetting ASR")
                    resetAsrTranscript()
                    _uiState.update { it.copy(userTranscript = "") }
                    break
                }
            }
        }
    }

    /**
     * 发送当前转写的消息.
     * 不再调用 asr.stop() (ASR 要持续跑到整场通话结束).
     */
    private fun sendCurrentMessage() {
        val transcript = _uiState.value.userTranscript.trim()
        vadJob?.cancel()

        if (transcript.isBlank()) {
            // 没有有效内容, 回到监听
            startListening()
            return
        }

        _uiState.update {
            it.copy(
                status = VoiceCallStatus.Processing,
                assistantText = "",
                assistantTranslation = "",
                toolCallInfo = null,
                subtitleHistory = (it.subtitleHistory + me.rerere.rikkahub.ui.pages.voice.SubtitleEntry(
                    role = me.rerere.rikkahub.ui.pages.voice.SubtitleRole.User,
                    text = transcript,
                    isAssistant = false,
                )).takeLast(100),
            )
        }
        ttsSentLength = 0
        lastAssistantText = ""
        lastMessageId = null
        translationCache.clear()
        // 记录发送前的最后一条 AI 消息 id, 供生成完成后校验本轮是否有新回复
        preSendLastAssistantId = chatService.getConversationFlow(conversationId).value
            .currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id

        try {
            chatService.sendMessage(
                conversationId,
                listOf(UIMessagePart.Text(transcript))
            )
        } catch (e: Exception) {
            Log.e(
                TAG,
                "发送消息失败, conversationId=$conversationId, transcript=$transcript",
                e
            )
            _uiState.update {
                it.copy(
                    status = VoiceCallStatus.Error,
                    errorMessage = "发送失败: ${e.message}"
                )
            }
        }
    }

    /**
     * 监听对话流变化, 实现:
     * 1. 流式 TTS (检测到新句子即朗读)
     * 2. AI 开始输出时立即进入 Speaking 状态, 让用户可以打断
     * 3. AI 回复完成后回到 Listening
     */
    private fun startConversationMonitor() {
        conversationMonitorJob?.cancel()
        conversationMonitorJob = serviceScope.launch {
            conversation.collect { conv ->
                if (_uiState.value.status != VoiceCallStatus.Processing &&
                    _uiState.value.status != VoiceCallStatus.Speaking &&
                    _uiState.value.status != VoiceCallStatus.Working
                ) return@collect
                // 开场白由通话服务自己朗读, 这里不重复念
                if (greetingInProgress) return@collect

                val lastMessage = conv.currentMessages.lastOrNull()
                if (lastMessage?.role != MessageRole.ASSISTANT) return@collect
                // 还是发送前的那条旧 AI 消息 (AI 先开口时没有新的用户消息垫在中间): 不朗读
                if (lastMessage.id == preSendLastAssistantId) return@collect

                // 检测消息切换: 工具调用后可能产生新的 ASSISTANT 消息
                if (lastMessage.id != lastMessageId) {
                    lastMessageId = lastMessage.id
                    ttsSentLength = 0
                    lastAssistantText = ""
                }

                val currentText = voiceTextOf(lastMessage)

                // 检测工具调用状态:
                // - ToolCall: AI 正在生成工具调用 (流式过程中)
                // - Tool: 工具已创建但未执行完 (isExecuted = false)
                val pendingToolCall = lastMessage.parts
                    .filterIsInstance<UIMessagePart.ToolCall>()
                    .firstOrNull()
                val pendingTool = lastMessage.getTools().firstOrNull { !it.isExecuted }
                val toolInfo = pendingToolCall?.toolName ?: pendingTool?.toolName
                if (toolInfo != null) {
                    _uiState.update {
                        it.copy(
                            toolCallInfo = "正在使用工具：$toolInfo...",
                            status = VoiceCallStatus.Working,
                        )
                    }
                } else if (_uiState.value.toolCallInfo != null) {
                    // 工具调用完成, 清除提示, 恢复到 Processing 等待文本
                    _uiState.update {
                        it.copy(
                            toolCallInfo = null,
                            status = VoiceCallStatus.Processing,
                        )
                    }
                }

                // 更新 UI 显示的 AI 回复
                _uiState.update { it.copy(assistantText = currentText) }

                // 流式翻译: 检测英文并翻译为中文
                maybeTranslate(currentText)

                // 流式 TTS: 只朗读新增的部分
                if (currentText.length > ttsSentLength) {
                    val newText = currentText.substring(ttsSentLength)
                    // 按句子分割, 朗读完整句子
                    val sentences = extractCompleteSentences(newText)
                    // 批量发送: 把多个句子合并成一次 enqueueText, 减少网络请求次数, 降低卡顿
                    if (sentences.isNotEmpty()) {
                        val batchedText = sentences.filter { it.isNotBlank() }.joinToString("")
                        if (batchedText.isNotBlank()) {
                            tts.enqueueText(batchedText)
                            Log.d(TAG, "Streaming TTS (batched ${sentences.size} sentences): $batchedText")
                        }
                    }
                    ttsSentLength = currentText.length - getPendingRemainder(newText).length
                }

                // 一旦 AI 有内容输出, 立即切换到 Speaking 状态
                // 这样用户随时可以打断, UI 反馈更即时
                if ((_uiState.value.status == VoiceCallStatus.Processing ||
                        _uiState.value.status == VoiceCallStatus.Working) &&
                    currentText.isNotBlank()
                ) {
                    _uiState.update { it.copy(status = VoiceCallStatus.Speaking) }
                    startInterruptDetection()
                }

                lastAssistantText = currentText
            }
        }

        // 监听生成完成 -> 等待 TTS 播放完成 -> 回到 Listening
        speakingMonitorJob?.cancel()
        speakingMonitorJob = serviceScope.launch {
            chatService.generationDoneFlow.collect { convId ->
                if (convId != conversationId) return@collect
                onGenerationDone()
            }
        }
    }

    /**
     * 检测 AI 文本是否包含英文, 如果包含则翻译为中文.
     *
     * 句子级缓存策略: 按完整句子切分, 已翻译过的句子直接复用缓存,
     * 只把"新增的完整句子"送去翻译. 这样流式期间已显示的译文不再变化,
     * 消除整段重译导致的字幕回跳/闪烁.
     */
    private fun maybeTranslate(rawText: String) {
        if (rawText.isBlank()) return
        if (!_uiState.value.translationEnabled) return
        // 先剥掉 TTS 标记 ((breath)/<#0.3#> 等):
        // 1) 防止 "(breath)" 里的英文字母误触发翻译
        // 2) 防止标记混进译文
        val text = rawText.stripTtsMarkup()
        if (text.isBlank()) return
        // 含英文或粤语才翻译 (这通电话说过粤语就每句都翻), 普通话不动
        if (!needsCallTranslation(text)) {
            if (_uiState.value.assistantTranslation.isNotBlank()) {
                _uiState.update { it.copy(assistantTranslation = "") }
            }
            return
        }
        // 只处理完整句子 (与 TTS 的断句一致), 未完成的尾巴等下一次
        val sentences = extractCompleteSentences(text)
        if (sentences.isEmpty()) return

        val newSentences = sentences.filter { !translationCache.containsKey(it) }
        if (newSentences.isEmpty()) {
            // 全部命中缓存: 直接拼装显示, 不发请求
            updateTranslationFromCache(sentences)
            return
        }

        translationJob?.cancel()
        translationJob = serviceScope.launch(Dispatchers.IO) {
            try {
                for (sentence in newSentences) {
                    val translated = translateTextSync(sentence)
                    if (translated.isNotBlank()) {
                        translationCache[sentence] = translated
                    }
                }
                updateTranslationFromCache(sentences)
            } catch (e: Exception) {
                Log.e(TAG, "翻译失败", e)
            }
        }
    }

    /** 用缓存把当前所有完整句子的译文拼装出来, 写入实时字幕 */
    private fun updateTranslationFromCache(sentences: List<String>) {
        val assembled = sentences.joinToString("") { s ->
            translationCache[s] ?: if (!needsCallTranslation(s)) s.trim() else ""
        }
        if (assembled.isNotBlank() && _uiState.value.assistantTranslation != assembled) {
            _uiState.update { it.copy(assistantTranslation = assembled) }
        }
    }

    private suspend fun onGenerationDone() {
        // 开场白自己管朗读和状态, 这期间别的生成完成事件不处理
        if (greetingInProgress) return
        val wasAdopting = adoptPending
        adoptPending = false
        val st = _uiState.value.status
        // 已挂断/已出错: 什么都不用做
        if (st == VoiceCallStatus.Idle || st == VoiceCallStatus.Error) return
        // 用户已打断回 Listening: 生成内容仍记入字幕历史, 但不再播放/切换状态
        val interrupted = st == VoiceCallStatus.Listening

        // 从会话状态直接读取最终 AI 文本 (数据源),
        // 避免 conversationMonitor 还没消费完最后一次发射时读 _uiState.assistantText
        // 拿到半截文本的竞态
        val finalMessage = chatService.getConversationFlow(conversationId).value.currentMessages
            .lastOrNull { it.role == MessageRole.ASSISTANT }

        // 新回复守卫: 最后一条 AI 消息还是发送前的那条 → 本轮生成失败/没有产出,
        // 不能把上一轮的旧回复再朗读/再进字幕历史一遍
        if (finalMessage != null && finalMessage.id == preSendLastAssistantId) {
            Log.w(TAG, "Generation finished without new assistant message, skip replay")
            if (!interrupted) startListening()
            return
        }

        val finalText = if (finalMessage != null) {
            voiceTextOf(finalMessage).trim()
        } else {
            _uiState.value.assistantText.trim()
        }

        // 取消流式翻译协程, 防止它在我们清空字段后又写回 assistantTranslation
        translationJob?.cancel()

        if (finalText.isBlank() && wasAdopting && !interrupted) {
            // 接管的那轮在接通后没再说话 (比如只是思考完/调完工具就结束了): 补一句开场白
            greetLight()
            return
        }

        if (finalText.isBlank()) {
            // 空回复 (生成失败/被跳过): 不进历史不朗读, 直接回到 Listening,
            // 避免生成失败后永远卡在 Processing/Speaking
            if (!interrupted) startListening()
            return
        }

        // 等 conversationMonitor 追上最终文本 (最多 2 秒):
        // monitor 消费最终发射时若发生"消息 id 切换"会重置 ttsSentLength=0,
        // 若在它处理前抢先补发, 会导致同一全文被 enqueue 两遍 (重复读 bug 的根因)
        var waited = 0
        while (_uiState.value.assistantText.trim() != finalText && waited < 20) {
            if (_uiState.value.status == VoiceCallStatus.Listening) break // 已被打断
            delay(100)
            waited++
        }

        // 翻译快速路径: 流式期间句子级缓存已翻译过完整句子, 直接拼装;
        // 只有没翻译过的句子才走网络 (通常是最后一句), 避免整个最终翻译
        // 阻塞朗读好几秒
        val finalTranslation = if (!interrupted && _uiState.value.translationEnabled) {
            assembleTranslationFast(finalText)
        } else ""

        // 将 AI 回复加入字幕历史 (带完整翻译), 同时清空实时字幕字段,
        // 避免历史条目和 LiveSubtitle 同时显示同一份内容导致重复.
        _uiState.update {
            it.copy(
                subtitleHistory = (it.subtitleHistory + me.rerere.rikkahub.ui.pages.voice.SubtitleEntry(
                    role = me.rerere.rikkahub.ui.pages.voice.SubtitleRole.Assistant,
                    text = finalText.stripTtsMarkup().trim().ifBlank { finalText },
                    translation = finalTranslation,
                    isAssistant = true,
                )).takeLast(100),
                assistantText = "",
                assistantTranslation = "",
            )
        }

        if (interrupted) return // 用户已打断: 文本记入历史即可, 不再朗读

        if (finalText.length > ttsSentLength) {
            val remaining = finalText.substring(ttsSentLength)
            if (remaining.isNotBlank()) {
                tts.enqueueText(remaining)
            }
        }
        // 无论是否发送, 都标记为已全部朗读, 防止重复
        ttsSentLength = finalText.length

        _uiState.update { it.copy(status = VoiceCallStatus.Speaking) }
        startInterruptDetection()
        waitForTtsToFinish()

        // 回到监听
        if (_uiState.value.status == VoiceCallStatus.Speaking) {
            startListening()
        }
    }

    /**
     * 最终翻译的快速路径: 复用流式期间的句子级翻译缓存拼装完整译文,
     * 只对缓存未覆盖的句子 (通常是最后一句) 发起网络翻译.
     */
    private suspend fun assembleTranslationFast(finalText: String): String {
        if (finalText.isBlank()) return ""
        // 和流式翻译一致: 先去掉 TTS 标记, 英文或粤语都要翻 (之前只认英文, 粤语字幕没有译文)
        val clean = finalText.stripTtsMarkup()
        if (!needsCallTranslation(clean)) return ""
        // 最后没有句号的尾巴也要算进来, 否则整句漏译
        val sentences = extractCompleteSentences(clean).toMutableList()
        val tail = clean.substring(sentences.sumOf { it.length }.coerceAtMost(clean.length)).trim()
        if (tail.isNotBlank()) sentences.add(tail)
        if (sentences.isEmpty()) return ""
        val missing = sentences.filter { needsCallTranslation(it) && !translationCache.containsKey(it) }
        for (sentence in missing) {
            val translated = runCatching { translateTextSync(sentence) }.getOrDefault("")
            if (translated.isNotBlank()) translationCache[sentence] = translated
        }
        // 单句不含粤语/英文 (本来就是普通话) 或翻译失败: 用原句, 不再整句消失
        return sentences.joinToString("") { s -> translationCache[s] ?: s.trim() }
    }

    /**
     * 同步翻译文本 (挂起等待结果).
     * 用于生成完成后把完整翻译存入字幕历史.
     */
    private suspend fun translateTextSync(text: String): String {
        val clean = text.stripTtsMarkup()
        if (clean.isBlank() || !needsCallTranslation(clean)) return ""
        return try {
            val settings = settingsStore.settingsFlow.first()
            val translateModel = settings.findModelById(settings.translateModeId)
            val isQwenMt = translateModel != null &&
                me.rerere.ai.registry.ModelRegistry.QWEN_MT.match(translateModel.modelId)
            // 通话字幕固定译成简体中文普通话书面语: 不用设置里的通用翻译提示词
            // (通用提示词只写 target_lang, 目标写成"中文"/"zh"时模型常把粤语原样返回).
            // Qwen MT 只认语言名, 仍用 Chinese.
            suspend fun translateOnce(strict: Boolean): String {
                var result = ""
                val s2 = if (isQwenMt) settings else settings.copy(
                    translatePrompt = if (strict) CALL_SUBTITLE_PROMPT_STRICT else CALL_SUBTITLE_PROMPT
                )
                chatService.translateTextFlow(
                    settings = s2,
                    sourceText = clean,
                    targetLanguage = java.util.Locale.SIMPLIFIED_CHINESE,
                ).collect { translated -> result = translated }
                return cleanSubtitleTranslation(result)
            }
            var out = translateOnce(strict = false)
            // 不许原样返回粤语: 译文还是原文 / 还带粤语特征, 用更严格的提示词再来一次
            if (clean.hasCantonese() && (sameText(out, clean) || out.hasCantonese() || out.isBlank())) {
                if (!isQwenMt) {
                    val retry = try {
                        translateOnce(strict = true)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        ""
                    }
                    if (retry.isNotBlank()) out = retry
                }
                // 还不行: 本地按常用词替换, 至少别整句粤语
                if (out.isBlank() || sameText(out, clean) || out.hasCantonese()) {
                    out = cantoneseToMandarinFallback(if (out.isBlank() || sameText(out, clean)) clean else out)
                }
            }
            out
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "同步翻译失败", e)
            // 网络失败也不要原样显示粤语
            if (clean.hasCantonese()) cantoneseToMandarinFallback(clean) else ""
        }
    }

    private fun sameText(a: String, b: String): Boolean {
        fun norm(x: String) = x.filter { it.isLetterOrDigit() }
        return norm(a) == norm(b)
    }

    /** 去掉模型可能带回来的标签/引号 */
    private fun cleanSubtitleTranslation(raw: String): String = raw
        .replace(Regex("</?source_text>"), "")
        .replace(Regex("</?translation>"), "")
        .trim()
        .trim('"', '“', '”', '「', '」')
        .trim()

    private suspend fun waitForTtsToFinish() {
        // 阶段 1: 等待 TTS 开始播放 (最多 10 秒, 给网络合成留足时间)
        val waitStart = System.currentTimeMillis()
        while (!tts.isSpeaking.value && System.currentTimeMillis() - waitStart < 10_000) {
            // 等待期间被用户打断/挂断 (状态离开 Speaking): 直接退出
            if (_uiState.value.status != VoiceCallStatus.Speaking) return
            // 流式期间内容已全部播完 (worker 退出并上报 Ended): 立即结束,
            // 不再傻等 10 秒才回 Listening
            if (tts.playbackState.value.status == me.rerere.tts.model.PlaybackStatus.Ended) {
                Log.d(TAG, "TTS already ended before waiting, skip waiting")
                return
            }
            delay(100)
        }
        if (!tts.isSpeaking.value) {
            // 10 秒内完全没有开始播放: 没有可播内容或合成彻底失败,
            // 快速退出 — 否则会一路空转到 90 秒硬超时, 把通话卡死在 Speaking
            Log.d(TAG, "TTS never started within 10s, skip waiting")
            return
        }

        // 阶段 2: 等待 TTS 播放完成
        // 核心策略: 监听 playbackState 的状态变化, 而不是靠固定超时
        // - Playing / Buffering: 正在播放或缓冲中, 继续等
        // - Ended: 播放完成, 正常退出
        // - Error: 播放出错, 退出
        // - Idle: 如果之前播放过然后变 Idle, 说明完成了
        // 超时兜底: 90 秒硬截止 (超长回复 + 网络慢)
        val hardDeadlineMs = 90_000L
        val startTime = System.currentTimeMillis()
        var hasStartedPlaying = false
        // 播放器队列暂时播空 (下一句还在合成) 也会报 Ended/Idle, 之前一看到就收尾,
        // 读到一半就停了转成"在听你说". 现在要求 TTS 整体不再工作且持续 800ms 才算播完.
        var quietSince = 0L
        fun reallyDone(): Boolean {
            if (tts.isSpeaking.value) { quietSince = 0L; return false }
            val now = System.currentTimeMillis()
            if (quietSince == 0L) quietSince = now
            return now - quietSince >= 800
        }

        while (true) {
            // 播放期间被用户打断/挂断 (状态离开 Speaking): 直接退出
            if (_uiState.value.status != VoiceCallStatus.Speaking) return

            val status = tts.playbackState.value.status

            when (status) {
                me.rerere.tts.model.PlaybackStatus.Playing,
                me.rerere.tts.model.PlaybackStatus.Buffering -> {
                    hasStartedPlaying = true
                    quietSince = 0L
                }
                me.rerere.tts.model.PlaybackStatus.Ended,
                me.rerere.tts.model.PlaybackStatus.Error -> {
                    // 播放完成或出错: 确认后面没有还在合成的句子再收尾
                    if (reallyDone()) {
                        Log.d(TAG, "TTS finished with status: $status")
                        break
                    }
                }
                me.rerere.tts.model.PlaybackStatus.Idle -> {
                    if (hasStartedPlaying && reallyDone()) {
                        // 之前播放过, 现在变 Idle 且不再有待播内容 → 播完了
                        Log.d(TAG, "TTS finished (Idle after playing)")
                        break
                    }
                    // 还没开始播放, 继续等
                }
                me.rerere.tts.model.PlaybackStatus.Paused -> {
                    // 暂停状态, 等待恢复
                }
            }

            // 硬截止兜底
            if (System.currentTimeMillis() - startTime > hardDeadlineMs) {
                Log.w(TAG, "TTS playback exceeded ${hardDeadlineMs}ms, force stopping")
                break
            }
            delay(150)
        }

        // 不在这里调用 tts.stop() — 让 startListening() 负责清理 TTS 状态,
        // 避免在 TTS 还有残余音频时被强制截断.
    }

    /**
     * 从消息中提取纯文本用于语音朗读.
     * 不使用 toText() 的 \n 分隔符, 因为 \n 会被 extractCompleteSentences
     * 当作句子结尾, 导致 ttsSentLength 跟踪错位, 产生重复朗读.
     */
    private fun extractVoiceText(message: me.rerere.ai.ui.UIMessage): String {
        return message.parts
            .filterIsInstance<UIMessagePart.Text>()
            .joinToString("") { it.text }
    }

    /**
     * 从增量文本中提取完整的句子 (以句号/问号/感叹号结尾, 不含换行)
     */
    private fun extractCompleteSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (i in text.indices) {
            val char = text[i]
            current.append(char)
            if (isSentenceEnd(text, i)) {
                // 只 trim 句尾, 保留前导空格: 英文句间空格是 TTS 自然停顿的依据,
                // 全 trim 会把 "Hello. World." 拼成 "Hello.World." 连读
                val sentence = current.toString().trimEnd()
                if (sentence.isNotBlank()) {
                    result.add(sentence)
                }
                current.clear()
            }
        }
        // 保存未完成的部分 (不朗读, 等下次)
        return result
    }

    /**
     * 判断 index 处字符是否为句子结束符.
     * 英文句点在数字之间 (小数/版本号 "3.14" "v1.2") 不视为句子结束,
     * 否则 "现在是3.14" 会被断成 "现在是3." + "14..." 播报错乱.
     */
    private fun isSentenceEnd(text: String, index: Int): Boolean {
        val char = text[index]
        if (char != '。' && char != '？' && char != '！' &&
            char != '.' && char != '?' && char != '!'
        ) return false
        if (char == '.' && index > 0 && index < text.length - 1) {
            if (text[index - 1].isDigit() && text[index + 1].isDigit()) return false
        }
        return true
    }

    /**
     * 获取增量文本中未形成完整句子的剩余部分
     */
    private fun getPendingRemainder(text: String): String {
        for (i in text.indices.reversed()) {
            if (isSentenceEnd(text, i)) {
                return if (i < text.length - 1) text.substring(i + 1) else ""
            }
        }
        return text
    }

    /**
     * Speaking 状态下的打断检测.
     *
     * 与 startVadDetection (判断"该发送了") 职责不同:
     * 这里只关心"用户是否开始说话了", 一旦检测到就立即打断, 不等静音判断.
     *
     * 用比 Listening 状态更高的音量阈值 (0.15f vs 0.05f), 降低被 AI 自己声音误触发的概率.
     * 残留风险: AEC 不是 100% 完美, 外放音量很大或低端机型硬件 AEC 差时仍可能误触发,
     * 后续可加音量差阈值调优, 但不阻塞现在的实现.
     */
    private fun startInterruptDetection() {
        interruptDetectJob?.cancel()
        interruptDetectJob = serviceScope.launch {
            var baselineRaw = rawAsrTranscript.length
            while (true) {
                delay(150)
                if (_uiState.value.status != VoiceCallStatus.Speaking) break
                if (isMuted) continue // 静音期间不判断打断

                val currentTranscript = rawAsrTranscript
                // 注意: Speaking 期间 uiState.amplitudes 是 TTS 自己的播放音量, 不能拿来判断
                // "她在说话" — 之前用它 >0.15 判打断, AI 声音一大就把自己掐断了.
                // 只看 ASR 转写: 新增至少 4 个字, 且不是 AI 自己声音的回声 (外放时麦克风会收到).
                if (currentTranscript.length < baselineRaw) {
                    baselineRaw = currentTranscript.length
                    continue
                }
                val newPart = currentTranscript.substring(baselineRaw)
                    .filter { !it.isWhitespace() && it !in "，。！？、,.!?…~" }
                if (newPart.length < 4) continue
                val spoken = buildString {
                    append(_uiState.value.assistantText)
                    _uiState.value.subtitleHistory.lastOrNull { it.isAssistant }?.let { append(it.text) }
                }.stripTtsMarkup()
                val echoRatio = newPart.count { spoken.contains(it) }.toFloat() / newPart.length
                if (echoRatio >= 0.6f) {
                    // 是回声: 挪过去, 后面她真说话时只看新增部分
                    baselineRaw = currentTranscript.length
                    continue
                }

                if (newPart.isNotEmpty()) {
                    Log.d(
                        TAG,
                        "检测到用户打断: transcript=$currentTranscript, echoRatio=$echoRatio"
                    )
                    interruptSpeaking(keepFromRaw = baselineRaw)
                    break
                }
            }
        }
    }

    /**
     * 用户打断 AI 说话 (Barge-in).
     * 不再调用 asr.start() (ASR 一直是开着的), 只做状态切换 + cancel 协程.
     *
     * 注意: 不能 cancel speakingMonitorJob — 它负责监听后续每一轮生成完成的
     * generationDoneFlow. 旧实现一旦打断过一次, 后面所有轮次的"生成完成→等播放→
     * 回 Listening"流程就永久失效, 通话会卡死. 打断只需:
     * 1) 状态切回 Listening (waitForTtsToFinish 检测到状态离开 Speaking 会自行退出);
     * 2) 停掉打断检测协程.
     */
    fun interruptSpeaking(keepFromRaw: Int? = null) {
        if (_uiState.value.status != VoiceCallStatus.Speaking) return
        interruptDetectJob?.cancel()
        startListening(keepFromRaw)
    }

    /**
     * 监听 ASR 状态 (用于非流式 ASR 如 SiliconFlow).
     * 当 ASR 从 Recording -> Idle 且转写不为空时, 立即发送.
     *
     * 加了 !isMuted 判断, 避免静音操作本身触发的 Recording→非Recording 跳变被误判成"该发送了".
     */
    private fun startAsrMonitor() {
        asrMonitorJob?.cancel()
        asrMonitorJob = serviceScope.launch {
            var wasRecording = false
            asr.state.collect { asrState ->
                val isRecording = asrState.isRecording

                // 检测到从 Recording 变为非 Recording
                if (wasRecording && !isRecording && !isMuted && _uiState.value.status == VoiceCallStatus.Listening) {
                    val transcript = asrState.transcript.trim()
                    if (transcript.isNotEmpty() && _uiState.value.autoSendEnabled) {
                        Log.d(TAG, "ASR monitor: Auto-send after ASR completed: $transcript")
                        sendCurrentMessage()
                    } else {
                        // 转写为空(没说话/未识别到): 非流式 ASR (SiliconFlow)
                        // 此时已停在 Idle, 不重启的话音波球不动、下一句说话发不出去.
                        // 流式 ASR 的 start() 有 isRecording 守卫, 重复调用无副作用.
                        if (!isMuted && _uiState.value.status == VoiceCallStatus.Listening) {
                            runCatching {
                                asr.start { t -> onAsrTranscript(t) }
                            }.onFailure { Log.e(TAG, it.toString(), it) }
                        }
                    }
                }

                wasRecording = isRecording
            }
        }
    }

    /**
     * 切换静音. 在任何状态下都要能生效/取消, 不再判断 status.
     * 静音 = 模型听不到; 取消静音 = 不管 Listening 还是 Speaking 都重新开始监听.
     */
    fun toggleMute() {
        isMuted = !isMuted
        _uiState.update { it.copy(isMuted = isMuted) }

        try {
            if (isMuted) {
                asr.stop()
            } else {
                // 不管当前是 Listening 还是 Speaking, 取消静音都要重新开始监听
                asr.start { transcript ->
                    onAsrTranscript(transcript)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "切换静音状态失败, isMuted=$isMuted", e)
            _uiState.update { it.copy(errorMessage = "麦克风切换失败: ${e.message}") }
        }
    }

    /**
     * 切换自动发送模式. UI 上不再挂载按钮, 但保留方法 (autoSendEnabled 字段仍在用).
     */
    fun toggleAutoSend() {
        _uiState.update { it.copy(autoSendEnabled = !it.autoSendEnabled) }
    }

    /**
     * 切换字幕翻译开关 (关闭后不再调用翻译接口, 省流量/提速)
     */
    fun toggleTranslation() {
        _uiState.update { it.copy(translationEnabled = !it.translationEnabled) }
        if (!_uiState.value.translationEnabled) {
            // 关闭时清掉已有译文
            _uiState.update { it.copy(assistantTranslation = "") }
            translationJob?.cancel()
        }
    }

    /**
     * 切换外放 (扬声器/听筒). 默认外放开着 (与媒体流默认路由一致),
     * 关闭后 TTS 音频改走听筒 (USAGE_VOICE_COMMUNICATION), 更私密.
     */
    fun toggleSpeaker() {
        val next = !_uiState.value.speakerOn
        _uiState.update { it.copy(speakerOn = next) }
        runCatching { tts.setSpeakerphone(next) }
            .onFailure { Log.e(TAG, "切换外放失败", it) }
    }

    /**
     * 重播指定文字的语音 (字幕历史的"重播语音"按钮).
     * 用 replay (跳过去重, 已播过的句子也要再播), 播完后自动回到 Listening.
     */
    fun replayText(text: String) {
        if (text.isBlank()) return
        // 生成进行中不允许重播: 强切 Speaking 会破坏状态机
        // (正常轮次的收尾逻辑依赖 status 流转)
        val st = _uiState.value.status
        if (st == VoiceCallStatus.Processing || st == VoiceCallStatus.Working) return
        tts.replay(text)
        _uiState.update { it.copy(status = VoiceCallStatus.Speaking) }
        startInterruptDetection()
        // 播放期间等待, 播完/被打断后回到 Listening
        // (旧实现不等待, 播完后永远停在 Speaking, 只能靠用户手动打断)
        serviceScope.launch {
            waitForTtsToFinish()
            if (_uiState.value.status == VoiceCallStatus.Speaking) {
                startListening()
            }
        }
    }

    /**
     * 挂断 / 结束通话.
     * 额外复位 _activeConversationId 和移除前台通知.
     */
    fun endCall() {
        writeCallRecordOnce()
        greetJob?.cancel()
        greetingInProgress = false
        adoptPending = false
        vadJob?.cancel()
        speakingMonitorJob?.cancel()
        conversationMonitorJob?.cancel()
        asrMonitorJob?.cancel()
        interruptDetectJob?.cancel()
        asr.stop()
        tts.stop()
        _uiState.update {
            it.copy(status = VoiceCallStatus.Idle, toolCallInfo = null)
        }
        _activeConversationId.value = null
        unregisterAppLifecycle()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Log.e(TAG, "stopForeground 失败", e)
        }
    }

    /**
     * 挂断时在聊天里写一条通话记录 ("通话时长 mm:ss"), 并让 AI 用文字接一句.
     * 记录显示在发起方一侧: AI 来电 = AI 侧, 她拨出 = 她这侧.
     * 只写一次; 通话没真正开始 (callStartTime = 0) 不写.
     */
    private fun writeCallRecordOnce() {
        if (callRecordWritten) return
        if (!::conversationId.isInitialized) return
        val state = _uiState.value
        if (state.status == VoiceCallStatus.Idle || state.callStartTime <= 0L) return
        callRecordWritten = true
        val durationMs = System.currentTimeMillis() - state.callStartTime
        try {
            chatService.notifyVoiceCallEnded(conversationId, durationMs, aiInitiated)
        } catch (e: Exception) {
            Log.e(TAG, "写入通话记录失败, conversationId=$conversationId", e)
        }
    }

    /**
     * 更新振幅数据 (供 UI 动画使用)
     */
    fun updateAmplitudes(amplitudes: List<Float>) {
        _uiState.update { it.copy(amplitudes = amplitudes) }
    }

    /**
     * 构建通话通知. 通话中这种更醒目、带操作按钮的通知.
     */
    private fun buildNotification(state: VoiceCallUiState): android.app.Notification {
        val contentText = when (state.status) {
            VoiceCallStatus.Listening -> "正在聆听..."
            VoiceCallStatus.Processing -> "正在思考..."
            VoiceCallStatus.Working -> "正在使用工具..."
            VoiceCallStatus.Speaking -> "正在说话..."
            VoiceCallStatus.Error -> state.errorMessage ?: "通话出错"
            VoiceCallStatus.Idle -> "通话中"
        }

        // 点击通知本体: 回到 RouteActivity 并导航到 VoiceCallPage
        val contentIntent = PendingIntent.getActivity(
            this,
            conversationId.hashCode(),
            Intent(this, RouteActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("openVoiceCallConversationId", conversationId.toString())
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // 通知上的"挂断"按钮: 直接发一个带 ACTION_HANG_UP 的 Intent 给自己这个 Service
        val hangUpIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, VoiceCallService::class.java).apply { action = ACTION_HANG_UP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, VOICE_CALL_NOTIFICATION_CHANNEL_ID)
            .setContentTitle("语音通话")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.small_icon)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .addAction(0, "挂断", hangUpIntent)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            // 兜底, 防止外部通过 stopService 直接杀掉时状态没清理干净
            endCall()
        } catch (e: Exception) {
            Log.e(TAG, "onDestroy 清理失败", e)
        }
        serviceScope.cancel()
    }
}

/** 通话字幕翻译提示词: 目标固定为简体中文普通话书面语 */
private val CALL_SUBTITLE_PROMPT = """
    你是语音通话的字幕翻译。把 <source_text> 里的话翻译成简体中文普通话书面语。
    - 粤语必须改成普通话说法，例如：係→是，唔→不，咗→了，嘅→的，喺→在，冇→没有，咁→这么，佢→他，啲→一些，嚟→来，睇→看，畀/俾→给，谂→想，锡→疼，瞓→睡，嬲→生气，仲→还，而家→现在，边度→哪里，咩/乜嘢→什么，等紧→等着，讲埋落去→说下去，食饭→吃饭，返去→回去。
    - 英文也翻成普通话；本来就是普通话的部分照抄。
    - 绝对不要原样照抄粤语原文。只输出译文，不加解释、引号、标签。
    （目标语言：{target_lang} 简体中文普通话）

    <source_text>
    {source_text}
    </source_text>
""".trimIndent()

private val CALL_SUBTITLE_PROMPT_STRICT = """
    下面这句是粤语口语。请逐词改写成标准普通话（简体中文书面语），意思不变，不能保留任何粤语用字（係、唔、咗、嘅、喺、冇、咁、佢、啲、嚟、睇、畀、俾、谂、瞓、嬲、仲、咩、紧 等都要换掉）。只输出改写后的普通话一句话。
    （目标语言：{target_lang} 简体中文普通话）

    <source_text>
    {source_text}
    </source_text>
""".trimIndent()

/** 翻译模型两次都没翻成普通话时的本地兜底: 常用粤语词替换 (长词优先) */
private val CANTONESE_FALLBACK_MAP: List<Pair<String, String>> = listOf(
    "讲埋落去" to "说下去", "講埋落去" to "說下去", "乜嘢" to "什么", "点解" to "为什么", "點解" to "為什麼",
    "点样" to "怎样", "點樣" to "怎樣", "而家" to "现在", "宜家" to "现在", "边度" to "哪里", "邊度" to "哪裡",
    "呢度" to "这里", "嗰度" to "那里", "系咪" to "是不是", "係咪" to "是不是", "唔该" to "谢谢", "唔該" to "謝謝",
    "寻日" to "昨天", "尋日" to "昨天", "听日" to "明天", "聽日" to "明天", "钟意" to "喜欢", "鍾意" to "喜歡",
    "等紧" to "等着", "等緊" to "等着", "食饭" to "吃饭", "食飯" to "吃饭", "返去" to "回去", "打返" to "再打",
    "边个" to "谁", "邊個" to "誰", "冇" to "没有", "唔" to "不", "係" to "是", "咗" to "了", "嘅" to "的",
    "喺" to "在", "咁" to "这么", "佢" to "他", "哋" to "们", "啲" to "些", "嚟" to "来", "睇" to "看",
    "畀" to "给", "俾" to "给", "谂" to "想", "諗" to "想", "锡" to "疼", "錫" to "疼", "瞓" to "睡",
    "嬲" to "生气", "咩" to "什么", "嗰" to "那", "攞" to "拿", "噉" to "这样", "嘢" to "东西", "仲" to "还",
    "啱" to "对", "搵" to "找", "喎" to "哦", "啫" to "而已", "嘞" to "了", "囉" to "啰", "嗌" to "喊",
)

private fun cantoneseToMandarinFallback(text: String): String {
    var out = text
    for ((from, to) in CANTONESE_FALLBACK_MAP) out = out.replace(from, to)
    return out
}
