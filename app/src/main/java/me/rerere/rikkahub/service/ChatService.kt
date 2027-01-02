/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.service

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import me.rerere.rikkahub.data.event.AppEvent
import me.rerere.rikkahub.data.event.AppEventBus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.ModelAbility
import me.rerere.rikkahub.data.service.MemoryBankService
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.canResumeToolExecution
import me.rerere.ai.ui.finishPendingTools
import me.rerere.ai.ui.finishReasoning
import me.rerere.ai.ui.limitReasoningRetention
import me.rerere.ai.ui.isEmptyInputMessage
import me.rerere.common.android.Logging
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.R
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.data.ai.GenerationChunk
import me.rerere.rikkahub.data.ai.GenerationHandler
import me.rerere.rikkahub.data.ai.mcp.McpManager
import me.rerere.rikkahub.data.ai.tools.LocalTools
import me.rerere.rikkahub.data.ai.tools.SystemTools
import me.rerere.rikkahub.data.ai.tools.ToolNaming
import me.rerere.rikkahub.data.ai.tools.createSearchTools
import me.rerere.rikkahub.data.ai.tools.createSkillTools
import me.rerere.rikkahub.data.ai.tools.createWorkspaceTools
import me.rerere.rikkahub.data.ai.tools.createPrivilegeCardTool
import me.rerere.rikkahub.data.files.SkillManager
import me.rerere.rikkahub.plugin.loader.PluginLoader
import me.rerere.rikkahub.plugin.provider.PluginToolProvider
import me.rerere.rikkahub.data.ai.transformers.Base64ImageToLocalFileTransformer
import me.rerere.rikkahub.data.ai.transformers.ContactBlockReminderTransformer
import me.rerere.rikkahub.data.ai.transformers.DocumentAsPromptTransformer
import me.rerere.rikkahub.data.ai.transformers.OcrTransformer
import me.rerere.rikkahub.data.ai.transformers.PlaceholderTransformer
import me.rerere.rikkahub.data.ai.transformers.PromptInjectionTransformer
import me.rerere.rikkahub.data.ai.transformers.QuoteTransformer
import me.rerere.rikkahub.data.ai.transformers.RegexOutputTransformer
import me.rerere.rikkahub.data.ai.transformers.StickerOutputTransformer
import me.rerere.rikkahub.data.sticker.buildExternalMemoryText
import me.rerere.rikkahub.data.ai.tools.partsForMemory
import me.rerere.rikkahub.data.ai.tools.textForMemory
import me.rerere.rikkahub.data.ai.transformers.InputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.TemplateTransformer
import me.rerere.rikkahub.data.ai.transformers.ThinkTagTransformer
import me.rerere.rikkahub.data.ai.transformers.TimeReminderTransformer
import me.rerere.rikkahub.data.ai.transformers.DateContextTransformer
import me.rerere.rikkahub.data.ai.transformers.SleepBandTransformer
import me.rerere.rikkahub.data.ai.transformers.StudyContextTransformer
import me.rerere.rikkahub.data.ai.transformers.VoiceMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.WorkspaceReminderTransformer
import me.rerere.rikkahub.data.repository.WorkspaceRepository
import me.rerere.workspace.WorkspaceShellStatus
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.ContactFriendRequest
import me.rerere.rikkahub.data.ai.tools.buildContactNoticeMessage
import me.rerere.rikkahub.data.ai.tools.contactName
import me.rerere.rikkahub.data.ai.tools.contactRejects
import me.rerere.rikkahub.data.ai.tools.contactUserName
import me.rerere.rikkahub.data.ai.tools.createRequestUnblockTool
import me.rerere.rikkahub.data.ai.tools.isContactRejected
import me.rerere.rikkahub.data.ai.tools.markContactRejected
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemory
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.FolderRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.web.BadRequestException
import me.rerere.rikkahub.web.NotFoundException
import me.rerere.rikkahub.utils.applyPlaceholders
import me.rerere.rikkahub.utils.sendNotification
import me.rerere.rikkahub.utils.cancelNotification
import me.rerere.rikkahub.notification.buildDirectReplyAction
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

private const val TAG = "ChatService"

// 流式快照应用间隔 (ms): 约 12fps 的文本刷新率, 肉眼已足够流畅且大幅降低重组压力
private const val STREAM_APPLY_INTERVAL_MS = 80L

// 拒接后 AI 想再打时写在回复末尾的标记 (发出前去掉, 她看不到)
private const val VOICE_CALL_CALLBACK_MARKER = "[再打一次]"
// 连续拒接最多让 AI 回拨几次 (超过就只用文字)
private const val MAX_VOICE_CALL_CALLBACKS = 2

// 内置"通话世界书": 通话中每一轮都临时加在请求末尾 (不落库、不显示), 开场白也带上.
// 内容取自宝宝自己写的语音条世界书里关于打电话的部分.
internal const val VOICE_CALL_RULES = """[通话规则] 你们现在正在打语音电话，你这条回复会被直接念给宝宝听：
• 只写要说出口的台词：没有旁白、动作、括号神态、表情、Markdown、列表、链接、代码，也不要调用 text_to_speech。
• 像打电话一样短，一到三句，40 字左右，说完把话头交还给宝宝。可以先应一声“嗯”“好”“真的假的”再接；没听清就问“你说什么？”
• 说粤语，跟你发语音条时一样。数字、时间、英文写成念得顺的样子，比如“下午三点半”。
• 可以加声音标签让它像真人，只能用 (chuckle)(laughs)(emm)(sighs)(breath)(inhale)(exhale)(gasps)(pant)(coughs)(clear-throat)(sniffs)(snorts)(groans)(humming)，停顿写 <#0.3#>；一条里标签和停顿两到四处，(breath) 最多一次，不放开头结尾的停顿；用了标签就别再写同样的拟声字（比如用了 (laughs) 就不写哈哈）。
• 电话挂了回到打字，就恢复普通中文，不带标签。"""

/** 结束睡觉后最多等手环同步这么久再让他说话 (同步继续在后台跑, 完了补全记录卡) */
private const val WAKE_BAND_WAIT_MS = 12_000L

// AI 来电延后响铃的兜底: 工具调用后最多等这么久, 他的文字还没写完也照样响
private const val VOICE_CALL_RING_DEFER_TIMEOUT_MS = 25_000L

/** withTimeoutOrNull 里区分「同步失败(null)」和「超时」用的占位 */
private val SYNC_FAILED: Pair<Boolean, me.rerere.rikkahub.data.gadgetbridge.SleepSummary?> = false to null

// 通话结束 / 拒接后用文字回复时的提醒 (轻量生成不带世界书, 这里补上)
private const val VOICE_CALL_TEXT_REPLY_RULE = "现在是打字聊天，用普通中文回复，一个粤语字都不要夹，也不要带 (breath)、<#0.3#> 这类标签。"

data class ChatError(
    val id: Uuid = Uuid.random(),
    val title: String? = null,
    val error: Throwable,
    val conversationId: Uuid? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val solution: ChatErrorSolution? = null,
)

enum class ChatErrorSolution {
    CheckTitleModelSettings,
}

private val inputTransformers by lazy {
    listOf(
        // 被拒收提醒放最前: 插入的提醒与普通 user 消息一样经过后续转换器, 结果只由历史决定
        ContactBlockReminderTransformer,
        TimeReminderTransformer,
        PromptInjectionTransformer,
        PlaceholderTransformer,
        QuoteTransformer,
        DocumentAsPromptTransformer,
        OcrTransformer,
        VoiceMessageTransformer,
        // 晚到的手环睡眠数据: 记录卡冻结 + 数据追加在最后一条 USER 消息末尾 (放在 DateContext 前, 数据在日期卡之前)
        SleepBandTransformer,
        DateContextTransformer,
        StudyContextTransformer,
    )
}

private val outputTransformers by lazy {
    listOf(
        ThinkTagTransformer,
        Base64ImageToLocalFileTransformer,
        RegexOutputTransformer,
        StickerOutputTransformer,
    )
}

class ChatService(
    private val context: Application,
    private val appScope: AppScope,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val generationHandler: GenerationHandler,
    private val templateTransformer: TemplateTransformer,
    private val providerManager: ProviderManager,
    private val localTools: LocalTools,
    val mcpManager: McpManager,
    private val filesManager: FilesManager,
    private val skillManager: SkillManager,
    private val pluginToolProvider: PluginToolProvider,
    private val pluginLoader: PluginLoader,
    private val workspaceRepository: WorkspaceRepository,
    private val memoryBankService: MemoryBankService,
    private val folderRepository: FolderRepository,
    private val eventBus: AppEventBus,
) {
    // workspace 系统提示注入 (依赖 workspaceRepository, 故在类内构造)
    private val workspaceReminderTransformer = WorkspaceReminderTransformer(workspaceRepository)

    // 统一会话管理
    private val sessions = ConcurrentHashMap<Uuid, ConversationSession>()
    private val _sessionsVersion = MutableStateFlow(0L)

    // 错误状态
    private val _errors = MutableStateFlow<List<ChatError>>(emptyList())
    val errors: StateFlow<List<ChatError>> = _errors.asStateFlow()

    fun addError(
        error: Throwable,
        conversationId: Uuid? = null,
        title: String? = null,
        solution: ChatErrorSolution? = null,
    ) {
        if (error is CancellationException) return
        _errors.update {
            it + ChatError(title = title, error = error, conversationId = conversationId, solution = solution)
        }
    }

    fun dismissError(id: Uuid) {
        _errors.update { list -> list.filter { it.id != id } }
    }

    fun clearAllErrors() {
        _errors.value = emptyList()
    }

    // 生成完成流
    private val _generationDoneFlow = MutableSharedFlow<Uuid>()
    val generationDoneFlow: SharedFlow<Uuid> = _generationDoneFlow.asSharedFlow()

    // 前台状态管理
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_START -> _isForeground.value = true
            Lifecycle.Event.ON_STOP -> _isForeground.value = false
            else -> {}
        }
    }

    // 标记 lifecycleObserver 是否已真正 addObserver 成功。
    // 用于规避 init 的 post 任务还没执行就被 cleanup() 的竞态:
    // 若 addObserver 是异步派发到主线程, cleanup 可能在它之前执行 removeObserver,
    // 此时 observer 实际没挂上(后续 ON_START/ON_STOP 回调丢失, 前后台状态失效)。
    private val observerAdded = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    // 真正执行 addObserver 的 Runnable, 保存引用供 cleanup 精确取消 pending 的 post,
    // 避免用 removeCallbacksAndMessages(null) 误删同 handler 上其它任务。
    private val addObserverRunnable = Runnable {
        try {
            ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)
            observerAdded.set(true)
            Log.i(TAG, "Lifecycle observer added")
        } catch (e: Exception) {
            // 例如 ProcessLifecycleOwner 尚未就绪等异常边界, 记日志不崩
            Log.e(TAG, "Failed to add lifecycle observer", e)
        }
    }

    // ---- AI 来电延后响铃 ----
    // request_voice_call 调用时不当场响, 等本轮生成任务结束 (他的文字已写完显示) 再弹来电.
    // 一个会话最多一个待响; 值是等待协程.
    private val pendingVoiceCallRings = ConcurrentHashMap<Uuid, Job>()

    /**
     * 登记待响. 返回 false = 当前会话没有进行中的生成任务可等, 调用方照旧立刻响.
     * - 生成任务正常结束 / 出错结束 → 响 (出错也响, 免得来电悄悄丢了);
     * - 生成任务被取消 (她点停止、发了新消息、重新生成) → 不响;
     * - 超过 VOICE_CALL_RING_DEFER_TIMEOUT_MS 还没结束 → 照样响.
     */
    private fun deferVoiceCallRing(event: AppEvent.RequestVoiceCall): Boolean {
        val convId = runCatching { Uuid.parse(event.conversationId) }.getOrNull() ?: return false
        val genJob = sessions[convId]?.getJob()?.takeIf { it.isActive } ?: return false
        synchronized(pendingVoiceCallRings) {
            // 已有待响: 保留第一个, 不重复登记
            if (pendingVoiceCallRings[convId]?.isActive == true) return true
            val finished = CompletableDeferred<Throwable?>()
            genJob.invokeOnCompletion { cause -> finished.complete(cause) }
            val watcher = appScope.launch(start = CoroutineStart.LAZY) {
                val self = kotlin.coroutines.coroutineContext[Job]
                try {
                    var cause: Throwable? = null
                    val done = withTimeoutOrNull(VOICE_CALL_RING_DEFER_TIMEOUT_MS) {
                        cause = finished.await()
                        true
                    } == true
                    if (done && cause is CancellationException) {
                        Log.i(TAG, "来电待响取消 (生成被取消/她发了新消息), conversationId=$convId")
                        return@launch
                    }
                    if (!done) Log.i(TAG, "来电待响超时, 直接响铃, conversationId=$convId")
                    eventBus.emit(event)
                } finally {
                    if (self != null) pendingVoiceCallRings.remove(convId, self)
                }
            }
            pendingVoiceCallRings[convId] = watcher
            watcher.start()
        }
        return true
    }

    init {
        localTools.voiceCallRingDeferrer = ::deferVoiceCallRing
        // 添加生命周期观察者。ProcessLifecycleOwner.get().lifecycle.addObserver
        // 强制要求主线程调用。正常情况下 ChatService 由 RikkaHubApp.onCreate 的
        // 预热调用在主线程构造, 这里直接执行即可。这里加线程判断 + 派发, 是给
        // "万一未来又出现一个在后台线程首次访问 ChatService 的新入口"兜底:
        // 不让它直接崩, 而是把 addObserver 派发到主线程异步执行。
        if (Looper.myLooper() == Looper.getMainLooper()) {
            addObserverRunnable.run()
        } else {
            Log.w(TAG, "ChatService constructed off main thread; dispatching addObserver to main thread")
            mainHandler.post(addObserverRunnable)
        }
    }

    fun cleanup() = runCatching {
        // 同样在主线程操作 observer, 与 addObserver 的执行线程保持一致,
        // 规避"post 中的 add 还没执行, 这里先 remove"导致 observer 实际没挂上的竞态。
        val removeObserverRunnable = Runnable {
            try {
                if (observerAdded.get()) {
                    ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
                    observerAdded.set(false)
                    Log.i(TAG, "Lifecycle observer removed")
                } else {
                    // observer 还没成功 add, 说明 init 的 post 任务可能尚未执行;
                    // 精确取消 pending 的 add, 避免它在 cleanup 之后才跑导致 observer 残留挂载。
                    // 注: Handler.removeCallbacks 返回 void, 无法据返回值判断是否真有任务被取消,
                    // 这里只是尽力取消, 取消不到也无害(任务里会因 observerAdded 仍为 false 而照常 add)。
                    mainHandler.removeCallbacks(addObserverRunnable)
                    Log.i(TAG, "Cancelled pending lifecycle observer add (cleanup before add)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to remove lifecycle observer", e)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            removeObserverRunnable.run()
        } else {
            mainHandler.post(removeObserverRunnable)
            Unit
        }
        sessions.values.forEach { it.cleanup() }
        sessions.clear()
    }

    // ---- Session 管理 ----

    internal fun getOrCreateSession(conversationId: Uuid): ConversationSession {
        return sessions.computeIfAbsent(conversationId) { id ->
            val settings = settingsStore.settingsFlow.value
            ConversationSession(
                id = id,
                initial = Conversation.ofId(
                    id = id,
                    assistantId = settings.getCurrentAssistant().id
                ),
                scope = appScope,
                onIdle = { removeSession(it) }
            ).also {
                _sessionsVersion.value++
                Log.i(TAG, "createSession: $id (total: ${sessions.size + 1})")
            }
        }
    }

    private fun removeSession(conversationId: Uuid) {
        val session = sessions[conversationId] ?: return
        if (session.isInUse) {
            Log.d(TAG, "removeSession: skipped $conversationId (still in use)")
            return
        }
        if (sessions.remove(conversationId, session)) {
            session.cleanup()
            _sessionsVersion.value++
            Log.i(TAG, "removeSession: $conversationId (remaining: ${sessions.size})")
        }
    }

    // ---- 引用管理 ----

    fun addConversationReference(conversationId: Uuid) {
        getOrCreateSession(conversationId).acquire()
    }

    fun removeConversationReference(conversationId: Uuid) {
        sessions[conversationId]?.release()
    }

    private fun launchWithConversationReference(
        conversationId: Uuid,
        block: suspend () -> Unit
    ): Job = appScope.launch {
        addConversationReference(conversationId)
        try {
            block()
        } finally {
            removeConversationReference(conversationId)
        }
    }

    // ---- 对话状态访问 ----

    fun getConversationFlow(conversationId: Uuid): StateFlow<Conversation> {
        return getOrCreateSession(conversationId).state
    }

    fun getGenerationJobStateFlow(conversationId: Uuid): Flow<Job?> {
        val session = sessions[conversationId] ?: return flowOf(null)
        return session.generationJob
    }

    fun getProcessingStatusFlow(conversationId: Uuid): StateFlow<String?> {
        val session = sessions[conversationId] ?: return MutableStateFlow(null)
        return session.processingStatus
    }

    fun getConversationJobs(): Flow<Map<Uuid, Job?>> {
        return _sessionsVersion.flatMapLatest {
            val currentSessions = sessions.values.toList()
            if (currentSessions.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(currentSessions.map { s ->
                    s.generationJob.map { job -> s.id to job }
                }) { pairs ->
                    pairs.filter { it.second != null }.toMap()
                }
            }
        }
    }

    // ---- 初始化对话 ----

    suspend fun initializeConversation(conversationId: Uuid) {
        getOrCreateSession(conversationId) // 确保 session 存在
        // 总是从数据库重新加载最新数据，确保能显示主动消息等新内容
        val conversation = conversationRepo.getConversationById(conversationId)
        if (conversation != null) {
            updateConversation(conversationId, conversation)
            // 只有当前选中助手与该对话的助手不一致时才写 DataStore，
            // 避免每次打开/切换对话都无条件写入 SELECT_ASSISTANT 触发 settingsFlow 全量重组
            val currentSettings = settingsStore.settingsFlow.value
            if (currentSettings.assistantId != conversation.assistantId) {
                settingsStore.updateAssistant(conversation.assistantId)
            }
        } else {
            // 新建对话, 并添加预设消息
            val currentSettings = settingsStore.settingsFlowRaw.first()
            val assistant = currentSettings.getCurrentAssistant()
            val newConversation = Conversation.ofId(
                id = conversationId,
                assistantId = assistant.id,
                newConversation = true
            ).updateCurrentMessages(assistant.presetMessages)
            updateConversation(conversationId, newConversation)
        }
    }

    // ---- 发送消息 ----

    fun sendMessage(conversationId: Uuid, content: List<UIMessagePart>, answer: Boolean = true) {
        if (content.isEmptyInputMessage()) return

        val session = getOrCreateSession(conversationId)
        session.getJob()?.cancel()

        val job = appScope.launch {
            try {
                val settings = settingsStore.settingsFlow.first()

                // 用户发送消息时重置主动消息计时器（异步执行，不阻塞发消息主流程）
                try {
                    val proactiveSetting = settings.proactiveMessageSetting
                    if (proactiveSetting.enabled) {
                        me.rerere.rikkahub.data.service.ProactiveMessageService.resetTimer(context, proactiveSetting)
                    }
                } catch (e: Exception) {
                    android.util.Log.w("ChatService", "Failed to reset proactive timer", e)
                }

                // 用户发送消息时重置心跳计时器 (独立于主动消息)
                try {
                    val heartbeatSetting = settings.heartbeatSetting
                    if (heartbeatSetting.enabled) {
                        me.rerere.rikkahub.data.service.HeartbeatService.resetTimer(context, heartbeatSetting)
                    }
                } catch (e: Exception) {
                    android.util.Log.w("ChatService", "Failed to reset heartbeat timer", e)
                }

                // 读取最新状态 -> 追加用户消息 -> 落库，整体加锁。
                // 防止跟同一时刻可能在跑的标题生成/建议生成/语音通话挂断反馈互相覆盖对方刚写入的消息。
                // 注意: 必须从 DB 重读最新会话而不是用 session.state.value 的内存快照——
                // 监测提醒/语音唤醒/主动消息等后台链路会绕过 session 直接并发写同一会话,
                // 用内存快照追加会把它们刚落库的消息整体覆盖掉 (消息"凭空消失"的根因)。
                val (assistant, processedContent, userMessageCreatedAt) = session.saveMutex.withLock {
                    val latestConversation = conversationRepo.getConversationById(conversationId)
                        ?: session.state.value
                    val assistant = settings.getAssistantById(latestConversation.assistantId)
                        ?: settings.getCurrentAssistant()
                    val processedContent = preprocessUserInputParts(content, assistant)

                    val userMessage = UIMessage(
                        role = MessageRole.USER,
                        parts = processedContent,
                    )
                    val newConversation = latestConversation.copy(
                        messageNodes = latestConversation.messageNodes + userMessage.toMessageNode(),
                    )
                    saveConversation(conversationId, newConversation)
                    Triple(
                        assistant,
                        processedContent,
                        me.rerere.rikkahub.data.service.formatSupabaseTimestamp(userMessage.createdAt),
                    )
                }

                // 触发 message_sent 事件钩子
                // 关键: 这里用 appScope.launch 提交独立协程, 而不是直接 await callEvent。
                // 原因: callEvent 内部对订阅插件的 handler 在单线程 pluginDispatcher 上串行执行,
                // supabase_memory 等插件会同步 fetch 网络请求 (最长 15s 超时)。若直接 await,
                // 用户点发送后会卡在这里直到所有插件 handler 跑完才继续走 sendMessage 后续逻辑。
                // 改为 fire-and-forget 提交到 AppScope (SupervisorJob) 上, 不挂在当前 sendMessage
                // 的 job 下 —— 这样用户连续发消息触发 session.getJob()?.cancel() 取消上一条消息 job 时,
                // 不会把这次插件同步也连累取消掉 (Supabase 记录保持完整)。
                runCatching {
                    val eventData = JsonObject(
                        mapOf(
                            "assistant_id" to JsonPrimitive(assistant.id.toString()),
                            "conversation_id" to JsonPrimitive(conversationId.toString()),
                            "message" to JsonPrimitive(runCatching {
                                buildExternalMemoryText(processedContent)
                            }.getOrElse {
                                processedContent.mapNotNull { part ->
                                    if (part is UIMessagePart.Text) part.text else null
                                }.joinToString("\n")
                            }),
                            "role" to JsonPrimitive("user"),
                            "timestamp" to JsonPrimitive(System.currentTimeMillis())
                        )
                    )
                    appScope.launch {
                        try {
                            pluginLoader.callEvent("message_sent", eventData)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to trigger message_sent event", e)
                        }
                    }
                }.onFailure { e ->
                    Log.w(TAG, "Failed to trigger message_sent event", e)
                }

                // 保存用户消息到外置记忆库（fire-and-forget，不阻塞后续生成流程）
                try {
                    val settingsRaw = settingsStore.settingsFlowRaw.first()
                    val externalMemoryConfigs = settingsRaw.externalMemories.filter {
                        it.enabled && it.id in assistant.externalMemoryIds && it.autoSaveMessages
                    }
                    if (externalMemoryConfigs.isNotEmpty()) {
                        // 表情包 Image part 转成 "[表情包:标签]" 进记忆库, 不被丢弃
                        val messageText = runCatching { buildExternalMemoryText(processedContent) }.getOrElse {
                            processedContent.mapNotNull { part ->
                                if (part is UIMessagePart.Text) part.text else null
                            }.joinToString("\n")
                        }
                        externalMemoryConfigs.forEach { config ->
                            appScope.launch {
                                // 保存失败（如断网）时入队自动重试，原始时间戳随消息保留
                                val result = me.rerere.rikkahub.data.service.ExternalMemoryService(config).saveMessage(
                                    assistantId = assistant.id.toString(),
                                    conversationId = conversationId.toString(),
                                    role = "user",
                                    content = messageText,
                                    originalCreatedAt = userMessageCreatedAt,
                                )
                                if (result.isFailure) {
                                    Log.w(TAG, "Failed to save user message to external memory ${config.name}", result.exceptionOrNull())
                                    runCatching {
                                        me.rerere.rikkahub.data.service.ExternalMemoryRetryQueue.enqueue(
                                            config = config,
                                            assistantId = assistant.id.toString(),
                                            conversationId = conversationId.toString(),
                                            role = "user",
                                            content = messageText,
                                            originalCreatedAt = userMessageCreatedAt,
                                        )
                                    }.onFailure {
                                        Log.w(TAG, "Failed to enqueue user message retry", it)
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to save user message to external memory", e)
                }

                // 开始补全
                if (answer) {
                    handleMessageComplete(conversationId)
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                // 协程被取消 (用户发新消息时 session.getJob()?.cancel() 打断旧生成)
                // 是正常流程, 不算错误, 必须原样抛出让取消语义继续传播;
                // 新一轮生成结束时自会广播 done, 这里不用补发.
                if (e is kotlinx.coroutines.CancellationException) throw e
                e.printStackTrace()
                Log.e(TAG, "sendMessage failed, conversationId=$conversationId", e)
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
                // 生成失败也要广播"结束" — 否则语音通话等监听者会永远卡在 Processing
                runCatching { _generationDoneFlow.emit(conversationId) }
            }
        }
        session.setJob(job)
    }

    // ---- 隐藏提示生成 (AI 来电接通后先开口) ----

    /**
     * 不新增任何可见消息, 只在本轮请求的消息列表末尾临时追加一句隐藏提示 (USER 角色), 让 AI 回复一轮.
     * - 提示不落库、不显示, 只有 AI 的回复正常写入对话;
     * - 追加在末尾, 不改动前面的消息, 保持 prompt cache 前缀;
     * - 结束后同样广播 generationDoneFlow, 语音通话按正常链路朗读/进字幕.
     */
    fun generateWithHiddenCue(conversationId: Uuid, cueText: String) {
        val session = getOrCreateSession(conversationId)
        val job = appScope.launch {
            try {
                handleMessageComplete(
                    conversationId = conversationId,
                    transientTailMessage = UIMessage.user(cueText),
                )
                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "generateWithHiddenCue failed, conversationId=$conversationId", e)
                addError(e, conversationId, title = context.getString(R.string.error_title_generation))
                // 失败也要广播结束, 否则语音通话会卡在 Processing
                runCatching { _generationDoneFlow.emit(conversationId) }
            }
        }
        session.setJob(job)
    }

    // ---- 添加主动消息 ----

    fun addProactiveMessage(conversationId: Uuid, aiMessage: UIMessage) {
        launchWithConversationReference(conversationId) {
            try {
                appendProactiveAiMessageUnderLock(conversationId, aiMessage)
            } catch (e: Exception) {
                Log.e(TAG, "addProactiveMessage failed, conversationId=$conversationId", e)
            }
        }
    }

    /**
     * 在 saveMutex 保护下，把 AI 主动生成的消息追加到对话并落库。
     * 与 sendMessage/regenerate 等共享同一把锁，避免 read-modify-write 竞态导致消息被覆盖。
     */
    private suspend fun appendProactiveAiMessageUnderLock(
        conversationId: Uuid,
        aiMessage: UIMessage,
    ) {
        val session = getOrCreateSession(conversationId)

        // 等待当前正在进行的生成任务（如果有）先完全结束，再追加这条主动消息。
        // 原因：主生成流程会按 index 位置往它自己的消息节点写入流式增量内容
        // (Conversation.updateCurrentMessages 是按位置对齐的，不认节点归属)。
        // 如果不等待，这里基于当下状态追加的新节点会占据下一个 index 位置，
        // 导致主生成流程后续到达的 chunk 被错误地合并进这条主动消息节点里，
        // 表现为消息分支 <2/2> 错乱、内容被覆盖。
        val selfJob = kotlin.coroutines.coroutineContext[Job]
        session.getJob()?.let { job ->
            // 自己就是 session 的生成任务时 (通话事件回复) 不等自己, 否则永远等不到
            if (job.isActive && job !== selfJob) {
                Log.i(TAG, "appendProactiveAiMessageUnderLock: waiting for ongoing generation to finish, conversationId=$conversationId")
                job.join()
            }
        }

        session.saveMutex.withLock {
            // 优先从数据库读取完整对话，避免 session 被 idle 清除后用空对话覆盖数据库已有数据
            val currentConversation = conversationRepo.getConversationById(conversationId)
                ?: session.state.value
            val updated = currentConversation.copy(
                messageNodes = currentConversation.messageNodes + aiMessage.toMessageNode(),
                updateAt = java.time.Instant.now()
            )
            updateConversation(conversationId, updated)
            saveConversation(conversationId, updated)
        }
    }

    // ---- 语音通话: 连续拒接计数 / 回拨 / 接通后先开口 ----

    // 每个对话连续拒接的次数; 她接通一次就清零
    private val voiceCallDeclineStreak = java.util.concurrent.ConcurrentHashMap<Uuid, Int>()

    fun resetVoiceCallDeclineStreak(conversationId: Uuid) {
        voiceCallDeclineStreak.remove(conversationId)
    }

    /**
     * 拒接后 AI 想再打一次: 过 12~20 秒重新来电.
     * 期间她发了新消息 / 已经在通话中 / 她自己打过去了, 就不再打.
     */
    private fun scheduleVoiceCallBack(conversationId: Uuid) {
        appScope.launch {
            val nodeCount = (conversationRepo.getConversationById(conversationId)
                ?: getConversationFlow(conversationId).value).messageNodes.size
            delay((12_000L..20_000L).random())
            if (VoiceCallService.activeConversationId.value != null) return@launch
            // 等可能还在追加的那句回复落库, 再比较
            val latest = conversationRepo.getConversationById(conversationId)
                ?: getConversationFlow(conversationId).value
            val newNodes = if (latest.messageNodes.size > nodeCount) {
                latest.messageNodes.subList(nodeCount, latest.messageNodes.size)
            } else emptyList()
            if (newNodes.any { node -> node.messages.any { it.role == MessageRole.USER } }) {
                Log.i(TAG, "scheduleVoiceCallBack: user replied, skip call back")
                return@launch
            }
            runCatching {
                org.koin.core.context.GlobalContext.get()
                    .get<me.rerere.rikkahub.data.event.AppEventBus>()
                    .emit(me.rerere.rikkahub.data.event.AppEvent.RequestVoiceCall(conversationId.toString(), null))
            }.onFailure { Log.e(TAG, "scheduleVoiceCallBack failed", it) }
        }
    }

    /**
     * AI 来电接通后的第一句: 轻量生成 (不走工具循环, 不占用聊天生成任务),
     * 生成后作为普通 AI 消息追加进对话, 并把文字返回给通话服务去朗读.
     * 这样不会和"思考→调用工具→再思考→再输出"的主生成互相抢位置.
     */
    suspend fun generateVoiceCallGreeting(conversationId: Uuid, userInitiated: Boolean = false): String? {
        val opening = if (userInitiated) {
            "[系统事件] 宝宝刚刚主动给你打来了语音电话，你已经接起来了，现在正在通话中。你先开口接宝宝的电话，比如自然地问宝宝怎么突然打过来，"
        } else {
            "[系统事件] 宝宝刚刚接通了你打来的语音电话，现在正在通话中。你先开口说第一句，"
        }
        val eventDescription = opening + "像真的打电话那样，口语、简短，一两句就好，不要动作描写、括号或表情，不要提及\"系统事件\"\"工具\"等技术词汇。如果你刚才在文字里已经说过类似的话，不要重复。\n\n" + VOICE_CALL_RULES
        return generateVoiceCallEventReply(
            conversationId = conversationId,
            eventDescription = eventDescription,
            logTag = "generateVoiceCallGreeting",
        )
    }

    // ---- 语音通话被拒接通知 ----

    /**
     * AI 主动发起的语音通话被用户拒接时, 另起一轮轻量文本生成,
     * 把"电话被挂断"作为新的一条独立 assistant 消息追加进对话.
     * 不走工具调用循环 / 插件事件钩子 / 外置记忆库 / 标题建议生成,
     * 参考 generateTitle / generateSuggestion 的轻量调用方式.
     */
    fun notifyVoiceCallDeclined(conversationId: Uuid, missed: Boolean = false) {
        val streak = (voiceCallDeclineStreak[conversationId] ?: 0) + 1
        voiceCallDeclineStreak[conversationId] = streak
        appScope.launch(Dispatchers.IO) {
            // 先同步写 AI 侧 "已拒绝" / "未接听" 记录 (内部会等正在进行的生成结束),
            // 保证记录排在回复前面 (原来由 RouteActivity 另起协程写, 和回复谁先落库没保证)
            try {
                val record = UIMessage(
                    role = MessageRole.ASSISTANT,
                    parts = listOf(
                        UIMessagePart.Text(
                            me.rerere.rikkahub.ui.pages.voice.VoiceCallRecord.build(
                                if (missed) me.rerere.rikkahub.ui.pages.voice.VoiceCallRecord.MISSED
                                else me.rerere.rikkahub.ui.pages.voice.VoiceCallRecord.DECLINED
                            )
                        )
                    )
                )
                appendProactiveAiMessageUnderLock(conversationId, record)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "notifyVoiceCallDeclined: write record failed, conversationId=$conversationId", e)
            }
            // 事件发生时的节点数: 从这以后她发过消息, 这句回复就不再追加
            val eventNodeCount = currentNodeCount(conversationId)
            try {
                // 连续拒接次数还没到上限时, 允许 AI 自己决定"过一会儿再打一次"
                val canCallBack = streak <= MAX_VOICE_CALL_CALLBACKS
                val callBackHint = if (canCallBack) {
                    "这是宝宝连续第 ${streak} 次没接你的电话（拒接或未接听）。如果你真的很想听宝宝声音，可以过一会儿再打一次：想再打就在这句话最后加上 $VOICE_CALL_CALLBACK_MARKER （这个标记宝宝看不到，系统会去掉它，过十几秒再拨给宝宝）。不是每次都要再打，看你的性格、你们刚才在聊什么、宝宝是不是真的不方便，自己决定。"
                } else {
                    "这是宝宝连续第 ${streak} 次没接你的电话了，这次别再打了，用文字跟宝宝说就好。"
                }
                val what = if (missed) {
                    "你刚刚主动拨给宝宝的语音电话响了三十秒左右，宝宝没有接（未接听，可能没看到手机、不方便，或者睡着了）"
                } else {
                    "你刚刚主动发起的语音通话邀请被宝宝直接挂断了（拒接，未接听）"
                }
                val eventDescription = "[系统事件] $what。请用你自己的语气自然地回应这件事，简短即可，不要提及\"系统事件\"\"工具\"等技术词汇，不要用引号或标注包裹，就当作正常聊天说一句话。$VOICE_CALL_TEXT_REPLY_RULE$callBackHint"
                val logTag = if (missed) "notifyVoiceCallMissed" else "notifyVoiceCallDeclined"
                // 作为会话的生成任务跑: 聊天页立刻显示和正常回复一样的等待跳点, 她发消息会取消它
                runVoiceCallEventAsSessionJob(conversationId, logTag) {
                    generateVoiceCallEventReply(
                        conversationId = conversationId,
                        eventDescription = eventDescription,
                        logTag = logTag,
                        allowCallBack = canCallBack,
                        skipIfUserSpokeSinceNodeCount = eventNodeCount,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "notifyVoiceCallDeclined failed, conversationId=$conversationId", e)
            }
        }
    }

    /**
     * 在聊天里追加一条通话记录 (如来电被拒接时 AI 侧的 "[通话记录] 已拒绝").
     * 普通文本消息, 模型可见; 气泡渲染时识别前缀显示为 电话图标 + 文字.
     * 只追加记录, 不触发回复 (拒接的回复仍由 notifyVoiceCallDeclined 负责).
     */
    fun addVoiceCallRecord(conversationId: Uuid, fromAssistant: Boolean, text: String) {
        val record = UIMessage(
            role = if (fromAssistant) MessageRole.ASSISTANT else MessageRole.USER,
            parts = listOf(UIMessagePart.Text(me.rerere.rikkahub.ui.pages.voice.VoiceCallRecord.build(text)))
        )
        addProactiveMessage(conversationId, record)
    }

    /**
     * 语音通话被她挂断后: 先在发起方一侧追加 "[通话记录] 通话时长 mm:ss",
     * 再像 notifyVoiceCallDeclined 一样另起一轮轻量生成, 让 AI 用文字接一句.
     * (此前挂断没有任何回复链路, 这里按拒接的同款方式新增)
     */
    fun notifyVoiceCallEnded(conversationId: Uuid, durationMs: Long, aiInitiated: Boolean) {
        appScope.launch(Dispatchers.IO) {
            try {
                val recordText = me.rerere.rikkahub.ui.pages.voice.VoiceCallRecord.duration(durationMs)
                val record = UIMessage(
                    role = if (aiInitiated) MessageRole.ASSISTANT else MessageRole.USER,
                    parts = listOf(UIMessagePart.Text(recordText))
                )
                // 同步追加 (内部会等正在进行的生成结束), 保证记录排在回复前面
                appendProactiveAiMessageUnderLock(conversationId, record)
                // 事件发生时的节点数: 从这以后她发过消息, 这句回复就不再追加
                val eventNodeCount = currentNodeCount(conversationId)

                val durationText = me.rerere.rikkahub.ui.pages.voice.formatCallDuration(durationMs)
                val who = if (aiInitiated) "这通电话是你打给宝宝的" else "这通电话是宝宝打给你的"
                val eventDescription = "[系统事件] 刚才你们的语音通话结束了，是宝宝挂断的，通话时长 $durationText，$who。请用你自己的语气自然地用文字接一句，简短即可，可以顺着刚才通话里聊的内容说，不要提及\"系统事件\"\"工具\"等技术词汇，不要用引号或标注包裹，就当作正常聊天说一句话。电话已经挂了，现在是在文字聊天里，不要再说“喂”“听得见吗”这类只有通话里才说的话。$VOICE_CALL_TEXT_REPLY_RULE"
                // 作为会话的生成任务跑: 聊天页立刻显示和正常回复一样的等待跳点, 她发消息会取消它
                runVoiceCallEventAsSessionJob(conversationId, "notifyVoiceCallEnded") {
                    generateVoiceCallEventReply(
                        conversationId = conversationId,
                        eventDescription = eventDescription,
                        logTag = "notifyVoiceCallEnded",
                        excludeMessageId = record.id,
                        skipIfUserSpokeSinceNodeCount = eventNodeCount,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "notifyVoiceCallEnded failed, conversationId=$conversationId", e)
            }
        }
    }

    private suspend fun currentNodeCount(conversationId: Uuid): Int =
        (conversationRepo.getConversationById(conversationId)
            ?: getConversationFlow(conversationId).value).messageNodes.size

    /**
     * 把通话事件 (拒接 / 未接 / 挂断) 的文字回复登记成会话的生成任务来跑:
     * - 聊天页 loading = true, 立刻显示和正常回复一样的等待跳点 (原来不登记, 看着像结束了, 几秒后气泡突然冒出来);
     * - 完成 / 出错 / 取消时 session 自动清掉任务, 跳点随之消失;
     * - 她这时发消息: sendMessage 会取消这个任务, 过期的回复不会追加在她后面.
     * 先等正在跑的生成结束再认领; 认领不到 (又有新生成抢先开始) 就再等, 最多几次, 还不行就放弃.
     */
    private suspend fun runVoiceCallEventAsSessionJob(
        conversationId: Uuid,
        logTag: String,
        block: suspend () -> Unit,
    ) {
        val session = getOrCreateSession(conversationId)
        repeat(3) {
            session.getJob()?.let { job -> if (job.isActive) job.join() }
            val job = appScope.launch(Dispatchers.IO, start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    block()
                } catch (e: Exception) {
                    if (e is CancellationException) {
                        Log.i(TAG, "$logTag: cancelled (user sent a message / stopped), conversationId=$conversationId")
                        throw e
                    }
                    Log.e(TAG, "$logTag failed, conversationId=$conversationId", e)
                }
            }
            if (session.tryClaimGeneration(job)) {
                job.start()
                job.join()
                return
            }
            job.cancel()
        }
        Log.w(TAG, "$logTag: session kept busy, skip event reply, conversationId=$conversationId")
    }

    // ---- 一起睡觉 ----

    // 睡觉记录: 聊天页居中显示, 不算谁发的; 只在本地对话里给他读, 不写 Supabase
    private fun sleepRecordMessage(text: String) = UIMessage(
        role = MessageRole.USER,
        parts = listOf(UIMessagePart.Text(me.rerere.rikkahub.ui.pages.sleep.SleepRecord.build(text)))
    )

    /** 邀请卡点了「再玩会」: 记一笔 + 他接一句 */
    fun notifySleepInviteDeclined(conversationId: Uuid) {
        appScope.launch(Dispatchers.IO) {
            try {
                val record = sleepRecordMessage("宝宝说再玩会")
                appendProactiveAiMessageUnderLock(conversationId, record)
                generateVoiceCallEventReply(
                    conversationId = conversationId,
                    eventDescription = "[系统事件] 你刚才邀请宝宝一起睡觉，宝宝选了「再玩会」，还不想睡。请用你自己的语气自然地接一句，简短即可，不要提及\"系统事件\"\"工具\"等技术词汇，不要用引号或标注包裹，就当作正常聊天说一句话。$VOICE_CALL_TEXT_REPLY_RULE",
                    logTag = "notifySleepInviteDeclined",
                    excludeMessageId = record.id,
                )
            } catch (e: Exception) {
                Log.e(TAG, "notifySleepInviteDeclined failed", e)
            }
        }
    }

    /** 接受邀请去睡觉: 记一笔 + 他说一句 (会显示在睡觉页的通知卡里) */
    fun notifySleepStarted(conversationId: Uuid) {
        appScope.launch(Dispatchers.IO) {
            try {
                val record = sleepRecordMessage("宝宝去睡觉了")
                appendProactiveAiMessageUnderLock(conversationId, record)
                generateVoiceCallEventReply(
                    conversationId = conversationId,
                    eventDescription = "[系统事件] 宝宝接受了你的睡觉邀请，现在放下手机和你一起睡了，手机除了和你聊天别的都打不开。请用你自己的语气自然地说一句，简短即可，不要提及\"系统事件\"\"工具\"等技术词汇，不要用引号或标注包裹，就当作正常聊天说一句话。$VOICE_CALL_TEXT_REPLY_RULE",
                    logTag = "notifySleepStarted",
                    excludeMessageId = record.id,
                )
            } catch (e: Exception) {
                Log.e(TAG, "notifySleepStarted failed", e)
            }
        }
    }

    /**
     * 结束睡觉: 先发记录卡 (手环同步中) → 叫 Gadgetbridge 同步手环并导出数据库 →
     * 读和这次睡觉重叠的睡眠, 把记录卡补全 (超时写「手环还没同步」) → 他接一句.
     */
    fun notifySleepEnded(conversationId: Uuid, startMs: Long, endMs: Long) {
        appScope.launch(Dispatchers.IO) {
            try {
                val together = (endMs - startMs).coerceAtLeast(0L)
                val SR = me.rerere.rikkahub.ui.pages.sleep.SleepRecord
                val record = UIMessage(
                    role = MessageRole.USER,
                    parts = listOf(UIMessagePart.Text(SR.ended(together, null, syncing = true)))
                )
                appendProactiveAiMessageUnderLock(conversationId, record)
                // 记录卡之后的节点数: 之后她只要发了消息, 这句「醒了」就不再发 (不再排在她那轮后面)
                val baseline = (conversationRepo.getConversationById(conversationId)
                    ?: getConversationFlow(conversationId).value).messageNodes.size

                // 手环同步放后台: 最多等 WAKE_BAND_WAIT_MS 拿睡眠数据给他参考,
                // 等不到就先让他说话, 同步完再把记录卡补全.
                // (01-01: 以前要等同步+导出最多 90 秒才开始生成, 她先发了表情, 他的「醒了」排到后面才冒出来)
                val sync = async {
                    runCatching { syncBandSleep(startMs, endMs) }
                        .onFailure { Log.e(TAG, "syncBandSleep failed", it) }.getOrNull()
                }
                val early = kotlinx.coroutines.withTimeoutOrNull(WAKE_BAND_WAIT_MS) { sync.await() ?: SYNC_FAILED }
                val earlyText: String? = early?.let { e ->
                    val result = e.takeUnless { it === SYNC_FAILED }
                    SR.ended(together, result?.second, syncing = false, synced = result?.first == true)
                        .also { replaceMessageText(conversationId, record.id, it) }
                }
                val info: String = if (earlyText != null) {
                    SR.parse(earlyText) ?: earlyText
                } else {
                    Log.i(TAG, "notifySleepEnded: band sync still running, reply first")
                    "${SR.ENDED} · 一起睡了 ${SR.hm((together / 60_000L).toInt())} · ${SR.SYNCING}"
                }

                // 生成失败 (网络等) 不能让后面的记录卡补全跟着跳过
                val wakeReply = runCatching {
                    generateVoiceCallEventReply(
                        conversationId = conversationId,
                        eventDescription = "[系统事件] 宝宝结束了和你一起睡觉（$info）。请用你自己的语气自然地接一句，简短即可，可以说说她睡得怎么样，不要提及\"系统事件\"\"工具\"等技术词汇，不要用引号或标注包裹，就当作正常聊天说一句话。$VOICE_CALL_TEXT_REPLY_RULE",
                        logTag = "notifySleepEnded",
                        excludeMessageId = record.id,
                        skipIfUserSpokeSinceNodeCount = baseline,
                    )
                }.onFailure {
                    if (it is kotlinx.coroutines.CancellationException) throw it
                    Log.e(TAG, "notifySleepEnded: wake reply failed", it)
                }.getOrNull()

                // 他说「醒了」时没看到手环数据 (晚到, 或这句没发出去): 标记一下, 下一轮悄悄给他.
                // 只追加在请求末尾, 不改历史 (见 SleepBandTransformer); 醒来那句已带数据就不标, 不重复
                val finalText = earlyText ?: run {
                    val result = sync.await()
                    SR.ended(together, result?.second, syncing = false, synced = result?.first == true)
                        .also { replaceMessageText(conversationId, record.id, it) }
                }
                if (finalText.contains(SR.BAND) && (earlyText == null || wakeReply == null)) {
                    SleepBandTransformer.markArrived(context, record.id)
                }
                // 手表常在醒后几分钟才把这段睡眠算完: 没拿到就 5 / 15 / 30 分钟后再同步, 拿到就补卡,
                // 数据下一轮悄悄给他 (只追加在请求末尾, 不破缓存)
                // 真拿到睡眠的卡片里有「入睡」; 「没同步到」「一直醒着」都算没拿到
                if (!finalText.contains("入睡")) {
                    for (waitMin in listOf(5L, 10L, 15L)) {
                        kotlinx.coroutines.delay(waitMin * 60_000L)
                        val retry = runCatching { syncBandSleep(startMs, endMs) }
                            .onFailure { Log.e(TAG, "syncBandSleep retry failed", it) }.getOrNull()
                        val summary = retry?.second ?: continue
                        val text = SR.ended(together, summary, syncing = false, synced = retry.first)
                        if (!text.contains("入睡")) continue
                        replaceMessageText(conversationId, record.id, text)
                        SleepBandTransformer.markArrived(context, record.id)
                        Log.i(TAG, "notifySleepEnded: band data arrived on retry after ${waitMin}min step")
                        break
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "notifySleepEnded failed", e)
            }
        }
    }

    private suspend fun replaceMessageText(conversationId: Uuid, messageId: Uuid, text: String) {
        val session = getOrCreateSession(conversationId)
        session.saveMutex.withLock {
            val current = conversationRepo.getConversationById(conversationId) ?: session.state.value
            val nodes = current.messageNodes.map { node ->
                if (node.messages.none { it.id == messageId }) node
                else node.copy(messages = node.messages.map { m ->
                    if (m.id == messageId) m.copy(parts = listOf(UIMessagePart.Text(text))) else m
                })
            }
            val updated = current.copy(messageNodes = nodes, updateAt = java.time.Instant.now())
            updateConversation(conversationId, updated)
            saveConversation(conversationId, updated)
        }
    }

    /** 发一个 Gadgetbridge 意图并等它的完成广播; 超时返回 false */
    private suspend fun awaitGadgetbridge(command: String, doneAction: String, timeoutMs: Long): Boolean {
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
                val receiver = object : android.content.BroadcastReceiver() {
                    override fun onReceive(c: android.content.Context, intent: android.content.Intent) {
                        runCatching { context.unregisterReceiver(this) }
                        if (cont.isActive) cont.resumeWith(Result.success(true))
                    }
                }
                androidx.core.content.ContextCompat.registerReceiver(
                    context, receiver, android.content.IntentFilter(doneAction),
                    androidx.core.content.ContextCompat.RECEIVER_EXPORTED
                )
                cont.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
                runCatching { context.sendBroadcast(android.content.Intent(command)) }
            }
        } ?: false
    }

    /** (手环是否同步完成, 和这次睡觉重叠的睡眠) */
    private suspend fun syncBandSleep(startMs: Long, endMs: Long): Pair<Boolean, me.rerere.rikkahub.data.gadgetbridge.SleepSummary?> {
        val gb = "nodomain.freeyourgadget.gadgetbridge"
        val synced = awaitGadgetbridge("$gb.command.ACTIVITY_SYNC", "$gb.action.ACTIVITY_SYNC_FINISH", 60_000L)
        Log.i(TAG, "gadgetbridge activity sync finished=$synced")
        val exported = awaitGadgetbridge("$gb.command.TRIGGER_EXPORT", "$gb.action.DATABASE_EXPORT_SUCCESS", 30_000L)
        Log.i(TAG, "gadgetbridge export finished=$exported")
        val path = settingsStore.settingsFlow.value.systemToolsSetting.gadgetbridgeDbPath
        val list = me.rerere.rikkahub.data.gadgetbridge.GadgetbridgeReader.readSleepSummaries(2, path)
        // 小米会先写一条各阶段都是 0 的空记录 (还没算完), 选中它卡片就成了 0:00 / 醒 0 分, 跳过
        val best = list
            .filter { it.deepSleep + it.lightSleep + it.remSleep > 0 }
            .filter { it.timestamp < endMs && it.wakeupTime > startMs }
            .maxByOrNull { minOf(it.wakeupTime, endMs) - maxOf(it.timestamp, startMs) }
        return (synced && exported) to best
    }

    /**
     * 语音通话事件 (拒接 / 挂断) 的轻量文本回复, 由 notifyVoiceCallDeclined 原逻辑抽出, 行为不变:
     * 等当前生成结束 → 读历史 → 末尾追加事件描述生成一句 → 期间她发过新消息则放弃 → 作为 AI 消息追加.
     * 不走工具调用循环 / 插件事件钩子 / 外置记忆库 / 标题建议生成.
     *
     * @param excludeMessageId 生成时从历史里排除的消息 (挂断记录, 信息已写进事件描述)
     */
    private suspend fun generateVoiceCallEventReply(
        conversationId: Uuid,
        eventDescription: String,
        logTag: String,
        excludeMessageId: Uuid? = null,
        // 拒接时: AI 回复末尾带 [再打一次] 就去掉标记, 过一会儿重新来电
        allowCallBack: Boolean = false,
        // 非 null: 事件发生时的节点数. 从那以后她发过消息就直接放弃 (生成前后都查),
        // 不再以「等完当前生成之后」的节点数为准 —— 否则她在等待期间发的消息会被当成旧消息, 事件回复照样追加在后面
        skipIfUserSpokeSinceNodeCount: Int? = null,
    ): String? {
        val session = getOrCreateSession(conversationId)
        // 由 runVoiceCallEventAsSessionJob 登记成会话生成任务来跑时, 当前任务就是 session 的 job, 不能等自己
        val selfJob = kotlin.coroutines.coroutineContext[Job]
        val runningAsSessionJob = selfJob != null && session.getJob() === selfJob

        // 等待当前正在进行的主生成任务（如果有）先完全结束，再读取历史、生成反馈。
        // 1) 保证读到的对话历史是完整、最新的，不会读到 AI 还没说完那半句话的旧状态；
        // 2) 保证后面 addProactiveMessage 追加反馈时不会跟还在跑的流式生成发生位置错位。
        session.getJob()?.let { job ->
            if (job.isActive && job !== selfJob) {
                Log.i(TAG, "$logTag: waiting for ongoing generation to finish, conversationId=$conversationId")
                job.join()
            }
        }

        val settings = settingsStore.settingsFlow.first()
        // 优先从数据库取完整对话, 避免 session 被 idle 清除后用空对话覆盖
        val currentConversation = conversationRepo.getConversationById(conversationId)
            ?: getConversationFlow(conversationId).value
        val assistant = settings.getAssistantById(currentConversation.assistantId)
            ?: settings.getCurrentAssistant()
        val model = settings.findModelById(assistant.chatModelId ?: settings.chatModelId)
        if (model == null) {
            Log.e(TAG, "$logTag: no model found, conversationId=$conversationId")
            return null
        }
        val provider = model.findProvider(settings.providers)
        if (provider == null) {
            Log.e(TAG, "$logTag: no provider found, conversationId=$conversationId, modelId=${model.id}")
            return null
        }
        val providerHandler = providerManager.getProviderByType(provider)

        val historyMessages = currentConversation.currentMessages
            // 挂断记录已写进事件描述, 这里排除, 避免出现连续两条 user 消息
            .let { msgs -> if (excludeMessageId != null) msgs.filter { it.id != excludeMessageId } else msgs }
            .let {
                (if (assistant.contextMessageSize > 0) it.takeLast(assistant.contextMessageSize) else it)
                    .limitReasoningRetention(assistant.reasoningRetentionRounds)
            }

        // 记录生成开始前的消息节点数量，作为"生成期间是否有新消息插入"的判断基准
        val nodeCountBeforeGeneration = skipIfUserSpokeSinceNodeCount
            ?.coerceAtMost(currentConversation.messageNodes.size)
            ?: currentConversation.messageNodes.size
        if (skipIfUserSpokeSinceNodeCount != null) {
            val spoke = currentConversation.messageNodes.drop(nodeCountBeforeGeneration).any { node ->
                node.messages.any { it.role == MessageRole.USER }
            }
            if (spoke) {
                Log.i(TAG, "$logTag: user already spoke since the event, skip. conversationId=$conversationId")
                return null
            }
        }

        val messages = buildList {
            if (assistant.systemPrompt.isNotEmpty()) {
                add(UIMessage(role = MessageRole.SYSTEM, parts = listOf(UIMessagePart.Text(assistant.systemPrompt))))
            }
            addAll(historyMessages)
            add(UIMessage.user(eventDescription))
        }

        val result = providerHandler.generateText(
            providerSetting = provider,
            messages = messages,
            params = TextGenerationParams(
                model = model,
                temperature = assistant.temperature ?: 0.8f,
                topP = assistant.topP,
                maxTokens = assistant.maxTokens,
                reasoningLevel = ReasoningLevel.OFF,
                customHeaders = buildList {
                    addAll(assistant.customHeaders)
                    addAll(model.customHeaders)
                },
                customBody = buildList {
                    addAll(assistant.customBodies)
                    addAll(model.customBodies)
                },
            ),
        )

        val rawReply = result.choices[0].message?.toText()?.trim().orEmpty()
        val wantsCallBack = allowCallBack && rawReply.contains(VOICE_CALL_CALLBACK_MARKER)
        val replyText = rawReply.replace(VOICE_CALL_CALLBACK_MARKER, "").trim()
        if (replyText.isBlank() && !wantsCallBack) {
            Log.w(TAG, "$logTag: empty reply, conversationId=$conversationId")
            return null
        }

        // 生成耗时期间，用户可能已经发了新消息 —— 这种情况下这句"被挂断了"的抱怨已经不合语境，直接放弃写入
        val latestConversation = conversationRepo.getConversationById(conversationId)
            ?: getConversationFlow(conversationId).value
        val newNodesSinceStart = if (latestConversation.messageNodes.size > nodeCountBeforeGeneration) {
            latestConversation.messageNodes.subList(nodeCountBeforeGeneration, latestConversation.messageNodes.size)
        } else {
            emptyList()
        }
        val userSentNewMessage = newNodesSinceStart.any { node ->
            node.messages.any { it.role == MessageRole.USER }
        }
        if (userSentNewMessage) {
            Log.i(TAG, "$logTag: user already sent a new message during generation, skip. conversationId=$conversationId")
            return null
        }

        if (replyText.isNotBlank()) {
            val aiMessage = UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(UIMessagePart.Text(replyText))
            )
            if (runningAsSessionJob) {
                // 在自己的生成任务里直接落库: 跳点消失和气泡出现是同一时刻, 不会先空一下
                appendProactiveAiMessageUnderLock(conversationId, aiMessage)
            } else {
                addProactiveMessage(conversationId, aiMessage)
            }
        }

        if (wantsCallBack) {
            scheduleVoiceCallBack(conversationId)
        }

        if (!isForeground.value) {
            val senderName = if (assistant.useAssistantAvatar) {
                assistant.name.ifEmpty { context.getString(R.string.assistant_page_default_assistant) }
            } else {
                model.displayName
            }
            sendGenerationDoneNotification(conversationId, senderName)
        }
        return replyText.ifBlank { null }
    }

    private fun preprocessUserInputParts(parts: List<UIMessagePart>, assistant: Assistant): List<UIMessagePart> {
        return parts.map { part ->
            when (part) {
                is UIMessagePart.Text -> {
                    part.copy(
                        text = part.text.replaceRegexes(
                            assistant = assistant,
                            scope = AssistantAffectScope.USER,
                            visual = false
                        )
                    )
                }

                else -> part
            }
        }
    }

    // ---- 重新生成消息 ----

    fun regenerateAtMessage(
        conversationId: Uuid,
        message: UIMessage,
        regenerateAssistantMsg: Boolean = true
    ) {
        val session = getOrCreateSession(conversationId)
        session.getJob()?.cancel()

        val job = appScope.launch {
            try {
                if (message.role == MessageRole.USER) {
                    // 如果是用户消息，则截止到当前消息
                    // 按消息 id 定位节点: 消息对象在生成过程中会被变换复制, 按内容 equals 匹配可能失配
                    // 失配会拿到 -1 -> 空 messageRange -> 空对话生成 -> "重新生成不好使"
                    session.saveMutex.withLock {
                        val conversation = session.state.value
                        val node = conversation.getMessageNodeByMessageId(message.id)
                        if (node == null) {
                            Log.w(TAG, "regenerateAtMessage: node not found for message ${message.id}")
                            return@launch
                        }
                        val indexAt = conversation.messageNodes.indexOf(node)
                        val newConversation = conversation.copy(
                            messageNodes = conversation.messageNodes.subList(0, indexAt + 1)
                        )
                        saveConversation(conversationId, newConversation)
                    }
                    handleMessageComplete(conversationId)
                } else {
                    if (regenerateAssistantMsg) {
                        val conversation = session.state.value
                        val node = conversation.getMessageNodeByMessageId(message.id)
                        if (node == null) {
                            Log.w(TAG, "regenerateAtMessage: node not found for message ${message.id}")
                            return@launch
                        }
                        val nodeIndex = conversation.messageNodes.indexOf(node)
                        handleMessageComplete(conversationId, messageRange = 0..<nodeIndex)
                    } else {
                        session.saveMutex.withLock {
                            saveConversation(conversationId, session.state.value)
                        }
                    }
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                // 旧生成任务被 cancel 时会抛取消异常, 属正常流程, 不能当错误上报
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.e(TAG, "regenerateAtMessage failed, conversationId=$conversationId", e)
                addError(e, conversationId, title = context.getString(R.string.error_title_regenerate_message))
            }
        }

        session.setJob(job)
    }

    // ---- 处理工具调用审批 ----

    fun handleToolApproval(
        conversationId: Uuid,
        toolCallId: String,
        approved: Boolean,
        reason: String = "",
        answer: String? = null,
    ) {
        val session = getOrCreateSession(conversationId)
        session.getJob()?.cancel()

        val job = appScope.launch {
            try {
                val newApprovalState = when {
                    answer != null -> ToolApprovalState.Answered(answer)
                    approved -> ToolApprovalState.Approved
                    else -> ToolApprovalState.Denied(reason)
                }

                val updatedNodes = session.saveMutex.withLock {
                    val conversation = session.state.value
                    val updatedNodes = conversation.messageNodes.map { node ->
                        node.copy(
                            messages = node.messages.map { msg ->
                                msg.copy(
                                    parts = msg.parts.map { part ->
                                        when {
                                            part is UIMessagePart.Tool && part.toolCallId == toolCallId -> {
                                                part.copy(approvalState = newApprovalState)
                                            }

                                            else -> part
                                        }
                                    }
                                )
                            }
                        )
                    }
                    val updatedConversation = conversation.copy(messageNodes = updatedNodes)
                    saveConversation(conversationId, updatedConversation)
                    updatedNodes
                }

                // Check if there are still pending tools
                val hasPendingTools = updatedNodes.any { node ->
                    node.currentMessage.parts.any { part ->
                        part is UIMessagePart.Tool && part.isPending
                    }
                }

                // Only continue generation when all pending tools are handled
                if (!hasPendingTools) {
                    handleMessageComplete(conversationId)
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                Log.e(TAG, "handleToolApproval failed, conversationId=$conversationId, toolCallId=$toolCallId", e)
                addError(e, conversationId, title = context.getString(R.string.error_title_tool_approval))
            }
        }

        session.setJob(job)
    }

    // ---- 处理消息补全 ----

    private suspend fun handleMessageComplete(
        conversationId: Uuid,
        messageRange: ClosedRange<Int>? = null,
        // 只加在本轮请求末尾的临时消息 (如 AI 来电接通后的隐藏提示): 不落库、不显示
        transientTailMessage: UIMessage? = null,
    ) {
        // 通话中: 每一轮都临时带上内置通话规则 (不落库、不显示)
        @Suppress("NAME_SHADOWING")
        val transientTailMessage: UIMessage? = transientTailMessage
            ?: if (VoiceCallService.activeConversationId.value == conversationId.toString()) {
                UIMessage.user(VOICE_CALL_RULES)
            } else null
        val settings = settingsStore.settingsFlow.first()
        val initialConversation = getConversationFlow(conversationId).value
        val assistant = settings.getAssistantById(initialConversation.assistantId)
            ?: settings.getCurrentAssistant()
        val model = settings.findModelById(assistant.chatModelId ?: settings.chatModelId) ?: return

        val senderName = if (assistant.useAssistantAvatar) {
            assistant.name.ifEmpty { context.getString(R.string.assistant_page_default_assistant) }
        } else {
            model.displayName
        }

        // session 需要在 runCatching 外声明，以便 .onSuccess 中也能访问 saveMutex
        val session = getOrCreateSession(conversationId)

        // 流式节流状态: 上次应用快照的时间戳 (见下方 collect 内注释)
        var lastStreamApplyAt = 0L
        // 最近一帧的累计快照: 节流可能跳过最后一帧, 完成时用它补刷, 防止结尾截断
        var latestStreamMessages: List<UIMessage>? = null
        // 尾帧补刷: 节流窗口内到达的帧不会被丢, 窗口结束时补刷最新一帧 (否则最后一段要等下一帧或整轮结束才显示)
        var trailingFlushJob: Job? = null
        val streamApplyLock = Any()
        var latestStreamSeq = 0L
        var appliedStreamSeq = 0L
        // 把最新快照刷到会话; 已刷过的 (或更旧的) 不再刷, 防止补刷协程和 collect 交错把旧帧盖回去
        fun applyLatestStreamSnapshot(): List<UIMessage>? = synchronized(streamApplyLock) {
            val snapshot = latestStreamMessages ?: return null
            if (latestStreamSeq <= appliedStreamSeq) return null
            appliedStreamSeq = latestStreamSeq
            lastStreamApplyAt = System.currentTimeMillis()
            updateConversation(conversationId, getConversationFlow(conversationId).value.updateCurrentMessages(snapshot))
            snapshot
        }

        runCatching {

            // reset suggestions
            updateConversation(conversationId, initialConversation.copy(chatSuggestions = emptyList()))

            // memory tool
            if (!model.abilities.contains(ModelAbility.TOOL)) {
                if (settings.enableWebSearch || mcpManager.getAllAvailableTools().isNotEmpty()) {
                    addError(
                        IllegalStateException(context.getString(R.string.tools_warning)),
                        conversationId,
                        title = context.getString(R.string.error_title_tool_unavailable)
                    )
                }
            }

            // check invalid messages
            checkInvalidMessages(conversationId)
            val conversation = getConversationFlow(conversationId).value

            // start generating
            coroutineScope {
            generationHandler.generateText(
                settings = settings,
                model = model,
                processingStatus = session.processingStatus,
                messages = conversation.currentMessages.let {
                    if (messageRange != null) {
                        it.subList(messageRange.start, messageRange.endInclusive + 1)
                    } else {
                        it
                    }
                }.let { msgs ->
                    // 临时提示追加在最末尾, 不改动前面的消息 (保持 prompt cache 前缀)
                    if (transientTailMessage != null) msgs + transientTailMessage else msgs
                },
                assistant = assistant,
                conversationSystemPrompt = conversation.customSystemPrompt,
                workspaceCwd = conversation.workspaceCwd,
                memories = if (assistant.useGlobalMemory) {
                    memoryRepository.getGlobalMemories()
                } else {
                    memoryRepository.getMemoriesOfAssistant(assistant.id.toString())
                },
                inputTransformers = buildList {
                    addAll(inputTransformers)
                    add(templateTransformer)
                    add(workspaceReminderTransformer)
                },
                outputTransformers = outputTransformers,
                tools = buildList {
                    if (settings.enableWebSearch) {
                        addAll(createSearchTools(settings))
                    }
addAll(localTools.getTools(assistant.localTools, me.rerere.rikkahub.data.ai.tools.ToolInvocationContext(
    callerAssistantId = assistant.id.toString(),
    callerConversationId = conversationId.toString(),
)))
                    // System tools (location, notifications, calendar, alarm, camera)
                    val systemToolsOptions = settings.systemToolsSetting.getEnabledOptions().toMutableSet()
                    // 如果存在启用的外置记忆库，始终启用 supabase_query 工具
                    if (settings.externalMemories.any { it.enabled }) {
                        systemToolsOptions.add(me.rerere.rikkahub.data.ai.tools.SystemToolOption.SupabaseQuery)
                    }
                    // 监测模式开启时始终提供监测名单管理工具
                    if (settings.proactiveMessageSetting.watchModeEnabled) {
                        systemToolsOptions.add(me.rerere.rikkahub.data.ai.tools.SystemToolOption.AppWatchlist)
                    }
                    if (systemToolsOptions.isNotEmpty()) {
                        val systemTools = SystemTools(context, settings)
                        addAll(systemTools.getTools(systemToolsOptions, conversation.currentMessages, filesManager))
                    }
                    // 监测模式开启时提供截屏查岗工具（系统截屏开关/屏幕自动化已挂则不重复）
                    if (settings.proactiveMessageSetting.watchModeEnabled &&
                        me.rerere.rikkahub.data.ai.tools.LocalToolOption.ScreenAutomation !in assistant.localTools &&
                        me.rerere.rikkahub.data.ai.tools.SystemToolOption.Screenshot !in systemToolsOptions
                    ) {
                        val peekTool = me.rerere.rikkahub.data.ai.tools.local.takeScreenshotTool(context)
                        // 「免确认直看」开启: 后台查岗/聊天里的截屏都不再等审批
                        // (否则监测提醒在后台生成时截屏会停在 Pending, 她不在 App 里就永远批不了)
                        add(
                            if (settings.proactiveMessageSetting.watchPeekAutoApprove) {
                                peekTool.copy(needsApproval = false)
                            } else peekTool
                        )
                    }
                    addAll(createWorkspaceToolsIfReady(assistant.workspaceId?.toString(), conversation.workspaceCwd))
                    if (assistant.enabledSkills.isNotEmpty()) {
                        addAll(
                            createSkillTools(
                                enabledSkills = assistant.enabledSkills,
                                allSkills = skillManager.listSkills(),
                                skillManager = skillManager,
                            )
                        )
                    }
                    mcpManager.getAllAvailableTools().forEach { (serverId, tool) ->
                        add(
                            Tool(
                                name = ToolNaming.buildMcpToolName(serverId, tool.name),
                                description = tool.description ?: "",
                                parameters = { tool.inputSchema },
                                needsApproval = tool.needsApproval,
                                execute = {
                                    mcpManager.callTool(serverId, tool.name, it.jsonObject)
                                },
                            )
                        )
                    }
                    // 小乖特权卡（聊天与心跳两处装配点同步插入，保持前缀同构）
                if (settings.privilegeCardSetting.enabled) {
                    add(createPrivilegeCardTool(context, settingsStore))
                }
                // 撤回气泡（聊天与心跳两处装配点同步插入，保持前缀同构）
                if (assistant.allowRecallBubbles) {
                    val recallSource = conversation.currentMessages
                    add(me.rerere.rikkahub.data.ai.tools.createRecallBubblesTool { recallSource })
                }
                // 联系人资料：助手设置自己的昵称 / Rely ID / 地区（聊天与心跳两处装配点同步插入）
                add(me.rerere.rikkahub.data.ai.tools.createSetMyProfileTool(settingsStore, assistant.id))
                // 经期记录（始终注册，聊天与心跳两处装配点同步插入）
                add(me.rerere.rikkahub.data.period.createRecordPeriodTool(settingsStore))
                // 拉黑后申请解除（始终注册，聊天与心跳两处装配点同步插入，保持前缀同构）
                add(createRequestUnblockToolFor(assistant.id, conversationId))
                // 拍一拍（始终注册，聊天与心跳两处装配点同步插入，保持前缀同构）
                add(me.rerere.rikkahub.data.ai.tools.createPatUserTool(settingsStore, assistant.id))
                // 玩具（配过玩具才注册，聊天与心跳两处装配点同步插入）
                if (me.rerere.rikkahub.data.toy.ToyManager.hasPairedToy(context)) {
                    addAll(me.rerere.rikkahub.data.ai.tools.createToyTools(context))
                }
                // 学习（始终注册，聊天与心跳两处装配点同步插入）
                addAll(me.rerere.rikkahub.data.ai.tools.createStudyTools())
                // Plugin tools
                    addAll(pluginToolProvider.getTools())
                },
                pluginPromptInjections = pluginToolProvider.getPluginPromptInjections(),
                conversationId = conversationId.toString(),
            ).onCompletion {
                // 取消 Live Update 通知
                cancelLiveUpdateNotification(conversationId)

                // 节流可能吞掉了最后一帧, 完成时把最终完整文本强制刷上去, 否则结尾截断
                trailingFlushJob?.cancel()
                trailingFlushJob = null
                applyLatestStreamSnapshot()

                // 可能被取消了，或者意外结束，兜底更新
                val updatedConversation = getConversationFlow(conversationId).value.copy(
                    messageNodes = getConversationFlow(conversationId).value.messageNodes.map { node ->
                        node.copy(messages = node.messages.map { it.finishReasoning() })
                    },
                    updateAt = Instant.now()
                )
                updateConversation(conversationId, updatedConversation)

                // Show notification if app is not in foreground
                if (!isForeground.value && settings.displaySetting.enableNotificationOnMessageGeneration) {
                    sendGenerationDoneNotification(conversationId, senderName)
                }
            }.collect { chunk ->
                when (chunk) {
                    is GenerationChunk.Messages -> {
                        // 流式节流: SSE 碎片频率远高于 UI 刷新需要 (一秒几十个),
                        // 每帧都全量重组消息列表会砸掉 UI 线程, 表现为"卡一下吐一大段"。
                        // chunk.messages 是累计快照, 丢弃中间帧安全; 最终帧由 onCompletion 兜底
                        // 去掉临时提示: 输出快照 = 输入消息 + 新回复, 临时提示按 id 剔除后与已存节点按位置对齐
                        val chunkMessages = if (transientTailMessage != null) {
                            chunk.messages.filter { it.id != transientTailMessage.id }
                        } else {
                            chunk.messages
                        }
                        synchronized(streamApplyLock) {
                            latestStreamMessages = chunkMessages
                            latestStreamSeq++
                        }
                        val sinceLast = System.currentTimeMillis() - lastStreamApplyAt
                        if (sinceLast >= STREAM_APPLY_INTERVAL_MS) {
                            trailingFlushJob?.cancel()
                            trailingFlushJob = null
                            applyLatestStreamSnapshot()

                            // 如果应用不在前台，发送 Live Update 通知
                            if (!isForeground.value && settings.displaySetting.enableNotificationOnMessageGeneration && settings.displaySetting.enableLiveUpdateNotification) {
                                sendLiveUpdateNotification(conversationId, chunkMessages, senderName)
                            }
                        } else if (trailingFlushJob?.isActive != true) {
                            // 窗口内的帧: 到点补刷 (补刷时取当时最新的快照)
                            trailingFlushJob = launch {
                                delay(STREAM_APPLY_INTERVAL_MS - sinceLast)
                                applyLatestStreamSnapshot()
                            }
                        }
                    }
                }
            }
            }
        }.onFailure {
            // 取消 Live Update 通知
            cancelLiveUpdateNotification(conversationId)

            it.printStackTrace()
            addError(it, conversationId, title = context.getString(R.string.error_title_generation))
            Logging.log(TAG, "handleMessageComplete: $it")
            Logging.log(TAG, it.stackTraceToString())
        }.onSuccess {
            val finalConversation = session.saveMutex.withLock {
                val latest = getConversationFlow(conversationId).value
                saveConversation(conversationId, latest)
                latest
            }

            // 自动唤起网易云音乐：扫描刚完成的 assistant 文本中的 orpheus:// scheme
            try {
                val lastAssistantMessage = finalConversation.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                val messageText = lastAssistantMessage?.toText() ?: ""
                launchNeteaseCloudMusic(messageText)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to launch NetEase Cloud Music", e)
            }

            // 检测并执行 [JUMP] 标记 - 正常聊天中的切屏（AI总是可以跳转，不需要开关）
            try {
                val lastAssistantMessage = finalConversation.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                val rawText = lastAssistantMessage?.parts?.filterIsInstance<UIMessagePart.Text>()
                    ?.joinToString("\n") { it.text } ?: ""
                if (rawText.contains("[JUMP]", ignoreCase = true)) {
                    // 从展示给用户的消息文本中移除 [JUMP] 标记
                    val cleanedText = rawText.replace("\\[JUMP]".toRegex(RegexOption.IGNORE_CASE), "").trim()
                    if (lastAssistantMessage != null && cleanedText != rawText) {
                        val cleanedMessage = lastAssistantMessage.copy(
                            parts = lastAssistantMessage.parts.map { part ->
                                if (part is UIMessagePart.Text) {
                                    UIMessagePart.Text(part.text.replace("\\[JUMP]".toRegex(RegexOption.IGNORE_CASE), "").trim())
                                } else {
                                    part
                                }
                            }
                        )
                        // 更新对话状态并持久化
                        val cleanedConversation = finalConversation.copy(
                            messageNodes = finalConversation.messageNodes.map { node ->
                                node.copy(
                                    messages = node.messages.map { msg ->
                                        if (msg.id == cleanedMessage.id) cleanedMessage else msg
                                    }
                                )
                            }
                        )
                        updateConversation(conversationId, cleanedConversation)
                        saveConversation(conversationId, cleanedConversation)
                    }
                    // 拉起 RouteActivity 切屏（正常聊天中不受时间阈值限制）
                    val jumpIntent = Intent(context, RouteActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                        putExtra("conversationId", conversationId.toString())
                    }
                    context.startActivity(jumpIntent)
                    Log.d(TAG, "[JUMP] detected in normal chat, force jump to conversation $conversationId")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to handle [JUMP] in normal chat", e)
            }

            // 触发 message_received 事件钩子
            // 同 message_sent: 用 appScope.launch 提交独立协程, 不阻塞 handleMessageComplete
            // 后续的标题生成/建议生成等流程, 也不随上一条消息的 job 取消而中断。
            runCatching {
                val lastAssistantMessage = finalConversation.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                val eventData = JsonObject(
                    mapOf(
                        "assistant_id" to JsonPrimitive(assistant.id.toString()),
                        "conversation_id" to JsonPrimitive(conversationId.toString()),
                        "message" to JsonPrimitive(lastAssistantMessage?.toText() ?: ""),
                        "role" to JsonPrimitive("assistant"),
                        "timestamp" to JsonPrimitive(System.currentTimeMillis())
                    )
                )
                appScope.launch {
                    try {
                        pluginLoader.callEvent("message_received", eventData)
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to trigger message_received event", e)
                    }
                }
            }.onFailure { e ->
                Log.w(TAG, "Failed to trigger message_received event", e)
            }

            launchWithConversationReference(conversationId) {
                generateTitle(conversationId, finalConversation)
            }
            launchWithConversationReference(conversationId) {
                generateSuggestion(conversationId, finalConversation)
            }

            // 保存 AI 回复到外置记忆库
            // 与用户消息一致：appScope.launch fire-and-forget，不随本条消息的 job 取消而中断；
            // 失败时入队自动重试，并携带消息原始时间戳。
            try {
                val externalMemoryConfigs = settings.externalMemories.filter {
                    it.enabled && it.id in assistant.externalMemoryIds && it.autoSaveMessages
                }
                if (externalMemoryConfigs.isNotEmpty()) {
                    val lastAssistantMessage = finalConversation.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                    // 表情包 Image part 转成 "[表情包:标签]" 进记忆库, 不被丢弃
                    val messageText = (lastAssistantMessage?.let { aiMsg ->
                        runCatching { buildExternalMemoryText(aiMsg.parts) }.getOrElse { aiMsg.toText() }
                    } ?: "").let { text ->
                        // 拉黑期间的回复: 记忆库里标明被拒收
                        if (text.isNotBlank() && lastAssistantMessage != null &&
                            contactRejects(assistant.id, lastAssistantMessage)
                        ) "（被拒收）$text" else text
                    }
                    val assistantMessageCreatedAt = lastAssistantMessage?.let {
                        me.rerere.rikkahub.data.service.formatSupabaseTimestamp(it.createdAt)
                    }
                    if (messageText.isNotBlank()) {
                        externalMemoryConfigs.forEach { config ->
                            appScope.launch {
                                val result = me.rerere.rikkahub.data.service.ExternalMemoryService(config).saveMessage(
                                    assistantId = assistant.id.toString(),
                                    conversationId = conversationId.toString(),
                                    role = "assistant",
                                    content = messageText,
                                    originalCreatedAt = assistantMessageCreatedAt,
                                )
                                if (result.isFailure) {
                                    Log.w(TAG, "Failed to save assistant message to external memory ${config.name}", result.exceptionOrNull())
                                    runCatching {
                                        me.rerere.rikkahub.data.service.ExternalMemoryRetryQueue.enqueue(
                                            config = config,
                                            assistantId = assistant.id.toString(),
                                            conversationId = conversationId.toString(),
                                            role = "assistant",
                                            content = messageText,
                                            originalCreatedAt = assistantMessageCreatedAt,
                                        )
                                    }.onFailure {
                                        Log.w(TAG, "Failed to enqueue assistant message retry", it)
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to save assistant message to external memory", e)
            }

            // 撤回同步: 本轮回复里调用了 recall_bubbles 时, 把被撤回的那几条在记忆库里的旧行
            // 换成带「（我撤回了：…）」记号的新行; 网关只记「我说错话后收回」这件事。失败交给对账兜底。
            try {
                val lastAssistant = finalConversation.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
                val recallConfigs = settings.externalMemories.filter {
                    it.enabled && it.id in assistant.externalMemoryIds && it.autoSaveMessages
                }
                if (lastAssistant != null && recallConfigs.isNotEmpty() && lastAssistant.parts.any {
                        it is UIMessagePart.Tool && it.toolName == me.rerere.rikkahub.data.ai.tools.RECALL_TOOL_NAME && it.isExecuted
                    }
                ) {
                    val allMsgs = finalConversation.currentMessages
                    val before = me.rerere.rikkahub.data.ai.tools.buildRecallMap(allMsgs.filter { it.id != lastAssistant.id })
                    val after = me.rerere.rikkahub.data.ai.tools.buildRecallMap(allMsgs)
                    after.forEach { (targetId, state) ->
                        if (before[targetId] == state) return@forEach
                        val target = allMsgs.firstOrNull { it.id.toString() == targetId } ?: return@forEach
                        val oldState = before[targetId]
                        val oldPlain = target.textForMemory(oldState)
                        val oldRich = runCatching { buildExternalMemoryText(target.partsForMemory(oldState)) }.getOrElse { oldPlain }
                        val newPlain = target.textForMemory(state)
                        val newRich = runCatching { buildExternalMemoryText(target.partsForMemory(state)) }.getOrElse { newPlain }
                        val createdAt = me.rerere.rikkahub.data.service.formatSupabaseTimestamp(target.createdAt)
                        recallConfigs.forEach { config ->
                            appScope.launch {
                                me.rerere.rikkahub.data.service.ExternalMemoryService(config).replaceMessageContent(
                                    assistantId = assistant.id.toString(),
                                    conversationId = conversationId.toString(),
                                    role = "assistant",
                                    oldContents = setOf(oldRich, oldPlain),
                                    newContent = newRich,
                                    originalCreatedAt = createdAt,
                                ).onFailure {
                                    Log.w(TAG, "Recall sync failed for ${config.name}", it)
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Recall sync to external memory failed", e)
            }
        }
    }

    /**
     * 与正常聊天完全一致的一代输入（工具列表/记忆/插件注入/输入转换器/会话级系统提示）。
     *
     * 供心跳等旁路生成链路复用：工具列表会渲染进系统提示词，与聊天差一个工具、
     * 前缀就分叉，provider 端缓存全量 miss。
     * 注意：sendMessage 内联的同名构造逻辑必须与本函数保持一致，改动时两处同步。
     */
    internal data class ChatAlignedInputs(
        val tools: List<Tool>,
        val memories: List<AssistantMemory>,
        val pluginPromptInjections: List<String>,
        val inputTransformers: List<InputMessageTransformer>,
        val conversationSystemPrompt: String?,
        val workspaceCwd: String?,
    )

    internal suspend fun buildChatAlignedInputs(
        conversation: Conversation?,
        assistant: Assistant,
        settings: Settings,
        conversationId: Uuid,
    ): ChatAlignedInputs {
        return ChatAlignedInputs(
            tools = buildList {
                if (settings.enableWebSearch) {
                    addAll(createSearchTools(settings))
                }
                addAll(localTools.getTools(assistant.localTools, me.rerere.rikkahub.data.ai.tools.ToolInvocationContext(
                    callerAssistantId = assistant.id.toString(),
                    callerConversationId = conversationId.toString(),
                )))
                // System tools (location, notifications, calendar, alarm, camera)
                val systemToolsOptions = settings.systemToolsSetting.getEnabledOptions().toMutableSet()
                // 如果存在启用的外置记忆库，始终启用 supabase_query 工具
                if (settings.externalMemories.any { it.enabled }) {
                    systemToolsOptions.add(me.rerere.rikkahub.data.ai.tools.SystemToolOption.SupabaseQuery)
                }
                // 监测模式开启时始终提供监测名单管理工具 (与正常聊天装配保持一致, 前缀缓存才不会 miss)
                if (settings.proactiveMessageSetting.watchModeEnabled) {
                    systemToolsOptions.add(me.rerere.rikkahub.data.ai.tools.SystemToolOption.AppWatchlist)
                }
                if (systemToolsOptions.isNotEmpty()) {
                    val systemTools = SystemTools(context, settings)
                    addAll(systemTools.getTools(systemToolsOptions, conversation?.currentMessages ?: emptyList(), filesManager))
                }
                addAll(createWorkspaceToolsIfReady(assistant.workspaceId?.toString(), conversation?.workspaceCwd))
                if (assistant.enabledSkills.isNotEmpty()) {
                    addAll(
                        createSkillTools(
                            enabledSkills = assistant.enabledSkills,
                            allSkills = skillManager.listSkills(),
                            skillManager = skillManager,
                        )
                    )
                }
                mcpManager.getAllAvailableTools().forEach { (serverId, tool) ->
                    add(
                        Tool(
                            name = ToolNaming.buildMcpToolName(serverId, tool.name),
                            description = tool.description ?: "",
                            parameters = { tool.inputSchema },
                            needsApproval = tool.needsApproval,
                            execute = {
                                mcpManager.callTool(serverId, tool.name, it.jsonObject)
                            },
                        )
                    )
                }
                // 小乖特权卡（聊天与心跳两处装配点同步插入，保持前缀同构）
                if (settings.privilegeCardSetting.enabled) {
                    add(createPrivilegeCardTool(context, settingsStore))
                }
                // 撤回气泡（聊天与心跳两处装配点同步插入，保持前缀同构）
                if (assistant.allowRecallBubbles) {
                    val recallSource = conversation?.currentMessages ?: emptyList()
                    add(me.rerere.rikkahub.data.ai.tools.createRecallBubblesTool { recallSource })
                }
                // 联系人资料：助手设置自己的昵称 / Rely ID / 地区（聊天与心跳两处装配点同步插入）
                add(me.rerere.rikkahub.data.ai.tools.createSetMyProfileTool(settingsStore, assistant.id))
                // 经期记录（始终注册，聊天与心跳两处装配点同步插入）
                add(me.rerere.rikkahub.data.period.createRecordPeriodTool(settingsStore))
                // 拉黑后申请解除（始终注册，聊天与心跳两处装配点同步插入，保持前缀同构）
                add(createRequestUnblockToolFor(assistant.id, conversationId))
                // 拍一拍（始终注册，聊天与心跳两处装配点同步插入，保持前缀同构）
                add(me.rerere.rikkahub.data.ai.tools.createPatUserTool(settingsStore, assistant.id))
                // 玩具（配过玩具才注册，聊天与心跳两处装配点同步插入）
                if (me.rerere.rikkahub.data.toy.ToyManager.hasPairedToy(context)) {
                    addAll(me.rerere.rikkahub.data.ai.tools.createToyTools(context))
                }
                // 学习（始终注册，聊天与心跳两处装配点同步插入）
                addAll(me.rerere.rikkahub.data.ai.tools.createStudyTools())
                // Plugin tools
                addAll(pluginToolProvider.getTools())
            },
            memories = if (assistant.useGlobalMemory) {
                memoryRepository.getGlobalMemories()
            } else {
                memoryRepository.getMemoriesOfAssistant(assistant.id.toString())
            },
            pluginPromptInjections = pluginToolProvider.getPluginPromptInjections(),
            inputTransformers = buildList {
                addAll(inputTransformers)
                add(templateTransformer)
                add(workspaceReminderTransformer)
            },
            conversationSystemPrompt = conversation?.customSystemPrompt,
            workspaceCwd = conversation?.workspaceCwd,
        )
    }

    private suspend fun createWorkspaceToolsIfReady(workspaceId: String?, cwd: String? = null): List<Tool> {
        if (workspaceId.isNullOrBlank()) return emptyList()
        val workspace = workspaceRepository.getById(workspaceId) ?: return emptyList()
        if (workspace.shellStatus != WorkspaceShellStatus.READY.name) {
            Log.d(
                TAG,
                "createWorkspaceToolsIfReady: skip workspace tools, workspace=$workspaceId, status=${workspace.shellStatus}"
            )
            return emptyList()
        }
        return createWorkspaceTools(workspaceId, workspaceRepository, cwd)
    }

    // ---- 检查无效消息 ----

    private fun checkInvalidMessages(conversationId: Uuid) {
        val conversation = getConversationFlow(conversationId).value
        var messagesNodes = conversation.messageNodes

        // 移除无效 tool (未执行的 Tool)
        messagesNodes = messagesNodes.mapIndexed { _, node ->
            // Check for Tool type with non-executed tools
            val hasPendingTools = node.currentMessage.getTools().any { !it.isExecuted }

            if (hasPendingTools) {
                // Keep messages that are ready to resume, such as approved/denied/answered tools.
                val hasResumableTool = node.currentMessage.getTools().any {
                    !it.isExecuted && it.approvalState.canResumeToolExecution()
                }
                if (hasResumableTool) {
                    return@mapIndexed node
                }

                // If all tools are executed, it's valid
                val allToolsExecuted = node.currentMessage.getTools().all { it.isExecuted }
                if (allToolsExecuted && node.currentMessage.getTools().isNotEmpty()) {
                    return@mapIndexed node
                }

                // Remove messages that still have unresolved tool approvals.
                return@mapIndexed node.copy(
                    messages = node.messages.filter { it.id != node.currentMessage.id },
                    selectIndex = node.selectIndex - 1
                )
            }
            node
        }

        // 更新index
        messagesNodes = messagesNodes.map { node ->
            if (node.messages.isNotEmpty() && node.selectIndex !in node.messages.indices) {
                node.copy(selectIndex = 0)
            } else {
                node
            }
        }

        // 移除无效消息
        messagesNodes = messagesNodes.filter { it.messages.isNotEmpty() }

        updateConversation(conversationId, conversation.copy(messageNodes = messagesNodes))
    }

    private fun cancelToolByUser(tool: UIMessagePart.Tool): UIMessagePart.Tool {
        return tool.copy(
            output = listOf(
                UIMessagePart.Text(
                    """{"status":"cancelled","error":"Generation cancelled by user before tool execution completed."}"""
                )
            ),
            approvalState = ToolApprovalState.Denied("Generation cancelled by user")
        )
    }

    // ---- 生成标题 ----

    suspend fun generateTitle(
        conversationId: Uuid,
        conversation: Conversation,
        force: Boolean = false
    ) {
        val shouldGenerate = when {
            force -> true
            conversation.title.isBlank() -> true
            else -> false
        }
        if (!shouldGenerate) return

        runCatching {
            val settings = settingsStore.settingsFlow.first()
            val model = settings.findModelById(settings.titleModelId) ?: return
            val provider = model.findProvider(settings.providers) ?: return

            val providerHandler = providerManager.getProviderByType(provider)
            val result = providerHandler.generateText(
                providerSetting = provider,
                messages = listOf(
                    UIMessage.user(
                        prompt = settings.titlePrompt.applyPlaceholders(
                            "locale" to Locale.getDefault().displayName,
                            "content" to conversation.currentMessages
                                .takeLast(4).joinToString("\n\n") { it.summaryAsText() })
                    ),
                ),
                params = TextGenerationParams(
                    model = model,
                    reasoningLevel = ReasoningLevel.OFF,
                ),
            )

            val session = getOrCreateSession(conversationId)
            session.saveMutex.withLock {
                // 生成完，conversation可能不是最新了，因此需要重新获取
                conversationRepo.getConversationById(conversation.id)?.let {
                    saveConversation(
                        conversationId,
                        it.copy(title = result.choices[0].message?.toText()?.trim() ?: "")
                    )
                }
            }
        }.onFailure {
            it.printStackTrace()
            Log.e(TAG, "generateTitle failed, conversationId=$conversationId", it)
            addError(
                error = it,
                conversationId = conversationId,
                title = context.getString(R.string.error_title_generate_title),
                solution = ChatErrorSolution.CheckTitleModelSettings,
            )
        }
    }

    // ---- 生成建议 ----

    suspend fun generateSuggestion(conversationId: Uuid, conversation: Conversation) {
        runCatching {
            val settings = settingsStore.settingsFlow.first()
            val model = settings.findModelById(settings.suggestionModelId) ?: return
            val provider = model.findProvider(settings.providers) ?: return

            val session = getOrCreateSession(conversationId)
            session.saveMutex.withLock {
                updateConversation(
                    conversationId,
                    session.state.value.copy(chatSuggestions = emptyList())
                )
            }

            val providerHandler = providerManager.getProviderByType(provider)
            val result = providerHandler.generateText(
                providerSetting = provider,
                messages = listOf(
                    UIMessage.user(
                        settings.suggestionPrompt.applyPlaceholders(
                            "locale" to Locale.getDefault().displayName,
                            "content" to conversation.currentMessages
                                .takeLast(8).joinToString("\n\n") { it.summaryAsText() }),
                    )
                ),
                params = TextGenerationParams(
                    model = model,
                    reasoningLevel = ReasoningLevel.OFF,
                ),
            )
            val suggestions =
                result.choices[0].message?.toText()?.split("\n")?.map { it.trim() }
                    ?.filter { it.isNotBlank() } ?: emptyList()

            session.saveMutex.withLock {
                val latestConversation = conversationRepo.getConversationById(conversationId)
                    ?: session.state.value
                saveConversation(
                    conversationId,
                    latestConversation.copy(
                        chatSuggestions = suggestions.take(10)
                    )
                )
            }
        }.onFailure {
            it.printStackTrace()
            Log.e(TAG, "generateSuggestion failed, conversationId=$conversationId", it)
        }
    }

    // ---- 压缩对话历史 ----

    suspend fun compressConversation(
        conversationId: Uuid,
        conversation: Conversation,
        additionalPrompt: String,
        targetTokens: Int,
        keepRecentMessages: Int = 32
    ): Result<Unit> = runCatching {
        val settings = settingsStore.settingsFlow.first()
        val model = settings.findModelById(settings.compressModelId)
            ?: settings.getCurrentChatModel()
            ?: throw IllegalStateException("No model available for compression")
        val provider = model.findProvider(settings.providers)
            ?: throw IllegalStateException("Provider not found")

        val providerHandler = providerManager.getProviderByType(provider)

        val maxMessagesPerChunk = 256
        val allMessages = conversation.currentMessages

        // Split messages into those to compress and those to keep
        val messagesToCompress: List<UIMessage>
        val messagesToKeep: List<UIMessage>

        if (keepRecentMessages > 0 && allMessages.size > keepRecentMessages) {
            messagesToCompress = allMessages.dropLast(keepRecentMessages)
            messagesToKeep = allMessages.takeLast(keepRecentMessages)
        } else if (keepRecentMessages > 0) {
            // Not enough messages to compress while keeping recent ones
            throw IllegalStateException(context.getString(R.string.chat_page_compress_not_enough_messages))
        } else {
            messagesToCompress = allMessages
            messagesToKeep = emptyList()
        }

        fun splitMessages(messages: List<UIMessage>): List<List<UIMessage>> {
            if (messages.size <= maxMessagesPerChunk) return listOf(messages)
            val mid = messages.size / 2
            val left = splitMessages(messages.subList(0, mid))
            val right = splitMessages(messages.subList(mid, messages.size))
            return left + right
        }

        suspend fun compressMessages(messages: List<UIMessage>): String {
            val contentToCompress = messages.joinToString("\n\n") { it.summaryAsText() }
            val prompt = settings.compressPrompt.applyPlaceholders(
                "content" to contentToCompress,
                "target_tokens" to targetTokens.toString(),
                "additional_context" to if (additionalPrompt.isNotBlank()) {
                    "Additional instructions from user: $additionalPrompt"
                } else "",
                "locale" to Locale.getDefault().displayName
            )

            val result = providerHandler.generateText(
                providerSetting = provider,
                messages = listOf(UIMessage.user(prompt)),
                params = TextGenerationParams(
                    model = model,
                ),
            )

            return result.choices[0].message?.toText()?.trim()
                ?: throw IllegalStateException("Failed to generate compressed summary")
        }

        val compressedSummaries = coroutineScope {
            splitMessages(messagesToCompress)
                .map { chunk -> async { compressMessages(chunk) } }
                .awaitAll()
        }

        // Create new conversation with compressed history as multiple user messages + kept messages
        val newMessageNodes = buildList {
            compressedSummaries.forEach { summary ->
                add(UIMessage.user(summary).toMessageNode())
            }
            addAll(messagesToKeep.map { it.toMessageNode() })
        }
        val newConversation = conversation.copy(
            messageNodes = newMessageNodes,
            chatSuggestions = emptyList(),
        )

        saveConversation(conversationId, newConversation)
    }

    // ---- 通知 ----

    private fun sendGenerationDoneNotification(conversationId: Uuid, senderName: String) {
        // 先取消 Live Update 通知
        cancelLiveUpdateNotification(conversationId)

        val conversation = getConversationFlow(conversationId).value
        context.sendNotification(
            channelId = CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID,
            notificationId = 1
        ) {
            title = senderName
            content = conversation.currentMessages.lastOrNull()?.toText()?.take(50)?.trim() ?: ""
            autoCancel = true
            useDefaults = true
            category = NotificationCompat.CATEGORY_MESSAGE
            contentIntent = getPendingIntent(context, conversationId)
            // 通知栏直接回复按钮（后台收到 AI 回复后可直接打字回复）
            actions = listOf(buildDirectReplyAction(context, conversationId, notificationId = 1))
        }
    }

    private fun getLiveUpdateNotificationId(conversationId: Uuid): Int {
        return conversationId.hashCode() + 10000
    }

    private fun sendLiveUpdateNotification(
        conversationId: Uuid,
        messages: List<UIMessage>,
        senderName: String
    ) {
        val lastMessage = messages.lastOrNull() ?: return
        val parts = lastMessage.parts

        // 确定当前状态
        val (chipText, statusText, contentText) = determineNotificationContent(parts)

        context.sendNotification(
            channelId = CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID,
            notificationId = getLiveUpdateNotificationId(conversationId)
        ) {
            title = senderName
            content = contentText
            subText = statusText
            ongoing = true
            onlyAlertOnce = true
            category = NotificationCompat.CATEGORY_PROGRESS
            useBigTextStyle = true
            contentIntent = getPendingIntent(context, conversationId)
            requestPromotedOngoing = true
            shortCriticalText = chipText
        }
    }

    private fun determineNotificationContent(parts: List<UIMessagePart>): Triple<String, String, String> {
        // 检查最近的 part 来确定状态
        val lastReasoning = parts.filterIsInstance<UIMessagePart.Reasoning>().lastOrNull()
        val lastTool = parts.filterIsInstance<UIMessagePart.Tool>().lastOrNull()
        val lastText = parts.filterIsInstance<UIMessagePart.Text>().lastOrNull()

        return when {
            // 正在执行工具
            lastTool != null && !lastTool.isExecuted -> {
                val toolName = ToolNaming.toDisplayName(lastTool.toolName)
                Triple(
                    context.getString(R.string.notification_live_update_chip_tool),
                    context.getString(R.string.notification_live_update_tool, toolName),
                    lastTool.input.take(100)
                )
            }
            // 正在思考（Reasoning 未结束）
            lastReasoning != null && lastReasoning.finishedAt == null -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_thinking),
                    context.getString(R.string.notification_live_update_thinking),
                    lastReasoning.reasoning.takeLast(200)
                )
            }
            // 正在写回复
            lastText != null -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_writing),
                    context.getString(R.string.notification_live_update_writing),
                    lastText.text.takeLast(200)
                )
            }
            // 默认状态
            else -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_writing),
                    context.getString(R.string.notification_live_update_title),
                    ""
                )
            }
        }
    }

    private fun cancelLiveUpdateNotification(conversationId: Uuid) {
        context.cancelNotification(getLiveUpdateNotificationId(conversationId))
    }

    private fun getPendingIntent(context: Context, conversationId: Uuid): PendingIntent {
        val intent = Intent(context, RouteActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("conversationId", conversationId.toString())
        }
        return PendingIntent.getActivity(
            context,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    // ---- 联系人黑名单（拉黑 / 好友申请）----

    /** 这条 assistant 消息是否落在该助手当前的拉黑期间（应被拒收） */
    fun contactRejects(assistantId: Uuid, message: UIMessage): Boolean {
        val assistant = settingsStore.settingsFlow.value.getAssistantById(assistantId) ?: return false
        return assistant.contactRejects(message)
    }

    private fun markContactRejected(conversation: Conversation): Conversation {
        val assistant = settingsStore.settingsFlow.value.getAssistantById(conversation.assistantId)
            ?: return conversation
        if (!assistant.contactBlocked) return conversation
        fun needsMark(m: UIMessage) = assistant.contactRejects(m) && !m.isContactRejected()
        if (conversation.messageNodes.none { node -> node.messages.any { needsMark(it) } }) return conversation
        return conversation.copy(
            messageNodes = conversation.messageNodes.map { node ->
                if (node.messages.none { needsMark(it) }) node
                else node.copy(messages = node.messages.map { if (needsMark(it)) it.markContactRejected() else it })
            }
        )
    }

    private fun createRequestUnblockToolFor(assistantId: Uuid, conversationId: Uuid): Tool =
        createRequestUnblockTool(settingsStore, assistantId) { reason ->
            syncContactEvent(assistantId, conversationId, "system", "【好友申请】$reason")
        }

    private fun contactAssistantName(assistant: Assistant): String =
        assistant.contactName(fallback = context.getString(R.string.assistant_page_default_assistant))

    /** 黑名单相关事件同步到外置记忆库（与聊天消息同一张表，不改表结构） */
    private fun syncContactEvent(assistantId: Uuid, conversationId: Uuid, role: String, content: String) {
        try {
            val settings = settingsStore.settingsFlow.value
            val assistant = settings.getAssistantById(assistantId) ?: return
            val configs = settings.externalMemories.filter {
                it.enabled && it.id in assistant.externalMemoryIds && it.autoSaveMessages
            }
            configs.forEach { config ->
                appScope.launch {
                    val result = me.rerere.rikkahub.data.service.ExternalMemoryService(config).saveMessage(
                        assistantId = assistantId.toString(),
                        conversationId = conversationId.toString(),
                        role = role,
                        content = content,
                    )
                    if (result.isFailure) {
                        Log.w(TAG, "Failed to sync contact event to ${config.name}", result.exceptionOrNull())
                        runCatching {
                            me.rerere.rikkahub.data.service.ExternalMemoryRetryQueue.enqueue(
                                config = config,
                                assistantId = assistantId.toString(),
                                conversationId = conversationId.toString(),
                                role = role,
                                content = content,
                                originalCreatedAt = null,
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "syncContactEvent failed", e)
        }
    }

    /** 该助手最近的会话（与「发消息」一致）；没有则新建一个空会话 */
    private suspend fun resolveContactConversation(assistantId: Uuid): Uuid {
        val latest = runCatching {
            conversationRepo.getConversationsOfAssistant(assistantId).first().firstOrNull()?.id
        }.getOrNull()
        return latest ?: Uuid.random()
    }

    /**
     * 在会话末尾追加一条系统提示（界面: 居中灰字; 上下文: 给 AI 的提醒, 以 user 身份进入, 不改系统提示词），
     * answer = true 时立即让 AI 回复一轮（与监测提醒同一条链路: 追加消息 -> handleMessageComplete）。
     * 若该会话正在生成, 先等它结束再追加, 避免打断回复或与流式写入错位。
     */
    private suspend fun appendContactNotice(
        assistantId: Uuid,
        conversationId: Uuid,
        notice: String,
        reminder: String,
        answer: Boolean,
    ) {
        val session = getOrCreateSession(conversationId)
        session.getJob()?.let { job ->
            if (job.isActive) runCatching { job.join() }
        }
        val job = appScope.launch {
            try {
                session.saveMutex.withLock {
                    val latest = conversationRepo.getConversationById(conversationId)
                        ?: session.state.value.takeIf { it.id == conversationId && it.messageNodes.isNotEmpty() }
                        ?: Conversation.ofId(id = conversationId, assistantId = assistantId, newConversation = true)
                    val message = buildContactNoticeMessage(notice = notice, reminder = reminder)
                    saveConversation(
                        conversationId,
                        latest.copy(
                            messageNodes = latest.messageNodes + message.toMessageNode(),
                            updateAt = Instant.now(),
                        )
                    )
                }
                if (answer) {
                    handleMessageComplete(conversationId)
                }
                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "appendContactNotice failed, conversationId=$conversationId", e)
                addError(e, conversationId, title = context.getString(R.string.error_title_generation))
                runCatching { _generationDoneFlow.emit(conversationId) }
            }
        }
        session.setJob(job)
    }

    /**
     * 拍一拍：宝宝在聊天页双击他的头像。聊天里插入一行居中灰字「我 拍了拍 他{后缀}」，
     * 同时作为提醒进入上下文（不改系统提示词）；不立即触发回复，下一轮他自然会看到。
     */
    fun patAssistant(assistantId: Uuid, conversationId: Uuid) {
        appScope.launch {
            try {
                val settings = settingsStore.settingsFlow.value
                val assistant = settings.getAssistantById(assistantId) ?: return@launch
                val userName = settings.contactUserName()
                val assistantName = contactAssistantName(assistant)
                val suffix = assistant.contactPatSuffix.trim()
                appendContactNotice(
                    assistantId = assistantId,
                    conversationId = conversationId,
                    notice = "我 拍了拍 $assistantName$suffix",
                    reminder = "【系统提醒】${userName}拍了拍你$suffix（微信拍一拍）",
                    answer = true,
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "patAssistant failed", e)
            }
        }
    }

    /** 拉黑 / 手动移出黑名单 */
    fun setContactBlocked(assistantId: Uuid, blocked: Boolean) {
        appScope.launch {
            try {
                val before = settingsStore.settingsFlow.value.getAssistantById(assistantId) ?: return@launch
                if (before.contactBlocked == blocked) return@launch
                settingsStore.update { s ->
                    s.copy(assistants = s.assistants.map { a ->
                        if (a.id != assistantId) a
                        else if (blocked) a.copy(contactBlocked = true, contactBlockedAt = System.currentTimeMillis())
                        else a.copy(contactBlocked = false)
                    })
                }
                val settings = settingsStore.settingsFlow.value
                val userName = settings.contactUserName()
                val assistantName = contactAssistantName(settings.getAssistantById(assistantId) ?: before)
                val conversationId = resolveContactConversation(assistantId)
                if (blocked) {
                    syncContactEvent(assistantId, conversationId, "system", "【系统】${userName}把${assistantName}拉黑了")
                    appendContactNotice(
                        assistantId = assistantId,
                        conversationId = conversationId,
                        notice = "· 您已被${userName}拉黑 ·",
                        reminder = "【系统提醒】你已被${userName}拉黑，你发的消息${userName}收不到。想解除，就调用 request_unblock 工具，写上申请理由。",
                        answer = true,
                    )
                } else {
                    syncContactEvent(assistantId, conversationId, "system", "【系统】${userName}把${assistantName}移出了黑名单")
                    appendContactNotice(
                        assistantId = assistantId,
                        conversationId = conversationId,
                        notice = "· ${userName}已把你移出黑名单 ·",
                        reminder = "【系统提醒】${userName}已把你移出黑名单。",
                        answer = false,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "setContactBlocked failed", e)
            }
        }
    }

    /** 处理好友申请：同意 = 移出黑名单；拒绝 = 仍在黑名单。两种结果都立即让他回复一轮 */
    fun respondFriendRequest(assistantId: Uuid, requestId: String, accept: Boolean) {
        appScope.launch {
            try {
                val before = settingsStore.settingsFlow.value.getAssistantById(assistantId) ?: return@launch
                val request = before.contactRequests.firstOrNull { it.id == requestId } ?: return@launch
                if (request.status != ContactFriendRequest.STATUS_PENDING) return@launch
                settingsStore.update { s ->
                    s.copy(assistants = s.assistants.map { a ->
                        if (a.id != assistantId) a
                        else a.copy(
                            contactBlocked = if (accept) false else a.contactBlocked,
                            contactRequests = a.contactRequests.map { r ->
                                if (r.id == requestId) r.copy(
                                    status = if (accept) ContactFriendRequest.STATUS_ACCEPTED
                                    else ContactFriendRequest.STATUS_REJECTED
                                ) else r
                            }
                        )
                    })
                }
                val settings = settingsStore.settingsFlow.value
                val userName = settings.contactUserName()
                val conversationId = resolveContactConversation(assistantId)
                if (accept) {
                    syncContactEvent(assistantId, conversationId, "system", "【系统】${userName}同意了好友申请")
                    appendContactNotice(
                        assistantId = assistantId,
                        conversationId = conversationId,
                        notice = "· ${userName}已把你移出黑名单 ·",
                        reminder = "【系统提醒】${userName}同意了你的好友申请，你已被移出黑名单。",
                        answer = true,
                    )
                } else {
                    syncContactEvent(assistantId, conversationId, "system", "【系统】${userName}拒绝了好友申请")
                    appendContactNotice(
                        assistantId = assistantId,
                        conversationId = conversationId,
                        notice = "· ${userName}拒绝了你的申请 ·",
                        reminder = "【系统提醒】${userName}拒绝了你的好友申请，你仍在黑名单中。",
                        answer = true,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "respondFriendRequest failed", e)
            }
        }
    }

    // ---- 对话状态更新 ----

    internal fun updateConversation(conversationId: Uuid, conversation: Conversation) {
        if (conversation.id != conversationId) return
        val session = getOrCreateSession(conversationId)
        checkFilesDelete(conversation, session.state.value)
        session.state.value = conversation
    }

    fun updateConversationState(conversationId: Uuid, update: (Conversation) -> Conversation) {
        val current = getConversationFlow(conversationId).value
        updateConversation(conversationId, update(current))
    }

    /**
     * 移动会话到文件夹（folderId 为 null 表示移出到未归类）。
     *
     * 若该会话当前有活跃 session（正在查看或后台生成），先同步内存态再落库：
     * 否则仅改数据库 folder_id，而内存里那份 Conversation 仍是旧 folderId，
     * 后续任意 saveConversation(id, state.value) 会用整对象把 folder_id 覆盖回旧值，导致移动丢失。
     * 先改内存可确保这段窗口内的整对象保存也带上新 folderId。
     */
    suspend fun moveConversationToFolder(conversationId: Uuid, folderId: Uuid?) {
        if (sessions.containsKey(conversationId)) {
            updateConversationState(conversationId) { it.copy(folderId = folderId) }
        }
        conversationRepo.updateConversationFolderId(conversationId, folderId)
    }

    /**
     * 文件夹内是否存在正在生成回复的会话。
     * 仅活跃 session 可能在生成；内存态 folderId 为权威（移动会先同步内存态）。
     */
    fun hasGeneratingConversationInFolder(folderId: Uuid): Boolean {
        return sessions.values.any { it.isGenerating && it.state.value.folderId == folderId }
    }

    /**
     * 删除文件夹（folder_id 归属会被清空，会话本身保留）。
     *
     * 先把内存中归属该文件夹的活跃 session folderId 置空，再删库：
     * 否则 clearFolder 只改了数据库，而活跃 session 内存态仍指向该文件夹，
     * 后续整对象保存会写回一个已被删除的 folder_id，导致会话在列表中悬空。
     */
    suspend fun deleteFolder(folderId: Uuid) {
        sessions.values
            .filter { it.state.value.folderId == folderId }
            .forEach { updateConversationState(it.id) { c -> c.copy(folderId = null) } }
        folderRepository.deleteFolder(folderId)
    }

    private fun checkFilesDelete(newConversation: Conversation, oldConversation: Conversation) {
        val newFiles = newConversation.files
        val oldFiles = oldConversation.files
        val deletedFiles = oldFiles.filter { file ->
            newFiles.none { it == file }
        }
        if (deletedFiles.isNotEmpty()) {
            filesManager.deleteChatFiles(deletedFiles)
            Log.w(TAG, "checkFilesDelete: $deletedFiles")
        }
    }

    suspend fun saveConversation(conversationId: Uuid, conversation: Conversation) {
        val exists = conversationRepo.existsConversationById(conversation.id)
        if (!exists && conversation.title.isBlank() && conversation.messageNodes.isEmpty()) {
            return // 新会话且为空时不保存
        }

        // 拉黑期间他发出的消息落库时打上「被拒收」标记
        val updatedConversation = markContactRejected(conversation.copy())
        updateConversation(conversationId, updatedConversation)

        if (!exists) {
            conversationRepo.insertConversation(updatedConversation)
        } else {
            conversationRepo.updateConversation(updatedConversation)
        }
    }

    // ---- 翻译消息 ----

    /**
     * 翻译任意文本, 返回 Flow<String> 的流式翻译结果.
     * 供 VoiceCallService 等非 UI 场景调用.
     */
    fun translateTextFlow(
        settings: Settings,
        sourceText: String,
        targetLanguage: Locale
    ) = generationHandler.translateText(
        settings = settings,
        sourceText = sourceText,
        targetLanguage = targetLanguage
    )

    fun translateMessage(
        conversationId: Uuid,
        message: UIMessage,
        targetLanguage: Locale
    ) {
        appScope.launch(Dispatchers.IO) {
            try {
                val settings = settingsStore.settingsFlow.first()

                val messageText = message.parts.filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n\n") { it.text }
                    .trim()

                if (messageText.isBlank()) return@launch

                // Set loading state for translation
                val loadingText = context.getString(R.string.translating)
                updateTranslationField(conversationId, message.id, loadingText)

                generationHandler.translateText(
                    settings = settings,
                    sourceText = messageText,
                    targetLanguage = targetLanguage
                ) { translatedText ->
                    // Update translation field in real-time
                    updateTranslationField(conversationId, message.id, translatedText)
                }.collect { /* Final translation already handled in onStreamUpdate */ }

                // Save the conversation after translation is complete
                saveConversation(conversationId, getConversationFlow(conversationId).value)
            } catch (e: Exception) {
                // Clear translation field on error
                clearTranslationField(conversationId, message.id)
                addError(e, conversationId, title = context.getString(R.string.error_title_translate_message))
            }
        }
    }

    private fun updateTranslationField(
        conversationId: Uuid,
        messageId: Uuid,
        translationText: String
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.messages.any { it.id == messageId }) {
                val updatedMessages = node.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(translation = translationText)
                    } else {
                        msg
                    }
                }
                node.copy(messages = updatedMessages)
            } else {
                node
            }
        }

        updateConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    // ---- 消息操作 ----

    suspend fun editMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>
    ) {
        if (parts.isEmptyInputMessage()) return

        val currentConversation = getConversationFlow(conversationId).value
        val settings = settingsStore.settingsFlow.first()
        val assistant = settings.getAssistantById(currentConversation.assistantId)
            ?: settings.getCurrentAssistant()
        val processedParts = preprocessUserInputParts(parts, assistant)
        var edited = false

        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (!node.messages.any { it.id == messageId }) {
                return@map node
            }
            edited = true

            node.copy(
                messages = node.messages + UIMessage(
                    role = node.role,
                    parts = processedParts,
                ),
                selectIndex = node.messages.size
            )
        }

        if (!edited) return

        saveConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    suspend fun forkConversationAtMessage(
        conversationId: Uuid,
        messageId: Uuid
    ): Conversation {
        val currentConversation = getConversationFlow(conversationId).value
        val targetNodeIndex = currentConversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            throw NotFoundException("Message not found")
        }

        val copiedNodes = currentConversation.messageNodes
            .subList(0, targetNodeIndex + 1)
            .map { node ->
                node.copy(
                    id = Uuid.random(),
                    messages = node.messages.map { message ->
                        message.copy(
                            parts = message.parts.map { part ->
                                part.copyWithForkedFileUrl()
                            }
                        )
                    }
                )
            }

        val forkConversation = Conversation(
            id = Uuid.random(),
            assistantId = currentConversation.assistantId,
            messageNodes = copiedNodes,
            customSystemPrompt = currentConversation.customSystemPrompt,
        )

        saveConversation(forkConversation.id, forkConversation)
        return forkConversation
    }

    suspend fun selectMessageNode(
        conversationId: Uuid,
        nodeId: Uuid,
        selectIndex: Int
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val targetNode = currentConversation.messageNodes.firstOrNull { it.id == nodeId }
            ?: throw NotFoundException("Message node not found")

        if (selectIndex !in targetNode.messages.indices) {
            throw BadRequestException("Invalid selectIndex")
        }

        if (targetNode.selectIndex == selectIndex) {
            return
        }

        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.id == nodeId) {
                node.copy(selectIndex = selectIndex)
            } else {
                node
            }
        }

        saveConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        messageId: Uuid,
        failIfMissing: Boolean = true,
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedConversation = buildConversationAfterMessageDelete(currentConversation, messageId)

        if (updatedConversation == null) {
            if (failIfMissing) {
                throw NotFoundException("Message not found")
            }
            return
        }

        saveConversation(conversationId, updatedConversation)
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        message: UIMessage,
    ) {
        deleteMessage(conversationId, message.id, failIfMissing = false)
    }

    private fun buildConversationAfterMessageDelete(
        conversation: Conversation,
        messageId: Uuid,
    ): Conversation? {
        val targetNodeIndex = conversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            return null
        }

        val updatedNodes = conversation.messageNodes.mapIndexedNotNull { index, node ->
            if (index != targetNodeIndex) {
                return@mapIndexedNotNull node
            }

            val nextMessages = node.messages.filterNot { it.id == messageId }
            if (nextMessages.isEmpty()) {
                return@mapIndexedNotNull null
            }

            val nextSelectIndex = node.selectIndex.coerceAtMost(nextMessages.lastIndex)
            node.copy(
                messages = nextMessages,
                selectIndex = nextSelectIndex,
            )
        }

        return conversation.copy(messageNodes = updatedNodes)
    }

    private fun UIMessagePart.copyWithForkedFileUrl(): UIMessagePart {
        fun copyLocalFileIfNeeded(url: String): String {
            if (!url.startsWith("file:")) return url
            val copied = filesManager.createChatFilesByContents(listOf(url.toUri())).firstOrNull()
            return copied?.toString() ?: url
        }

        return when (this) {
            is UIMessagePart.Image -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Document -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Video -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Audio -> copy(url = copyLocalFileIfNeeded(url))
            else -> this
        }
    }

    fun clearTranslationField(conversationId: Uuid, messageId: Uuid) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.messages.any { it.id == messageId }) {
                val updatedMessages = node.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(translation = null)
                    } else {
                        msg
                    }
                }
                node.copy(messages = updatedMessages)
            } else {
                node
            }
        }

        updateConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    // 停止当前会话生成任务（不清理会话缓存）
    suspend fun stopGeneration(conversationId: Uuid) {
        val job = sessions[conversationId]?.getJob() ?: return
        job.cancel()
        runCatching { job.join() }

        val currentConversation = getConversationFlow(conversationId).value
        val lastNode = currentConversation.messageNodes.lastOrNull() ?: return
        val lastMessage = lastNode.currentMessage
        val updatedMessage = lastMessage.finishPendingTools(::cancelToolByUser)
        if (updatedMessage == lastMessage) {
            return
        }

        val updatedConversation = currentConversation.copy(
            messageNodes = currentConversation.messageNodes.dropLast(1) + lastNode.copy(
                messages = lastNode.messages.map { message ->
                    if (message.id == lastMessage.id) updatedMessage else message
                }
            )
        )
        saveConversation(conversationId, updatedConversation)
    }

    /**
     * 扫描 AI 回复文本中的网易云音乐链接并自动唤起播放指定歌曲。
     *
     * 网易云音乐 scheme 解析规则（外部调用实测）：
     * - `orpheus://song/{id}`        仅跳转歌曲页，不自动播放（停留在原队列）
     * - `orpheus://song/{id}/?autoplay=1`  跳转并自动播放该歌曲（推荐）
     * - `https://music.163.com/song?id={id}` 在部分 ROM（如华为）会被浏览器劫持，不可靠
     *
     * 因此统一使用带 autoplay=1 的 orpheus scheme，并强制用网易云包名打开。
     */
    private fun launchNeteaseCloudMusic(text: String) {
        if (text.isBlank()) return
        val songId = extractNeteaseSongId(text) ?: return
        val uri = "orpheus://song/$songId/?autoplay=1"
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                setPackage("com.netease.cloudmusic")
            }
            context.startActivity(intent)
            Logging.log(TAG, "Launched NetEase Cloud Music, songId=$songId, uri=$uri")
        }.onFailure { e ->
            // 兜底 1：去掉包名限制（极少数定制 ROM 带 package 会被拦截）
            runCatching {
                val fallback = Intent(Intent.ACTION_VIEW, uri.toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallback)
                Logging.log(TAG, "Launched NetEase Cloud Music (no package), songId=$songId")
            }.onFailure {
                // 兜底 2：orpheuswidget:// scheme（部分版本只认这个）
                runCatching {
                    val widgetUri = "orpheuswidget://song/$songId"
                    val widgetIntent = Intent(Intent.ACTION_VIEW, widgetUri.toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(widgetIntent)
                    Logging.log(TAG, "Launched NetEase Cloud Music (widget scheme), songId=$songId")
                }.onFailure {
                    Log.w(TAG, "NetEase Cloud Music not available, songId=$songId", e)
                }
            }
        }
    }

    /**
     * 从文本中提取网易云歌曲 ID。支持两种 AI 可能输出的格式：
     * - orpheus://song/{id}
     * - music.163.com/song?id={id} 或 music.163.com/?songid={id}
     */
    private fun extractNeteaseSongId(text: String): String? {
        // orpheus://song/{id}
        Regex("orpheus://song/(\\d+)").find(text)?.let {
            return it.groupValues[1]
        }
        // music.163.com/song?id={id}
        Regex("music\\.163\\.com/song\\?.*?(?:^|[^0-9])(\\d{4,})").find(text)?.let {
            return it.groupValues[1]
        }
        Regex("music\\.163\\.com/song\\?id=(\\d+)").find(text)?.let {
            return it.groupValues[1]
        }
        return null
    }
}