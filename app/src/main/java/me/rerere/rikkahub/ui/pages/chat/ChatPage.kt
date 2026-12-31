/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.chat

import me.rerere.hugeicons.stroke.ArrowRight01
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.rikkahub.ui.components.ui.UIAvatar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.core.MessageRole
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.MessageAdd01
import me.rerere.hugeicons.stroke.Voice
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.service.ChatError
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.ui.components.ai.ChatInput
import me.rerere.rikkahub.ui.components.liquid.LiquidGlassChatScope
import me.rerere.rikkahub.ui.components.liquid.LiquidGlassWallpaper
import me.rerere.rikkahub.ui.components.liquid.LocalLiquidGlass
import me.rerere.rikkahub.ui.components.liquid.forLiquidGlass
import me.rerere.rikkahub.ui.components.liquid.liquidGlass
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.context.LocalHazeState
import me.rerere.rikkahub.ui.context.LocalToaster
import androidx.compose.runtime.CompositionLocalProvider
import me.rerere.rikkahub.ui.context.Navigator
import me.rerere.rikkahub.ui.hooks.ChatInputState
import me.rerere.rikkahub.ui.hooks.EditStateContent
import me.rerere.rikkahub.ui.hooks.useEditState
import me.rerere.rikkahub.utils.base64Decode
import me.rerere.rikkahub.utils.navigateToChatPage
import me.rerere.rikkahub.utils.splitIntoBubbleSegments
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/**
 * 聊天页（顶栏、消息区、输入框）不随全局字号缩放：根部把 LocalDensity 还原成系统原始 Density。
 * 聊天正文大小仍由「聊天字号」(fontSizeRatio) 单独控制。
 */
@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null, autoStartVoice: Boolean = false) {
    val baseDensity = me.rerere.rikkahub.ui.theme.LocalBaseDensity.current ?: androidx.compose.ui.platform.LocalDensity.current
    // 聊天页文字始终按简体排版：香港繁体下标点居中，正文看着别扭
    val zhCN = androidx.compose.ui.text.intl.LocaleList("zh-CN")
    val typo = androidx.compose.material3.MaterialTheme.typography
    val chatTypo = androidx.compose.runtime.remember(typo) {
        fun androidx.compose.ui.text.TextStyle.cn() = copy(localeList = zhCN)
        typo.copy(
            displayLarge = typo.displayLarge.cn(), displayMedium = typo.displayMedium.cn(), displaySmall = typo.displaySmall.cn(),
            headlineLarge = typo.headlineLarge.cn(), headlineMedium = typo.headlineMedium.cn(), headlineSmall = typo.headlineSmall.cn(),
            titleLarge = typo.titleLarge.cn(), titleMedium = typo.titleMedium.cn(), titleSmall = typo.titleSmall.cn(),
            bodyLarge = typo.bodyLarge.cn(), bodyMedium = typo.bodyMedium.cn(), bodySmall = typo.bodySmall.cn(),
            labelLarge = typo.labelLarge.cn(), labelMedium = typo.labelMedium.cn(), labelSmall = typo.labelSmall.cn(),
        )
    }
    val chatTextStyle = androidx.compose.material3.LocalTextStyle.current.copy(localeList = zhCN)
    androidx.compose.material3.MaterialTheme(
        colorScheme = androidx.compose.material3.MaterialTheme.colorScheme,
        shapes = androidx.compose.material3.MaterialTheme.shapes,
        typography = chatTypo,
    ) {
        CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides baseDensity,
            androidx.compose.material3.LocalTextStyle provides chatTextStyle,
        ) {
            ChatPageImpl(id = id, text = text, files = files, nodeId = nodeId, autoStartVoice = autoStartVoice)
        }
    }
}

@Composable
private fun ChatPageImpl(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid?, autoStartVoice: Boolean) {
    val vm: ChatVM = koinViewModel(
        parameters = {
            parametersOf(id.toString())
        }
    )
    val filesManager: FilesManager = koinInject()
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val enableWebSearch by vm.enableWebSearch.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val softwareKeyboardController = LocalSoftwareKeyboardController.current

    // 系统返回：回到主界面会话列表（聊天页内部的返回处理在其后组成，优先级更高）
    BackHandler(enabled = !drawerState.isOpen) {
        navController.resetTo(Screen.Main)
    }

    // Handle back press when drawer is open
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch {
            drawerState.close()
        }
    }

    // Hide keyboard when drawer is open
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            softwareKeyboardController?.hide()
        }
    }

    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    val inputState = vm.inputState

    // 初始化输入状态（处理传入的 files 和 text 参数）
    LaunchedEffect(files, text) {
        if (files.isNotEmpty()) {
            val localFiles = filesManager.createChatFilesByContents(files)
            val contentTypes = files.mapNotNull { file ->
                filesManager.getFileMimeType(file)
            }
            val parts = buildList {
                localFiles.forEachIndexed { index, file ->
                    val type = contentTypes.getOrNull(index)
                    if (type?.startsWith("image/") == true) {
                        add(UIMessagePart.Image(url = file.toString()))
                    } else if (type?.startsWith("video/") == true) {
                        add(UIMessagePart.Video(url = file.toString()))
                    } else if (type?.startsWith("audio/") == true) {
                        add(UIMessagePart.Audio(url = file.toString()))
                    }
                }
            }
            inputState.messageContent = parts
        }
        text?.base64Decode()?.let { decodedText ->
            if (decodedText.isNotEmpty()) {
                inputState.setMessageText(decodedText)
            }
        }
    }

    val chatListState = rememberLazyListState()
    LaunchedEffect(nodeId, conversation.messageNodes.size) {
        if (!vm.chatListInitialized && conversation.messageNodes.isNotEmpty()) {
            if (nodeId != null) {
                val index = conversation.messageNodes.indexOfFirst { it.id == nodeId }
                if (index >= 0) {
                    chatListState.scrollToItem(index)
                }
            } else {
                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
            }
            vm.chatListInitialized = true
        }
    }

    when {
        isBigScreen -> {
            PermanentNavigationDrawer(
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    sendVisual = vm.sendVisualState,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    enableWebSearch = enableWebSearch,
                    currentChatModel = currentChatModel,
                    bigScreen = true,
                    autoStartVoice = autoStartVoice,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
        }

        else -> {
            ModalNavigationDrawer(
                drawerState = drawerState,
                // 抽屉不再作为入口：关闭滑动手势，左上角改为返回
                gesturesEnabled = false,
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting
                    )
                }
            ) {
                ChatPageContent(
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = processingStatus,
                    sendVisual = vm.sendVisualState,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    enableWebSearch = enableWebSearch,
                    currentChatModel = currentChatModel,
                    bigScreen = false,
                    autoStartVoice = autoStartVoice,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                )
            }
            BackHandler(drawerState.isOpen) {
                scope.launch { drawerState.close() }
            }
        }
    }
}

@Composable
private fun ChatPageContent(
    inputState: ChatInputState,
    loadingJob: Job?,
    processingStatus: String? = null,
    sendVisual: SendVisual? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    drawerState: DrawerState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    enableWebSearch: Boolean,
    currentChatModel: Model?,
    autoStartVoice: Boolean = false,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    var previewMode by rememberSaveable { mutableStateOf(false) }
    val hazeState = rememberHazeState()

    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)

    // 聊天头像：单击他 -> 他的资料页，单击自己 -> 我的资料页；双击他 = 拍一拍
    val avatarAssistantId = conversation.assistantId
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val avatarActions = remember(avatarAssistantId, navController, vm) {
        me.rerere.rikkahub.ui.components.message.ChatAvatarActions(
            onAvatarClick = { isUser ->
                if (isUser) navController.navigate(Screen.MyProfile)
                else navController.navigate(Screen.ContactProfile(avatarAssistantId.toString()))
            },
            onAssistantDoubleTap = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                vm.patAssistant()
            },
        )
    }

    // 液态玻璃: 开启时整页固定深色, 显示用去掉颜色自定义的设置 (viewSetting 只用于显示, 保存设置仍用 setting)
    val liquidSetting = setting.displaySetting.liquidGlass
    val liquidOn = liquidSetting.enabled
    val viewSetting = remember(setting, liquidOn) {
        if (liquidOn) setting.copy(displaySetting = setting.displaySetting.forLiquidGlass()) else setting
    }

    val pageBody: @Composable () -> Unit = {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        if (liquidOn) {
            LiquidGlassWallpaper()
        } else {
            AssistantBackground(setting = setting, hazeState = hazeState)
        }
        // 气泡磨砂玻璃: 提供全局 haze 状态给消息气泡/思考链卡片
        CompositionLocalProvider(
            LocalHazeState provides hazeState,
            me.rerere.rikkahub.ui.components.message.LocalChatAvatarActions provides avatarActions,
        ) {
        Scaffold(
            topBar = {
                TopBar(
                    settings = viewSetting,
                    conversation = conversation,
                    bigScreen = bigScreen,
                    drawerState = drawerState,
                    previewMode = previewMode,
                    onNewChat = {
                        navigateToChatPage(navController)
                    },
                    onBack = {
                        navController.resetTo(Screen.Main)
                    },
                    onOpenProfile = {
                        navController.navigate(Screen.ContactProfile(avatarAssistantId.toString()))
                    },
                    onClickMenu = {
                        previewMode = !previewMode
                    },
                    onUpdateTitle = {
                        vm.updateTitle(it)
                    },
                    onVoiceCall = {
                        val activeId = VoiceCallService.activeConversationId.value
                        when {
                            activeId == null -> navController.navigate(
                                Screen.VoiceCall(conversation.id.toString())
                            )
                            activeId == conversation.id.toString() -> navController.navigate(
                                Screen.VoiceCall(conversation.id.toString())
                            )
                            else -> {
                                toaster.show("当前有通话进行中，请先挂断", type = ToastType.Warning)
                            }
                        }
                    },
                )
            },
            bottomBar = {
                Column {
                    // 引用条: 显示待引用消息, 点击 X 取消
                    vm.pendingQuote?.let { quote ->
                        QuoteBar(
                            quote = quote,
                            onClose = { vm.pendingQuote = null },
                        )
                    }
                    ChatInput(
                        state = inputState,
                        loading = loadingJob != null,
                        settings = viewSetting,
                        conversation = conversation,
                        mcpManager = vm.mcpManager,
                        hazeState = hazeState,
                        autoStartVoice = autoStartVoice,
                        onCancelClick = {
                            vm.stopGeneration()
                        },
                        enableSearch = enableWebSearch,
                        onToggleSearch = {
                            vm.updateSettings(setting.copy(enableWebSearch = !enableWebSearch))
                        },
                        onSendClick = {
                            if (currentChatModel == null) {
                                toaster.show("请先选择模型", type = ToastType.Error)
                                return@ChatInput
                            }
                            if (inputState.isEditing()) {
                                vm.handleMessageEdit(
                                    parts = inputState.getContents(),
                                    messageId = inputState.editingMessage!!,
                                )
                            } else {
                                vm.handleMessageSend(inputState.getContents())
                                scope.launch {
                                    chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                }
                            }
                            inputState.clearInput()
                        },
                        onVoiceMessage = { url, duration, transcript, emotion, voiceEvents ->
                            if (currentChatModel == null) {
                                toaster.show("请先选择模型", type = ToastType.Error)
                                return@ChatInput
                            }
                            vm.handleMessageSend(
                                listOf(
                                    UIMessagePart.VoiceMessage(
                                        url = url,
                                        duration = duration,
                                        transcript = transcript,
                                        emotion = emotion,
                                        voiceEvents = voiceEvents,
                                    )
                                )
                            )
                            scope.launch {
                                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                            }
                        },
                        onLongSendClick = {
                            if (inputState.isEditing()) {
                                vm.handleMessageEdit(
                                    parts = inputState.getContents(),
                                    messageId = inputState.editingMessage!!,
                                )
                            } else {
                                vm.handleMessageSend(content = inputState.getContents(), answer = false)
                                scope.launch {
                                    chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                }
                            }
                            inputState.clearInput()
                        },
                        onUpdateChatModel = {
                            vm.setChatModel(assistant = setting.getCurrentAssistant(), model = it)
                        },
                        onUpdateAssistant = {
                            vm.updateSettings(
                                setting.copy(
                                    assistants = setting.assistants.map { assistant ->
                                        if (assistant.id == it.id) {
                                            it
                                        } else {
                                            assistant
                                        }
                                    }
                                )
                            )
                        },
                        onUpdateSearchService = { index ->
                            vm.updateSettings(
                                setting.copy(
                                    searchServiceSelected = index
                                )
                            )
                        },
                        onCompressContext = { additionalPrompt, targetTokens, keepRecentMessages ->
                            vm.handleCompressContext(additionalPrompt, targetTokens, keepRecentMessages)
                        },
                    )
                }
            },
            containerColor = Color.Transparent,
        ) { innerPadding ->
            ChatList(
                innerPadding = innerPadding,
                conversation = conversation,
                state = chatListState,
                loading = loadingJob != null,
                processingStatus = processingStatus,
                sendVisual = sendVisual,
                previewMode = previewMode,
                settings = viewSetting,
                hazeState = hazeState,
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                onRegenerate = {
                    vm.regenerateAtMessage(it)
                },
                onEdit = {
                    inputState.editingMessage = it.id
                    inputState.setContents(it.parts)
                },
                onForkMessage = {
                    scope.launch {
                        val fork = vm.forkMessage(message = it)
                        navigateToChatPage(navController, chatId = fork.id)
                    }
                },
                onDelete = {
                    if (loadingJob != null) {
                        vm.showDeleteBlockedWhileGeneratingError()
                    } else {
                        vm.deleteMessage(it)
                    }
                },
                onUpdateMessage = { newNode ->
                    vm.updateConversation(
                        conversation.copy(
                            messageNodes = conversation.messageNodes.map { node ->
                                if (node.id == newNode.id) {
                                    newNode
                                } else {
                                    node
                                }
                            }
                        ))
                    vm.saveConversationAsync()
                },
                onClickSuggestion = { suggestion ->
                    inputState.editingMessage = null
                    inputState.setMessageText(suggestion)
                },
                onTranslate = { message, locale ->
                    vm.translateMessage(message, locale)
                },
                onClearTranslation = { message ->
                    vm.clearTranslationField(message.id)
                },
                onJumpToMessage = { index ->
                    previewMode = false
                    scope.launch {
                        chatListState.animateScrollToItem(index)
                    }
                },
                onToolApproval = { toolCallId, approved, reason ->
                    vm.handleToolApproval(toolCallId, approved, reason)
                },
                onToolAnswer = { toolCallId, answer ->
                    vm.handleToolAnswer(toolCallId, answer)
                },
                onToggleFavorite = { node ->
                    vm.toggleMessageFavorite(node)
                },
                onConversationSystemPromptChange = { newPrompt ->
                    vm.updateConversation(conversation.copy(customSystemPrompt = newPrompt))
                    vm.saveConversationAsync()
                },
                onQuote = { message, blockIndex, segmentIndex ->
                    // 设置待引用消息, 发送时作为 Quote 部分附带。
                    // 按气泡引用: blockIndex 是 message.parts 里的内容块下标,
                    // segmentIndex 是分气泡模式下该块内被点的第几段; 只引用被点的那个气泡
                    val author = if (message.role == MessageRole.USER) {
                        setting.displaySetting.userNickname.ifBlank { "我" }
                    } else {
                        setting.getCurrentAssistant().let { it.contactRemark.ifBlank { it.name } }.ifBlank { "AI" }
                    }
                    // 取被点内容块的原文; 分气泡时按同一规则切段后取对应段, 取不到则退回整块/整条
                    val blockText = (message.parts.getOrNull(blockIndex) as? UIMessagePart.Text)
                        ?.text?.trim().orEmpty()
                    val text = if (blockText.isEmpty()) {
                        message.parts
                            .filterIsInstance<UIMessagePart.Text>()
                            .joinToString("\n") { it.text }
                            .trim()
                    } else {
                        blockText.splitIntoBubbleSegments().getOrNull(segmentIndex) ?: blockText
                    }
                    if (text.isNotEmpty()) {
                        vm.pendingQuote = UIMessagePart.Quote(
                            quotedMessageId = message.id.toString(),
                            quotedAuthor = author,
                            quotedText = text.take(QUOTE_TEXT_MAX_LENGTH),
                        )
                    }
                },
            )
        }
        }
    }
    }
    if (liquidOn) {
        LiquidGlassChatScope(
            setting = liquidSetting,
            assistantBackground = setting.getCurrentAssistant().background,
        ) { pageBody() }
    } else {
        pageBody()
    }
}

@Composable
private fun TopBar(
    settings: Settings,
    conversation: Conversation,
    drawerState: DrawerState,
    bigScreen: Boolean,
    previewMode: Boolean,
    onClickMenu: () -> Unit,
    onNewChat: () -> Unit,
    onUpdateTitle: (String) -> Unit,
    onVoiceCall: () -> Unit,
    onBack: () -> Unit,
    onOpenProfile: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val titleState = useEditState<String> {
        onUpdateTitle(it)
    }

    // iOS 风顶栏（宝宝 12-21 定稿）：左右是半透明圆形悬浮按钮，中间他的头像 + 备注名，不显示对话标题
    val assistant = settings.assistants.firstOrNull { it.id == conversation.assistantId } ?: settings.getCurrentAssistant()
    val topName = assistant.contactRemark.trim()
        .ifBlank { assistant.contactNickname.trim() }
        .ifBlank { assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) } }
    val dark = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
    val pageBg = MaterialTheme.colorScheme.background
    val glass = if (dark) Color(0x9E28282C) else Color(0xB8FFFFFF)
    val glassLine = if (dark) Color(0x14FFFFFF) else Color(0x0F000000)
    val iconTint = if (dark) Color(0xFFF2F2F4) else Color(0xFF111111)
    // 液态玻璃: 三个悬浮件 (返回圆钮 / 名字小胶囊 / 右侧胶囊) 换成折射玻璃, 顶部渐变改成很淡的黑, 让壁纸透出来
    val liquid = LocalLiquidGlass.current != null
    val glassMod = if (liquid) {
        Modifier
            .clip(CircleShape)
            .liquidGlass(CircleShape)
    } else {
        Modifier
            .shadow(6.dp, CircleShape, clip = false, ambientColor = Color.Black.copy(alpha = 0.06f), spotColor = Color.Black.copy(alpha = 0.08f))
            .clip(CircleShape)
            .background(glass)
            .border(0.5.dp, glassLine, CircleShape)
    }
    val namePillShape = RoundedCornerShape(14.dp)
    val namePillMod = if (liquid) {
        Modifier
            .clip(namePillShape)
            .liquidGlass(namePillShape)
    } else {
        Modifier
            .clip(namePillShape)
            .background(glass)
            .border(0.5.dp, glassLine, namePillShape)
    }
    val capsuleShape = RoundedCornerShape(23.dp)
    val capsuleMod = if (liquid) {
        Modifier
            .clip(capsuleShape)
            .liquidGlass(capsuleShape)
    } else {
        Modifier
            .shadow(6.dp, capsuleShape, clip = false, ambientColor = Color.Black.copy(alpha = 0.06f), spotColor = Color.Black.copy(alpha = 0.08f))
            .clip(capsuleShape)
            .background(glass)
            .border(0.5.dp, glassLine, capsuleShape)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (liquid) {
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Black.copy(alpha = 0f),
                    )
                } else {
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to pageBg.copy(alpha = 0.96f),
                        0.6f to pageBg.copy(alpha = 0.75f),
                        1f to pageBg.copy(alpha = 0f),
                    )
                }
            )
            .statusBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 8.dp)
                .size(46.dp)
                .then(glassMod)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(HugeIcons.ArrowLeft01, stringResource(R.string.back), tint = iconTint, modifier = Modifier.size(23.dp))
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenProfile,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            UIAvatar(
                name = assistant.name,
                modifier = Modifier
                    .size(54.dp)
                    .shadow(6.dp, CircleShape, clip = false, ambientColor = Color.Black.copy(alpha = 0.06f), spotColor = Color.Black.copy(alpha = 0.08f)),
                value = assistant.avatar,
                loading = false,
            )
            Row(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .then(namePillMod)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = topName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = iconTint,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.widthIn(max = 160.dp),
                )
                Icon(
                    HugeIcons.ArrowRight01, null,
                    tint = iconTint.copy(alpha = 0.45f),
                    modifier = Modifier.padding(start = 2.dp).size(12.dp),
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp)
                .height(46.dp)
                .then(capsuleMod),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onNewChat() }, modifier = Modifier.padding(start = 3.dp).size(44.dp)) {
                Icon(HugeIcons.MessageAdd01, "New Message", tint = iconTint, modifier = Modifier.size(23.dp))
            }

            // 语音通话/聊天选项 收纳进 ··· 菜单 (定稿 UI)
            var topBarMenuExpanded by remember { mutableStateOf(false) }
            Box {
                androidx.compose.material3.IconButton(onClick = { topBarMenuExpanded = true }, modifier = Modifier.padding(end = 3.dp).size(44.dp)) {
                    Icon(HugeIcons.MoreVertical, "More", tint = iconTint, modifier = Modifier.size(23.dp))
                }
                DropdownMenu(
                    expanded = topBarMenuExpanded,
                    onDismissRequest = { topBarMenuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.voice_call)) },
                        leadingIcon = { Icon(HugeIcons.Voice, null) },
                        onClick = {
                            topBarMenuExpanded = false
                            onVoiceCall()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.more_options)) },
                        leadingIcon = { Icon(HugeIcons.LeftToRightListBullet, null) },
                        onClick = {
                            topBarMenuExpanded = false
                            onClickMenu()
                        }
                    )
                }
            }
        }
    }
    titleState.EditStateContent { title, onUpdate ->
        AlertDialog(
            onDismissRequest = {
                titleState.dismiss()
            },
            title = {
                Text(stringResource(R.string.chat_page_edit_title))
            },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = onUpdate,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        titleState.confirm()
                    }
                ) {
                    Text(stringResource(R.string.chat_page_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        titleState.dismiss()
                    }
                ) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            }
        )
    }
}

// 引用回复允许的文本最大长度, 超出截断
private const val QUOTE_TEXT_MAX_LENGTH = 500

// 引用条 (微信式): 输入框上方一行灰色小条「名字：内容」, 右边小叉取消
@Composable
private fun QuoteBar(
    quote: UIMessagePart.Quote,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${quote.quotedAuthor}：${quote.quotedText.replace('\n', ' ')}",
            color = Color.White.copy(alpha = 0.62f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .padding(start = 8.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f))
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = HugeIcons.Cancel01,
                contentDescription = "取消引用",
                modifier = Modifier.size(9.dp),
                tint = Color.White.copy(alpha = 0.8f),
            )
        }
    }
}