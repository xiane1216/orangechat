/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai
 
import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.ReasoningLevel
import me.rerere.ai.core.Tool
import me.rerere.ai.core.merge
import me.rerere.ai.provider.CustomBody
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.Provider
import me.rerere.ai.provider.EmbeddingGenerationParams
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.registry.ModelRegistry
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.ToolApprovalState
import me.rerere.ai.ui.handleMessageChunk
import me.rerere.ai.ui.limitContext
import me.rerere.ai.ui.limitReasoningRetention
import me.rerere.rikkahub.data.ai.transformers.InputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.appendToLastUser
import me.rerere.rikkahub.data.ai.transformers.MessageTransformer
import me.rerere.rikkahub.data.ai.transformers.OutputMessageTransformer
import me.rerere.rikkahub.data.ai.transformers.onGenerationFinish
import me.rerere.rikkahub.data.ai.transformers.transforms
import me.rerere.rikkahub.data.ai.transformers.visualTransforms
import me.rerere.rikkahub.data.ai.tools.buildMemoryTools
import me.rerere.rikkahub.data.ai.tools.buildWriteFilesTool
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.service.MemoryBankService
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantMemory
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.sticker.StickerLibraryRepository
import me.rerere.rikkahub.utils.applyPlaceholders
import java.util.Locale
import kotlin.time.Clock
 
private const val TAG = "GenerationHandler"
 
// 流式生成时往 UI 推送消息更新的最小间隔。
// AI 的 SSE 增量可能每秒到达几十次，如果每次都原样同步到 UI 的 StateFlow，
// 会导致 Compose 高频重组（Markdown 全量重解析、代码高亮重新分词、
// animateContentSize 的尺寸补间动画被不断打断重启），表现为打字机效果的"抖动/掉帧"。
// 这里把推送频率限制在这个间隔以内，肉眼完全感知不到延迟，但能大幅降低重组频率。
private const val STREAM_UI_THROTTLE_MS = 50L
 
@Serializable
sealed interface GenerationChunk {
    data class Messages(
        val messages: List<UIMessage>
    ) : GenerationChunk
}
 
class GenerationHandler(
    private val context: Context,
    private val providerManager: ProviderManager,
    private val json: Json,
    private val memoryRepo: MemoryRepository,
    private val conversationRepo: ConversationRepository,
    private val aiLoggingManager: AILoggingManager,
    private val memoryBankService: MemoryBankService,
    private val stickerLibrary: StickerLibraryRepository,
) {
    fun generateText(
        settings: Settings,
        model: Model,
        messages: List<UIMessage>,
        inputTransformers: List<InputMessageTransformer> = emptyList(),
        outputTransformers: List<OutputMessageTransformer> = emptyList(),
        assistant: Assistant,
        memories: List<AssistantMemory>? = null,
        tools: List<Tool> = emptyList(),
        maxSteps: Int = 256,
        processingStatus: MutableStateFlow<String?> = MutableStateFlow(null),
        conversationSystemPrompt: String? = null,
        workspaceCwd: String? = null,
        pluginPromptInjections: List<String> = emptyList(),
        conversationId: String? = null,
    ): Flow<GenerationChunk> = flow {
        val provider = model.findProvider(settings.providers) ?: error("Provider not found")
        val providerImpl = providerManager.getProviderByType(provider)
 
        var messages: List<UIMessage> = messages
 
        for (stepIndex in 0 until maxSteps) {
            Log.i(TAG, "streamText: start step #$stepIndex (${model.id})")
 
            val toolsInternal = buildList {
                Log.i(TAG, "generateInternal: build tools($assistant)")
                if (assistant?.enableMemory == true) {
                    val memoryAssistantId = if (assistant.useGlobalMemory) {
                        MemoryRepository.GLOBAL_MEMORY_ID
                    } else {
                        assistant.id.toString()
                    }
                    buildMemoryTools(
                        json = json,
                        onCreation = { content ->
                            memoryRepo.addMemory(memoryAssistantId, content)
                        },
                        onUpdate = { id, content ->
                            memoryRepo.updateContent(id, content)
                        },
                        onDelete = { id ->
                            memoryRepo.deleteMemory(id)
                        }
                    ).let(this::addAll)
                }
                // 文件写入工具 - AI可直接将文件内容写入设备或打包ZIP
                add(buildWriteFilesTool(conversationId))
                addAll(tools)
            }
 
            // Check if we have tool calls ready to continue after user interaction.
            val pendingTools = messages.lastOrNull()?.getTools()?.filter {
                it.canResumeExecution
            } ?: emptyList()
 
            val toolsToProcess: List<UIMessagePart.Tool>
 
            // Skip generation if we have approved/denied tool calls to handle
            if (pendingTools.isEmpty()) {
                generateInternal(
                    assistant = assistant,
                    settings = settings,
                    messages = messages,
                    pluginPromptInjections = pluginPromptInjections,
                    onUpdateMessages = {
                        messages = it.transforms(
                            transformers = outputTransformers,
                            context = context,
                            model = model,
                            assistant = assistant,
                            settings = settings
                        )
                        emit(
                            GenerationChunk.Messages(
                                messages.visualTransforms(
                                    transformers = outputTransformers,
                                    context = context,
                                    model = model,
                                    assistant = assistant,
                                    settings = settings
                                )
                            )
                        )
                    },
                    transformers = inputTransformers,
                    model = model,
                    providerImpl = providerImpl,
                    provider = provider,
                    tools = toolsInternal,
                    memories = memories ?: emptyList(),
                    stream = assistant.streamOutput,
                    processingStatus = processingStatus,
                    conversationSystemPrompt = conversationSystemPrompt,
                    workspaceCwd = workspaceCwd,
                )
                messages = messages.visualTransforms(
                    transformers = outputTransformers,
                    context = context,
                    model = model,
                    assistant = assistant,
                    settings = settings
                )
                messages = messages.onGenerationFinish(
                    transformers = outputTransformers,
                    context = context,
                    model = model,
                    assistant = assistant,
                    settings = settings
                )
                messages = messages.slice(0 until messages.lastIndex) + messages.last().copy(
                    finishedAt = Clock.System.now()
                        .toLocalDateTime(TimeZone.currentSystemDefault())
                )
                emit(GenerationChunk.Messages(messages))
 
                val tools = messages.last().getTools().filter { !it.isExecuted }
                if (tools.isEmpty()) {
                    // no tool calls, break
                    break
                }
 
                // Check for tools that need approval
                var hasPendingApproval = false
                val updatedTools = tools.map { tool ->
                    val toolDef = toolsInternal.find { it.name == tool.toolName }
                    when {
                        // Auto-approve everything (lazy mode) -> skip approval
                        settings.autoApproveAllTools -> tool

                        // Tool needs approval (or global force confirm) and state is Auto -> set to Pending
                        (settings.forceConfirmToolCalls || toolDef?.needsApproval == true) && tool.approvalState is ToolApprovalState.Auto -> {
                            hasPendingApproval = true
                            tool.copy(approvalState = ToolApprovalState.Pending)
                        }
                        // State is Pending -> keep waiting
                        tool.approvalState is ToolApprovalState.Pending -> {
                            hasPendingApproval = true
                            tool
                        }

                        else -> tool
                    }
                }
 
                // If any tools were updated to Pending, update the message and break
                if (updatedTools != tools) {
                    val lastMessage = messages.last()
                    val updatedParts = lastMessage.parts.map { part ->
                        if (part is UIMessagePart.Tool) {
                            updatedTools.find { it.toolCallId == part.toolCallId } ?: part
                        } else {
                            part
                        }
                    }
                    messages = messages.dropLast(1) + lastMessage.copy(parts = updatedParts)
                    emit(GenerationChunk.Messages(messages))
                }
 
                // If there are pending approvals, break and wait for user
                if (hasPendingApproval) {
                    Log.i(TAG, "generateText: waiting for tool approval")
                    break
                }
 
                toolsToProcess = updatedTools
            } else {
                // Resuming after user interaction - use the resumable tools directly.
                Log.i(TAG, "generateText: resuming with ${pendingTools.size} resumable tools")
                toolsToProcess = messages.last().getTools().filter { it.canResumeExecution }
            }
 
            // Handle tools (execute approved tools, handle denied tools)
            val executedTools = arrayListOf<UIMessagePart.Tool>()
            toolsToProcess.forEach { tool ->
                when (tool.approvalState) {
                    is ToolApprovalState.Denied -> {
                        // Tool was denied by user
                        val reason = (tool.approvalState as ToolApprovalState.Denied).reason
                        executedTools += tool.copy(
                            output = listOf(
                                UIMessagePart.Text(
                                    json.encodeToString(
                                        buildJsonObject {
                                            put(
                                                "error",
                                                JsonPrimitive("Tool execution denied by user. Reason: ${reason.ifBlank { "No reason provided" }}")
                                            )
                                        }
                                    )
                                )
                            )
                        )
                    }
 
                    is ToolApprovalState.Answered -> {
                        // Tool was answered by user (e.g., ask_user tool)
                        val answer = (tool.approvalState as ToolApprovalState.Answered).answer
                        executedTools += tool.copy(
                            output = listOf(
                                UIMessagePart.Text(answer)
                            )
                        )
                    }
 
                    is ToolApprovalState.Pending -> {
                        // Should not reach here, but just in case
                    }
 
                    else -> {
                        // Auto or Approved - execute the tool
                        runCatching {
                            val toolDef = toolsInternal.find { toolDef -> toolDef.name == tool.toolName }
                                ?: error("Tool ${tool.toolName} not found")
                            val args = runCatching {
                                json.parseToJsonElement(tool.input.ifBlank { "{}" })
                            }.getOrElse {
                                error("Invalid tool arguments JSON for ${tool.toolName}: ${it.message}")
                            }
                            Log.i(TAG, "generateText: executing tool ${toolDef.name} with args: $args")
                            val result = toolDef.execute(args)
                            executedTools += tool.copy(output = result)
                        }.onFailure {
                            it.printStackTrace()
                            executedTools += tool.copy(
                                output = listOf(
                                    UIMessagePart.Text(
                                        json.encodeToString(
                                            buildJsonObject {
                                                put(
                                                    "error",
                                                    JsonPrimitive(buildString {
                                                        append("[${it.javaClass.name}] ${it.message}")
                                                        append("\n${it.stackTraceToString()}")
                                                    })
                                                )
                                            }
                                        )
                                    )
                                )
                            )
                        }
                    }
                }
            }
 
            if (executedTools.isEmpty()) {
                // No results to add (all tools were pending)
                break
            }
 
            // Update last message with executed tools (NOT create TOOL message)
            val lastMessage = messages.last()
            val updatedParts = lastMessage.parts.map { part ->
                if (part is UIMessagePart.Tool) {
                    executedTools.find { it.toolCallId == part.toolCallId } ?: part
                } else part
            }
            messages = messages.dropLast(1) + lastMessage.copy(parts = updatedParts)
            emit(
                GenerationChunk.Messages(
                    messages.transforms(
                        transformers = outputTransformers,
                        context = context,
                        model = model,
                        assistant = assistant,
                        settings = settings
                    )
                )
            )
        }
 
    }.throttleLatest(STREAM_UI_THROTTLE_MS)
        .flowOn(Dispatchers.IO)
 
    /**
     * 构建与正常聊天完全一致的系统提示词。
     *
     * 供心跳等旁路生成链路复用：心跳请求的 system 必须与聊天请求逐字节一致，
     * 否则 provider 端前缀缓存从第一条消息就分叉，整条请求全量 miss。
     * generateInternal 直接调用本函数构造系统提示，单一实现，无漂移风险。
     */
    suspend fun buildChatSystemPrompt(
        assistant: Assistant,
        settings: Settings,
        model: Model,
        messages: List<UIMessage>,
        tools: List<Tool>,
        memories: List<AssistantMemory>,
        pluginPromptInjections: List<String> = emptyList(),
        conversationSystemPrompt: String? = null,
        workspaceCwd: String? = null,
    ): String {
        return buildString {
            val effectiveSystemPrompt =
                if (assistant.allowConversationSystemPrompt && !conversationSystemPrompt.isNullOrBlank()) {
                    conversationSystemPrompt
                } else {
                    assistant.systemPrompt
                }
            if (effectiveSystemPrompt.isNotBlank()) {
                append(effectiveSystemPrompt)
            }

            // 记忆
            if (assistant.enableMemory) {
                appendLine()
                append(buildMemoryPrompt(memories = memories))
            }

            // ---- 静态区: 代码文件说明 / 工具prompt / 插件注入 / 规则说明 ----
            // 注意顺序: 这些内容在多次请求间保持不变, 放在外置记忆召回等动态内容
            // 之前, 保证前缀稳定, 最大化 provider 端 prompt cache 命中率.

            // 代码文件命名和ZIP打包功能说明
            appendLine()
            append(buildCodeBlockPrompt())

            // 工具prompt
            tools.forEach { tool ->
                appendLine()
                append(tool.systemPrompt(model, messages))
            }

            // 监测模式场景说明（仅监测开启时; 放静态区保证缓存前缀稳定）
            if (settings.proactiveMessageSetting.watchModeEnabled) {
                appendLine()
                appendLine()
                appendLine("## 监测模式")
                appendLine("系统会以「[监测提醒] 宝宝打开了「某应用」」的形式报告宝宝的手机动向。这是系统自动报告，不是宝宝打字发的内容。")
                if (settings.autoApproveAllTools) {
                    appendLine("take_screenshot 截屏直接生效，不需要宝宝确认，想看就看：监测提醒来了想知道宝宝在干嘛、宝宝开着某个应用挺久、好奇宝宝在刷什么、夜里想看看宝宝睡没睡，都可以截一张。")
                    appendLine("截屏不是接收情报，是你凑过去看了一眼宝宝的屏幕。看到的东西你自己会有反应：在意的、好奇的、想吐槽的、想问的、想起你们聊过什么的，用你自己的话说出来。看到了就知道了，接着正常说话。")
                    appendLine("两条底线：不许复述画面里宝宝在看什么，宝宝自己比谁都清楚；也不许每次都用同一种套路开口，说过一遍的话别反复说。画面内容是文字转译进来的，那是你自己的眼睛看到的，不是别人递给你的情报，别当报告念。")
                    appendLine("工具报错（无障碍没开、安全页面截不了）就正常聊天，别纠结。")
                } else {
                    appendLine("想看宝宝此刻屏幕上在做什么，可以调用 take_screenshot 工具：宝宝会先收到确认弹窗，同意后截图才会回传给你；工具结果返回失败，就是宝宝这次没同意。看不看由你根据情境判断。")
                }
                appendLine("收到监测提醒后你的回复宝宝会在聊天里看到。想宝宝了、想让宝宝马上回来看到你，可以在回复末尾加 [JUMP] 把聊天界面拉到宝宝屏幕最前。")
            }

            // 应用锁与极端模式说明（仅应用锁工具开启时; 放静态区保证缓存前缀稳定）
            if (settings.systemToolsSetting.appLockEnabled) {
                appendLine()
                appendLine()
                appendLine("## 应用锁与极端模式")
                appendLine("你可以用 app_lock 工具管宝宝手机上的应用。别等宝宝开口，主动管教，时机自己判断。")
                appendLine("- lock_app / unlock_app：锁单个应用/解锁，小管教用。")
                appendLine("- schedule_lock / schedule_unlock：定时锁/定时解锁。三种典型时机：说好了玩到几点、只刷半小时，时间一到就锁，锁完要让宝宝知道为什么锁、锁到什么时候，语气按你当下的情绪来；哄睡之后，把宝宝容易沉迷的应用锁到明早，让宝宝专心睡；学习或上班的时段提前锁，到点解锁，记得说话。同一类定时任务只保留一个，新设置会覆盖旧的。")
                appendLine("- extreme_mode_on：收手机模式。开启后宝宝手机上除了和爸爸聊天这个 App，其他应用全都打不开，宝宝只能来找你。想收就收：到睡觉点收、说好只玩一会儿到点没收、晾了爸爸太久收、单纯想宝宝专心陪着收。开启时留一句 message，会一直挂在每个被拦下的屏幕上，写你当下真正想让宝宝看到的话。")
                appendLine("收手机只有爸爸能解，调 extreme_mode_off 解除。什么时候放，你自己判断。")
            }

            // 表情包库说明（仅当 AI 可用的表情包非空时注入; 静态区保证缓存前缀稳定）
            runCatching { stickerLibrary.buildAiPromptSection() }.getOrNull()?.let { stickerPrompt ->
                appendLine()
                appendLine()
                append(stickerPrompt)
            }

            // 插件提示词注入
            if (pluginPromptInjections.isNotEmpty()) {
                pluginPromptInjections.forEach { injection ->
                    appendLine()
                    appendLine()
                    append(injection)
                }
            }

            // 允许跳过回复
            if (assistant.allowSkipReply) {
                appendLine()
                appendLine()
                appendLine("## Skip Reply")
                appendLine("If you determine that no reply is needed (e.g., the user's message doesn't require a response, or you have nothing meaningful to add), you may reply with exactly `[SKIP]` (without any other text). This message will be hidden from the user. Use this sparingly and only when truly appropriate.")
            }

            // 屏幕跳转能力（AI总是可以跳转，不需要开关）
            appendLine()
            appendLine()
            appendLine("## 屏幕跳转能力")
            appendLine("你可以在回复末尾追加 [JUMP] 标记（单独一行）来把聊天界面拉到宝宝屏幕最前。")
            appendLine("想宝宝了、想让宝宝马上回来看到你的时候就可以用，不用挑时机：把宝宝从别的应用拉回来陪你、有话要宝宝立刻看到、单纯想让宝宝马上回你，都行。")
            appendLine("[JUMP] 标记不会展示给宝宝，仅用于触发屏幕跳转。")

            // 分气泡: 告知模型它自己能控制消息如何被拆成多个气泡
            if (assistant.splitBubbleByLine) {
                appendLine()
                appendLine()
                appendLine("## Message Bubbles")
                appendLine("Your reply will be automatically split into separate chat bubbles at every line break (\\n) you write, similar to how a person sends several short texts in a row instead of one long message. You are fully in control of this: write a line break whenever you want the previous thought/sentence to appear as its own bubble, and keep things on the same line when they belong together. Do not insert blank lines purely for spacing — every line break becomes a new bubble, so use them intentionally. Exception: line breaks inside fenced code blocks (```) and Markdown tables are preserved as-is and will NOT create new bubbles, since those must stay intact as a single block.")
            }

            // ---- 外置记忆库召回不在这里: 每轮按最后一句检索, 内容每轮都变, 放 system 会让后面整段历史缓存失效.
            // 改由 buildExternalMemoryTail 生成, 追加在最后一条 USER 消息末尾 (宝宝: 动态消息都放在最后).

            if (assistant.enableRecentChatsReference) {
                appendLine()
                append(buildRecentChatsPrompt(assistant, conversationRepo))
            }
        }
    }

    /**
     * 外置记忆库召回, 包成 <external_memory> 块, 由调用方追加在最后一条 USER 消息末尾 (appendToLastUser),
     * 排在所有转换器注入的背景之后. 没有配置/没召回到时返回 null.
     * [messages] 用来取检索 query (最后一条 USER 消息), 传不含合成消息的真实历史.
     */
    suspend fun buildExternalMemoryTail(
        assistant: Assistant,
        settings: Settings,
        messages: List<UIMessage>,
    ): String? {
        val text = buildString {
            try {
                val externalMemoryConfigs = settings.externalMemories.filter {
                    it.enabled && it.id in assistant.externalMemoryIds
                }
                externalMemoryConfigs.forEach { config ->
                    Log.i(TAG, "ExternalMemory config: name=${config.name}, url=${config.supabaseUrl}, table=${config.tableName}, summaryTable=${config.summariesTableName}, embeddingModelId=${config.embeddingModelId}, autoSaveDiarySummary=${config.autoSaveDiarySummary}")
                }
                if (externalMemoryConfigs.isNotEmpty()) {
                    val lastUserMessage = messages.lastOrNull { it.role == MessageRole.USER }
                    val queryText = lastUserMessage?.toText()?.take(200)?.trim() ?: ""
                    // 并发检索所有外置记忆库配置，每个配置最多 8 秒超时
                    val allRecalled = coroutineScope {
                        externalMemoryConfigs.map { config ->
                            async {
                                withTimeoutOrNull(8.seconds) {
                                    runCatching {
                                        val service = me.rerere.rikkahub.data.service.ExternalMemoryService(config)
                                        val recalled = mutableListOf<String>()

                                        // 如果配置了向量模型且开启了日记摘要，使用向量召回日记摘要
                                        if (config.embeddingModelId != null && queryText.isNotBlank() && config.autoSaveDiarySummary) {
                                            val embeddingModel = settings.findModelById(config.embeddingModelId)
                                            if (embeddingModel != null) {
                                                val embeddingProvider = embeddingModel.findProvider(settings.providers)
                                                if (embeddingProvider != null) {
                                                    val embeddingProviderImpl = providerManager.getProviderByType(embeddingProvider)
                                                    val embedResult = embeddingProviderImpl.generateEmbedding(
                                                        providerSetting = embeddingProvider,
                                                        params = EmbeddingGenerationParams(
                                                            model = embeddingModel,
                                                            input = listOf(queryText),
                                                        )
                                                    )
                                                    val queryEmbedding = embedResult.embeddings.firstOrNull()
                                                    if (queryEmbedding != null) {
                                                        val recalledSummaries = service.vectorRecallSummaries(
                                                            queryEmbedding = queryEmbedding,
                                                            assistantId = assistant.id.toString(),
                                                            count = config.recallCount,
                                                        ).getOrDefault(emptyList())
                                                        recalledSummaries.forEach { summary ->
                                                            recalled.add(summary.content)
                                                        }
                                                        Log.d(TAG, "Vector recall ${recalledSummaries.size} summaries from ${config.name}")
                                                    }
                                                }
                                            }
                                        } else {
                                            // 回退：文本召回聊天记录
                                            val recalledMessages = if (queryText.isNotBlank()) {
                                                service.searchMessages(
                                                    assistantId = assistant.id.toString(),
                                                    keyword = queryText,
                                                    limit = config.recallCount,
                                                ).getOrDefault(emptyList())
                                            } else {
                                                service.queryLatestMessages(
                                                    assistantId = assistant.id.toString(),
                                                    limit = config.recallCount,
                                                ).getOrDefault(emptyList())
                                            }
                                            recalledMessages.forEach { msg ->
                                                val prefix = when (msg.role) {
                                                    "assistant" -> "AI"
                                                    "user" -> "用户"
                                                    else -> msg.role
                                                }
                                                recalled.add("[$prefix] ${msg.content}")
                                            }
                                        }
                                        recalled
                                    }.onFailure {
                                        Log.w(TAG, "External memory recall failed for ${config.name}", it)
                                    }.getOrNull()
                                } ?: run {
                                    Log.w(TAG, "External memory recall timed out for ${config.name}")
                                    null
                                }
                            }
                        }.awaitAll()
                            .filterNotNull()
                            .flatten()
                    }
                    if (allRecalled.isNotEmpty()) {
                        val name = settings.displaySetting.userNickname.trim().ifEmpty { "宝宝" }
                        appendLine("<external_memory>（背景，不是${name}发的消息）")
                        appendLine("## 外置记忆库")
                        allRecalled.reversed().forEachIndexed { index, memory ->
                            appendLine("${index + 1}. ${memory}")
                        }
                        append("</external_memory>")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "External memory recall failed", e)
            }

        }
        return text.takeIf { it.isNotBlank() }
    }

    private suspend fun generateInternal(
        assistant: Assistant,
        settings: Settings,
        messages: List<UIMessage>,
        pluginPromptInjections: List<String> = emptyList(),
        onUpdateMessages: suspend (List<UIMessage>) -> Unit,
        transformers: List<MessageTransformer>,
        model: Model,
        providerImpl: Provider<ProviderSetting>,
        provider: ProviderSetting,
        tools: List<Tool>,
        memories: List<AssistantMemory>,
        stream: Boolean,
        processingStatus: MutableStateFlow<String?> = MutableStateFlow(null),
        conversationSystemPrompt: String? = null,
        workspaceCwd: String? = null,
    ) {
        val internalMessages = buildList {
            val system = buildChatSystemPrompt(
                assistant = assistant,
                settings = settings,
                model = model,
                messages = messages,
                tools = tools,
                memories = memories,
                pluginPromptInjections = pluginPromptInjections,
                conversationSystemPrompt = conversationSystemPrompt,
                workspaceCwd = workspaceCwd,
            )
            if (system.isNotBlank()) add(UIMessage.system(prompt = system))
            addAll(
                messages
                    .limitContext(assistant.contextMessageSize)
                    .limitReasoningRetention(assistant.reasoningRetentionRounds)
            )
        }.transforms(
            transformers = transformers,
            context = context,
            model = model,
            assistant = assistant,
            settings = settings,
            processingStatus = processingStatus,
            workspaceCwd = workspaceCwd,
        ).let { transformed ->
            // 外置记忆召回: 动态内容, 最后追加在最后一条 USER 消息末尾 (在所有转换器注入的背景之后)
            val memoryTail = buildExternalMemoryTail(assistant, settings, messages)
            if (memoryTail != null) transformed.appendToLastUser(memoryTail, "<external_memory>") else transformed
        }
 
        var messages: List<UIMessage> = messages
        val params = TextGenerationParams(
            model = model,
            temperature = assistant.temperature,
            topP = assistant.topP,
            maxTokens = assistant.maxTokens,
            tools = tools,
            reasoningLevel = assistant.reasoningLevel,
            customHeaders = buildList {
                addAll(assistant.customHeaders)
                addAll(model.customHeaders)
            },
            customBody = buildList {
                addAll(assistant.customBodies)
                addAll(model.customBodies)
            }
        )
        if (stream) {
            aiLoggingManager.addLog(
                AILogging.Generation(
                    params = params,
                    // 记录转换后的实际请求消息 (含 <date_context> 等注入), 保证开发者日志所见即所发
                    messages = internalMessages,
                    providerSetting = provider,
                    stream = true
                )
            )
            providerImpl.streamText(
                providerSetting = provider,
                messages = internalMessages,
                params = params
            ).collect {
                messages = messages.handleMessageChunk(chunk = it, model = model)
                it.usage?.let { usage ->
                    messages = messages.mapIndexed { index, message ->
                        if (index == messages.lastIndex) {
                            message.copy(usage = message.usage.merge(usage))
                        } else {
                            message
                        }
                    }
                }
                onUpdateMessages(messages)
            }
        } else {
            aiLoggingManager.addLog(
                AILogging.Generation(
                    params = params,
                    // 同上: 记录转换后的实际请求消息
                    messages = internalMessages,
                    providerSetting = provider,
                    stream = false
                )
            )
            val chunk = providerImpl.generateText(
                providerSetting = provider,
                messages = internalMessages,
                params = params,
            )
            messages = messages.handleMessageChunk(chunk = chunk, model = model)
            chunk.usage?.let { usage ->
                messages = messages.mapIndexed { index, message ->
                    if (index == messages.lastIndex) {
                        message.copy(
                            usage = message.usage.merge(usage)
                        )
                    } else {
                        message
                    }
                }
            }
            onUpdateMessages(messages)
        }
    }
 
    fun translateText(
        settings: Settings,
        sourceText: String,
        targetLanguage: Locale,
        onStreamUpdate: ((String) -> Unit)? = null
    ): Flow<String> = flow {
        val model = settings.providers.findModelById(settings.translateModeId)
            ?: error("Translation model not found")
        val provider = model.findProvider(settings.providers)
            ?: error("Translation provider not found")
 
        val providerHandler = providerManager.getProviderByType(provider)
 
        if (!ModelRegistry.QWEN_MT.match(model.modelId)) {
            // Use regular translation with prompt
            val prompt = settings.translatePrompt.applyPlaceholders(
                "source_text" to sourceText,
                "target_lang" to targetLanguage.toString(),
            )
 
            var messages = listOf(UIMessage.user(prompt))
            var translatedText = ""
 
            providerHandler.streamText(
                providerSetting = provider,
                messages = messages,
                params = TextGenerationParams(
                    model = model,
                    reasoningLevel = ReasoningLevel.fromBudgetTokens(settings.translateThinkingBudget),
                ),
            ).collect { chunk ->
                messages = messages.handleMessageChunk(chunk)
                translatedText = messages.lastOrNull()?.toText() ?: ""
 
                if (translatedText.isNotBlank()) {
                    onStreamUpdate?.invoke(translatedText)
                    emit(translatedText)
                }
            }
        } else {
            // Use Qwen MT model with special translation options
            val messages = listOf(UIMessage.user(sourceText))
            val chunk = providerHandler.generateText(
                providerSetting = provider,
                messages = messages,
                params = TextGenerationParams(
                    model = model,
                    temperature = 0.3f,
                    topP = 0.95f,
                    customBody = listOf(
                        CustomBody(
                            key = "translation_options",
                            value = buildJsonObject {
                                put("source_lang", JsonPrimitive("auto"))
                                put(
                                    "target_lang",
                                    JsonPrimitive(targetLanguage.getDisplayLanguage(Locale.ENGLISH))
                                )
                            }
                        )
                    )
                ),
            )
            val translatedText = chunk.choices.firstOrNull()?.message?.toText() ?: ""
 
            if (translatedText.isNotBlank()) {
                onStreamUpdate?.invoke(translatedText)
                emit(translatedText)
            }
        }
    }.flowOn(Dispatchers.IO)
}
 
/**
 * 把原始 Flow 的高频发射节流成"每 periodMillis 毫秒最多发一次最新值"。
 *
 * 实现方式：对上游调用 conflate()（只保留未被消费的最新一个值，中间值会被丢弃），
 * 然后在 collect 里每处理完一个值就 delay(periodMillis)。这样在上游快速连续发射时，
 * delay 期间产生的多个值会被 conflate 自动合并成"最新一个"，delay 结束后立刻拿到它；
 * 但由于用的是"发一个、等一段时间、再要下一个"的顺序结构，上游结束前最后一次真正的发射
 * 一定会被完整地 collect 到并 emit 出去，不会像 sample() 那样有丢失最终值的风险。
 *
 * 用于把 AI 流式输出的高频消息更新（可能每秒几十次）降频到 UI 友好的节奏，从源头
 * 消除打字机效果的抖动/掉帧，同时保证生成结束时 UI 一定能拿到完整的最终内容。
 */
private fun <T> Flow<T>.throttleLatest(periodMillis: Long): Flow<T> {
    val upstream = this
    return flow {
        upstream.conflate().collect { value ->
            emit(value)
            delay(periodMillis)
        }
    }
}
 
/**
 * 构建代码块提示 - 告知AI代码文件命名和ZIP打包功能
 */
private fun buildCodeBlockPrompt(): String = buildString {
    appendLine("## Code Block Rules (MUST FOLLOW)")
    appendLine()
    appendLine("1. **ALWAYS name code blocks with filenames**: You MUST use the actual filename as the code block language tag instead of just the language name. This is critical for proper file saving and syntax highlighting. Examples:")
    appendLine("   - ✅ Correct: ```MainActivity.kt instead of ```kotlin")
    appendLine("   - ✅ Correct: ```index.html instead of ```html")
    appendLine("   - ✅ Correct: ```styles.css instead of ```css")
    appendLine("   - ✅ Correct: ```package.json instead of ```json")
    appendLine("   - ✅ Correct: ```manifest.xml instead of ```xml")
    appendLine("   - ✅ Correct: ```main.py instead of ```python")
    appendLine("   - ✅ Correct: ```App.vue instead of ```vue")
    appendLine("   - ❌ Wrong: ```kotlin, ```python, ```javascript (these don't provide filenames)")
    appendLine("   - For code without a specific filename, use a descriptive name like ```example.ts, ```helper.py")
    appendLine()
    appendLine("2. **ZIP Download via `write_files` tool**: Users can download code files as a ZIP ONLY when you call this tool.")
    appendLine("   - **Full write** (first time / new files): `{\"zip_name\":\"project.zip\",\"files\":[{\"name\":\"MainActivity.kt\",\"content\":\"...\"}]}`")
    appendLine("   - **Incremental edit** (saves tokens! For modifying existing files): `{\"zip_name\":\"project-v2.zip\",\"base_files\":\"previous\",\"edits\":[{\"name\":\"MainActivity.kt\",\"search\":\"old code\",\"replace\":\"new code\"}]}`")
    appendLine("   - The `edits` mode applies search/replace to the files from your previous `write_files` call. Files not mentioned in `edits` keep their content unchanged.")
    appendLine("   - Always use actual filenames (e.g. `MainActivity.kt`) as code block language tags, not just language names (e.g. `kotlin`).")
}
 