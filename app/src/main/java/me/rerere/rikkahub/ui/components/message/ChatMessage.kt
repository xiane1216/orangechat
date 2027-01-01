/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message
 
import me.rerere.rikkahub.ui.theme.LocalUiFontFamily
import android.content.Intent
import android.media.MediaPlayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import androidx.core.content.FileProvider
import androidx.core.net.toFile
import androidx.core.net.toUri
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessageAnnotation
import me.rerere.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.rikkahub.ui.pages.voice.CallRecordLabel
import me.rerere.rikkahub.ui.pages.voice.VoiceCallRecord
import me.rerere.hugeicons.stroke.Message01
import me.rerere.hugeicons.stroke.AlertCircle
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.PlayCircle
import me.rerere.hugeicons.stroke.PauseCircle
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.Share04
import me.rerere.hugeicons.stroke.StopCircle
import me.rerere.hugeicons.stroke.Translate
import me.rerere.hugeicons.stroke.Video01
import me.rerere.hugeicons.stroke.VolumeHigh
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.richtext.ZoomableAsyncImage
import me.rerere.rikkahub.ui.components.richtext.buildMarkdownPreviewHtml
import me.rerere.rikkahub.ui.components.ui.ChainOfThought
import me.rerere.rikkahub.ui.components.ui.Favicon
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.modifier.shimmer
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import me.rerere.rikkahub.data.ai.tools.recallCount
import me.rerere.rikkahub.data.ai.tools.covers
import me.rerere.rikkahub.ui.context.LocalHazeState
import me.rerere.rikkahub.ui.context.LocalSettings
import me.rerere.rikkahub.ui.components.ui.RikkaConfirmDialog
import me.rerere.rikkahub.ui.context.LocalTTSState
import me.rerere.tts.model.PlaybackStatus
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.utils.needsTranslation
import me.rerere.rikkahub.utils.stripTtsMarkup
import org.koin.compose.koinInject
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import me.rerere.rikkahub.ui.theme.extendColors
import me.rerere.rikkahub.data.datastore.ChatFontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.Image
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.base64Encode
import me.rerere.rikkahub.utils.copyMessageToClipboard
import me.rerere.rikkahub.utils.extractQuotedContentAsText
import me.rerere.rikkahub.utils.openUrl
import coil3.compose.AsyncImage
import me.rerere.rikkahub.ui.components.liquid.LocalLiquidGlass
import me.rerere.rikkahub.ui.components.liquid.liquidGlass
import me.rerere.rikkahub.utils.splitIntoBubbleSegments
import me.rerere.rikkahub.utils.urlDecode
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
 
/** 用户语音条下方转写/语气的展开状态 (按语音文件 url 记), meta 行的小图标负责切换 */
object VoiceTextFold {
    val open = androidx.compose.runtime.mutableStateMapOf<String, Boolean>()
}

@Composable
fun ChatMessage(
    node: MessageNode,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    model: Model? = null,
    assistant: Assistant? = null,
    lastMessage: Boolean = false,
    listScrolling: Boolean = false,
    onFork: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: (MessageNode) -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onTranslate: ((UIMessage, Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onQuote: ((message: UIMessage, blockIndex: Int, segmentIndex: Int) -> Unit)? = null,
) {
    val message = node.messages[node.selectIndex]
    val settings = LocalDisplaySettings.current
    // 聊天字体选「默认」时跟随界面字体（手机自带 / MiSans / 苹方），不再强制系统字体
    val uiFontFamily = LocalUiFontFamily.current ?: FontFamily.Default
    val textStyle = LocalTextStyle.current.copy(
        fontSize = LocalTextStyle.current.fontSize * settings.fontSizeRatio,
        color = settings.chatTextColor?.let { it.toComposeColor() } ?: Color.Unspecified,
        lineHeight = LocalTextStyle.current.lineHeight * settings.fontSizeRatio,
        fontFamily = when (settings.chatFontFamily) {
            ChatFontFamily.DEFAULT -> uiFontFamily
            ChatFontFamily.SERIF -> FontFamily.Serif
            ChatFontFamily.MONOSPACE -> FontFamily.Monospace
            ChatFontFamily.CUSTOM -> {
                val fontPath = settings.customFontPath
                if (fontPath.isNotBlank() && java.io.File(fontPath).exists()) {
                    FontFamily(Font(java.io.File(fontPath)))
                } else {
                    uiFontFamily
                }
            }
        }
    )
    var showActionsSheet by remember { mutableStateOf(false) }
    var showSelectCopySheet by remember { mutableStateOf(false) }
    // 用户消息"重新生成"确认弹窗 (会删除该消息之后的分支)
    var showUserRegenConfirm by remember { mutableStateOf(false) }
    // 点气泡快捷菜单: showBubbleMenu 控制显隐, bubbleMenuBlockIndex 记录锚定在哪个内容块 (气泡) 上,
    // bubbleMenuSegmentIndex 记录分气泡模式下点的是第几段 (按气泡引用用)
    var showBubbleMenu by remember { mutableStateOf(false) }
    var bubbleMenuBlockIndex by remember { mutableIntStateOf(-1) }
    var bubbleMenuSegmentIndex by remember { mutableIntStateOf(0) }
    var showTranslateDialog by remember { mutableStateOf(false) }
    val navController = LocalNavController.current
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val isUser = message.role == MessageRole.USER

    // 列表滚动时自动关闭快捷菜单
    LaunchedEffect(listScrolling) {
        if (listScrolling) {
            showBubbleMenu = false
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        // 定稿 UI: 头像/昵称上移到消息组结构, 这里只渲染消息内容本身;
        // 点气泡弹出快捷菜单, 长按弹出完整操作面板
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProvideTextStyle(textStyle) {
                MessagePartsBlock(
                    messageId = message.id.toString(),
                    assistant = assistant,
                    role = message.role,
                    parts = message.parts,
                    annotations = message.annotations,
                    loading = loading,
                    model = model,
                    onToolApproval = onToolApproval,
                    onToolAnswer = onToolAnswer,
                    // 一轮回复只一个头像: 由 ChatList 组头像负责, 不再分阶段画头像
                    showSideAvatar = false,
                    onBubbleClick = { blockIndex, segmentIndex ->
                        bubbleMenuBlockIndex = blockIndex
                        bubbleMenuSegmentIndex = segmentIndex
                        showBubbleMenu = true
                    },
                    bubbleMenu = { alignEnd, menuAnchor ->
                        // 点气泡快捷菜单: 自定义 Popup 浮层, 锚定在被点气泡上
                        CompactBubbleMenu(
                            alignEnd = alignEnd,
                            anchor = menuAnchor,
                            onDismissRequest = { showBubbleMenu = false },
                        ) {
                            CompactBubbleMenuItem(
                                text = stringResource(R.string.rely_menu_quote),
                                highlight = true,
                                enabled = onQuote != null,
                                onClick = {
                                    showBubbleMenu = false
                                    // 按气泡引用: 传内容块索引 + 分气泡段索引, 引用被点的那个气泡而非整轮回复
                                    onQuote?.invoke(message, bubbleMenuBlockIndex, bubbleMenuSegmentIndex)
                                },
                            )
                            CompactBubbleMenuItem(
                                text = stringResource(R.string.rely_menu_copy),
                                icon = HugeIcons.Copy01,
                                onClick = {
                                    showBubbleMenu = false
                                    context.copyMessageToClipboard(message)
                                },
                            )
                            if (isUser) {
                                CompactBubbleMenuItem(
                                    text = stringResource(R.string.rely_menu_edit),
                                    icon = HugeIcons.Edit01,
                                    onClick = {
                                        showBubbleMenu = false
                                        onEdit()
                                    },
                                )
                                CompactBubbleMenuItem(
                                    text = stringResource(R.string.rely_menu_regenerate),
                                    icon = HugeIcons.Refresh03,
                                    onClick = {
                                        showBubbleMenu = false
                                        showUserRegenConfirm = true
                                    },
                                )
                                CompactBubbleMenuItem(
                                    text = stringResource(R.string.rely_menu_multiselect),
                                    icon = HugeIcons.Share04,
                                    onClick = {
                                        showBubbleMenu = false
                                        onShare()
                                    },
                                )
                            } else {
                                if (onTranslate != null) {
                                    CompactBubbleMenuItem(
                                        text = stringResource(R.string.rely_menu_translate),
                                        icon = HugeIcons.Translate,
                                        onClick = {
                                            showBubbleMenu = false
                                            showTranslateDialog = true
                                        },
                                    )
                                }
                                CompactBubbleMenuItem(
                                    text = stringResource(R.string.rely_menu_regenerate),
                                    icon = HugeIcons.Refresh03,
                                    onClick = {
                                        showBubbleMenu = false
                                        onRegenerate()
                                    },
                                )
                                CompactBubbleMenuItem(
                                    text = stringResource(R.string.rely_menu_more),
                                    icon = HugeIcons.MoreVertical,
                                    onClick = {
                                        showBubbleMenu = false
                                        showActionsSheet = true
                                    },
                                )
                            }
                        }
                    },
                    showBubbleMenu = showBubbleMenu,
                    menuBlockIndex = bubbleMenuBlockIndex,
                    onBubbleLongClick = { showActionsSheet = true },
                    showStreamingCursor = loading && !isUser && lastMessage,
                )

                message.translation?.let { translation ->
                    Box(modifier = avatarSideIndent(isUser)) {
                        CollapsibleTranslationText(
                            content = translation,
                            onClickCitation = {}
                        )
                    }
                }
            }

            // 多版本消息保留分支切换入口 (仅在有多版本时显示)
            if (node.messages.size > 1) {
                ChatMessageBranchSelector(
                    node = node,
                    modifier = avatarSideIndent(isUser),
                    onUpdate = onUpdate,
                )
            }

            ProvideTextStyle(textStyle) {
                ChatMessageNerdLine(message = message, modifier = avatarSideIndent(isUser))
            }
        }
    }

    // 翻译语言选择对话框
    if (showTranslateDialog && onTranslate != null) {
        LanguageSelectionDialog(
            onLanguageSelected = { language ->
                showTranslateDialog = false
                onTranslate(message, language)
            },
            onClearTranslation = {
                showTranslateDialog = false
                onClearTranslation(message)
            },
            onDismissRequest = {
                showTranslateDialog = false
            },
        )
    }

    // 用户消息重新生成确认
    if (showUserRegenConfirm) {
        RikkaConfirmDialog(
            show = true,
            title = stringResource(R.string.rely_menu_regenerate),
            confirmText = stringResource(R.string.rely_regen_resend),
            dismissText = stringResource(R.string.rely_cancel),
            onConfirm = {
                showUserRegenConfirm = false
                onRegenerate()
            },
            onDismiss = { showUserRegenConfirm = false },
            text = { Text(stringResource(R.string.rely_regen_confirm_text)) },
        )
    }

    if (showActionsSheet) {
        ChatMessageActionsSheet(
            message = message,
            onEdit = onEdit,
            onDelete = onDelete,
            onShare = onShare,
            onFork = onFork,
            model = model,
            onSelectAndCopy = {
                showSelectCopySheet = true
            },
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            onWebViewPreview = {
                val textContent = message.parts
                    .filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n\n") { it.text }
                    .trim()
                if (textContent.isNotBlank()) {
                    val htmlContent = buildMarkdownPreviewHtml(
                        context = context,
                        markdown = textContent,
                        colorScheme = colorScheme
                    )
                    navController.navigate(Screen.WebView(content = htmlContent.base64Encode()))
                }
            },
            onDismissRequest = {
                showActionsSheet = false
            }
        )
    }

    if (showSelectCopySheet) {
        ChatMessageCopySheet(
            message = message,
            onDismissRequest = {
                showSelectCopySheet = false
            }
        )
    }
}

// 快捷菜单锚点信息: 锚点(气泡块)的高度与其顶边在窗口中的 y 坐标
// (用于把菜单定位到气泡上方, 上方空间不足时翻到气泡下方)
private data class BubbleMenuAnchor(
    val anchorHeightPx: Int,
    val anchorTopPx: Int,
)

// 点气泡快捷菜单: 自定义 Popup 浮层, 视觉对齐原型 .ctx 的紧凑小菜单
// (圆角 12dp / 内边距 4dp / 最小宽 104dp / 柔和阴影), 深浅色自动跟随 colorScheme.surface;
// 弹出在气泡上方 8dp 处, 水平靠点击侧 (AI 左对齐 / 用户右对齐), 上方放不下翻到气泡下方;
// focusable = true 时点击浮层外自动关闭
@Composable
private fun CompactBubbleMenu(
    alignEnd: Boolean,
    anchor: BubbleMenuAnchor,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.toPx().roundToInt() }
    // 菜单自身高度: 首帧为 0 (先按上方定位), 测量后若上方放不下则翻到气泡下方
    var menuHeightPx by remember { mutableIntStateOf(0) }
    val aboveFits = anchor.anchorTopPx >= menuHeightPx + gapPx
    val offsetY = if (aboveFits) -(anchor.anchorHeightPx + gapPx) else gapPx
    Popup(
        alignment = if (alignEnd) Alignment.BottomEnd else Alignment.BottomStart,
        offset = IntOffset(0, offsetY),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        // 菜单浮层在气泡的 SelectionContainer 里调用, Popup 是另一棵布局树;
        // 不隔开的话长按时选择排序会跨树比较位置而崩溃 (layouts are not part of the same hierarchy)
        DisableSelection {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 3.dp,
            modifier = Modifier
                .widthIn(min = 104.dp)
                .onSizeChanged { menuHeightPx = it.height },
        ) {
            Column(
                modifier = Modifier.padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content,
            )
        }
        }
    }
}

// 快捷菜单项: 高约 30dp 的横向行 (vertical 7dp + horizontal 11dp 内边距),
// 文字 11.5sp, 图标 12dp 半透明; highlight = true 时浅粉底 + primary 字色加粗 (引用项)
@Composable
private fun ColumnScope.CompactBubbleMenuItem(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    highlight: Boolean = false,
) {
    val textColor = if (highlight) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    // 禁用态整体降透明度 (文字与图标), 可用态图标按原型降为半透明
    val itemAlpha = if (enabled) 1f else 0.38f
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (highlight) {
                    Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = textColor.copy(alpha = 0.55f * itemAlpha),
            )
        }
        Text(
            text = text,
            fontSize = 11.5.sp,
            color = textColor.copy(alpha = itemAlpha),
            fontWeight = if (highlight) FontWeight.SemiBold else null,
        )
    }
}
 
/**
 * 用户消息字体颜色: 设置了 userMessageFontColor 时, 覆盖用户气泡内文字颜色
 * (通过 LocalTextStyle 覆盖, 同时兼容显式 chatTextColor 与默认主题色两种情况)
 */
@Composable
private fun UserMessageTextColor(content: @Composable () -> Unit) {
    val displaySettings = LocalDisplaySettings.current
    val fontColor = displaySettings.userMessageFontColor?.let { it.toComposeColor() }
    if (fontColor != null) {
        val merged = LocalTextStyle.current.copy(color = fontColor)
        CompositionLocalProvider(LocalTextStyle provides merged, content = content)
    } else {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageContentBlock(
    block: MessagePartBlock.ContentBlock,
    // 匀速显示的记账 key 用 (消息 id, 内容块索引)
    messageId: String,
    role: MessageRole,
    assistant: Assistant?,
    model: Model?,
    parts: List<UIMessagePart>,
    isLastBlock: Boolean,
    bubbleAlpha: Float,
    maxBubbleWidth: Dp,
    showStreamingCursor: Boolean,
    // 分气泡模式下传被点气泡的段索引, 单气泡传 0; 上层按 (内容块, 段) 定位引用文本
    onBubbleClick: (segmentIndex: Int) -> Unit,
    onBubbleLongClick: () -> Unit,
    onClickCitation: (String) -> Unit,
    showBubbleMenu: Boolean = false,
    bubbleMenu: (@Composable (alignEnd: Boolean, anchor: BubbleMenuAnchor) -> Unit)? = null,
) {
    val context = LocalContext.current
    val displaySettings = LocalDisplaySettings.current
    val isUserRole = role == MessageRole.USER
    // 无头像内容 (图片/文件/视频/音频) 在头像一侧缩进, 与气泡边缘对齐
    val sideIndent = avatarSideIndent(isUserRole)
    when (val part = block.part) {
        is UIMessagePart.Text -> {
            // 从显示文本中移除[zip:...]标记
            val displayText = remember(part.text) {
                part.text.replace(Regex("\\[zip:[^\\]]+\\]", RegexOption.IGNORE_CASE), "")
            }
            // AI 正文匀速显示 (见 StreamReveal): 只影响画面; 复制/引用/撤回仍按完整文本
            // 正在流的只有最后一条消息的最后一个内容块; 通话/睡眠记录卡不逐字放
            val isAssistantText = role == MessageRole.ASSISTANT
            val liveText = isAssistantText && showStreamingCursor && isLastBlock
            val isRecordText = remember(displayText, liveText) {
                liveText && (VoiceCallRecord.parse(displayText) != null ||
                    me.rerere.rikkahub.ui.pages.sleep.SleepRecord.parse(displayText) != null)
            }
            // 她不要匀速放字 (2027-01-01): 收到多少直接显示多少, 回到原来的样子
            val reveal = if (false && isAssistantText) {
                rememberSmoothReveal(
                    key = StreamReveal.key(messageId, block.index),
                    fullText = displayText,
                    streaming = liveText && !isRecordText,
                )
            } else {
                RevealedText(displayText, revealing = false)
            }
            val shownText = reveal.text
            // 还一个字都没放出来: 先留着等待跳点, 第一个字出现时气泡才出来
            val revealPending = reveal.revealing && shownText.isBlank()
            // 放字期间气泡不做 animateContentSize (它会先裁掉新行再慢慢追上, 看着像被截断)
            val animateBubbleSize = !reveal.revealing

            // 引用部分: 渲染在首个正文文本的气泡内顶部
            val quotePart = remember(parts) {
                parts.filterIsInstance<UIMessagePart.Quote>().firstOrNull()
            }
            val firstTextIndex = remember(parts) {
                parts.indexOfFirst { it is UIMessagePart.Text }
            }
            val showQuote = quotePart != null && block.index == firstTextIndex
            val bubbleModifier = Modifier.widthIn(max = maxBubbleWidth)

            // 气泡块容器: 快捷菜单 Popup 锚定在这个 Box 上 (相对气泡定位),
            // AI 消息菜单靠气泡左缘对齐, 用户消息靠右缘对齐;
            // onGloballyPositioned 记录气泡块高度与窗口内位置, 供菜单定位到上方/翻到下方
            var menuAnchor by remember { mutableStateOf(BubbleMenuAnchor(0, 0)) }
            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    // 只在高度/窗口位置真正变化时写入状态: 流式期间布局回调每帧都会触发,
                    // 无条件写入 mutableState 会让菜单锚点状态高频失效并拖慢整个消息项
                    val anchorTopPx = coords.positionInWindow().y.roundToInt()
                    val anchorHeightPx = coords.size.height
                    if (menuAnchor.anchorTopPx != anchorTopPx || menuAnchor.anchorHeightPx != anchorHeightPx) {
                        menuAnchor = BubbleMenuAnchor(
                            anchorHeightPx = anchorHeightPx,
                            anchorTopPx = anchorTopPx,
                        )
                    }
                }
            ) {
                SelectionContainer {
                    // 用户消息整列靠右: 引用条比气泡宽时, 气泡也贴右边, 不会跑到中间
                    Column(horizontalAlignment = if (role == MessageRole.USER) Alignment.End else Alignment.Start) {
                    if (role == MessageRole.USER) {
                        if (assistant?.splitUserBubbleByLine == true) {
                            // 分气泡: 按用户输入的换行 (\n) 拆成多个独立气泡,
                            // 拆分逻辑见 splitIntoBubbleSegments (会保护代码块/表格内部的换行)
                            val bubbleSegments = remember(displayText) {
                                displayText.splitIntoBubbleSegments()
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalAlignment = Alignment.End,
                            ) {
                                bubbleSegments.fastForEachIndexed { segIndex, segment ->
                                    key(segIndex) {
                                      BubbleAvatarRow(
                                          isUser = true, model = model, assistant = assistant,
                                          showAvatar = !displaySettings.singleAvatarForSplitBubbles || segIndex == 0,
                                      ) {
                                        BubbleSurface(
                                            tailOnLeft = false,
                                            imagePath = displaySettings.userBubbleImagePath,
                                            cornerRadius = displaySettings.bubbleCornerRadius.dp,
                                            color = displaySettings.userBubbleColor?.let { it.toComposeColor() } ?: MaterialTheme.colorScheme.secondaryContainer,
                                            overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
                                            bubbleAlpha = bubbleAlpha,
                                            modifier = bubbleModifier,
                                            onClick = { onBubbleClick(segIndex) },
                                            onLongClick = onBubbleLongClick,
                                        ) {
                                            UserMessageTextColor {
                                                MarkdownOrCallRecord(
                                                    raw = segment,
                                                    content = segment.replaceRegexes(
                                                        assistant = assistant,
                                                        scope = AssistantAffectScope.USER,
                                                        visual = true,
                                                    ),
                                                    onClickCitation = onClickCitation
                                                )
                                            }
                                        }
                                      }
                                    }
                                }
                            }
                        } else {
                          BubbleAvatarRow(isUser = true, model = model, assistant = assistant) {
                            BubbleSurface(
                                tailOnLeft = false,
                                imagePath = displaySettings.userBubbleImagePath,
                                cornerRadius = displaySettings.bubbleCornerRadius.dp,
                                color = displaySettings.userBubbleColor?.let { it.toComposeColor() } ?: MaterialTheme.colorScheme.secondaryContainer,
                                overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
                                bubbleAlpha = bubbleAlpha,
                                modifier = bubbleModifier,
                                onClick = { onBubbleClick(0) },
                                onLongClick = onBubbleLongClick,
                            ) {
                                UserMessageTextColor {
                                    MarkdownOrCallRecord(
                                        raw = displayText,
                                        content = displayText.replaceRegexes(
                                            assistant = assistant,
                                            scope = AssistantAffectScope.USER,
                                            visual = true,
                                        ),
                                        onClickCitation = onClickCitation
                                    )
                                }
                            }
                          }
                        }
                        // 引用挂在气泡下面 (微信式灰条, 最多两行)
                        if (showQuote) {
                            quotePart?.let {
                                MessageQuoteBar(
                                    quote = it,
                                    assistant = assistant,
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .padding(end = BUBBLE_AVATAR_SLOT)
                                        .widthIn(max = maxBubbleWidth)
                                        .padding(top = 4.dp),
                                )
                            }
                        }
                    } else if (assistant?.splitBubbleByLine == true) {
                        // 分气泡: 按模型自己写的换行 (\n) 拆成多个独立气泡,
                        // 拆分逻辑见 splitIntoBubbleSegments (会保护代码块/表格内部的换行)
                        val bubbleSegments = remember(shownText, revealPending) {
                            if (revealPending) emptyList() else shownText.splitIntoBubbleSegments()
                        }
                        // 撤回: 被撤回的气泡缩小淡出后收拢 (历史消息直接不画, 不播动画)
                        val recallState = LocalRecallState.current
                        val firstVisibleSeg = bubbleSegments.indexOfFirst { recallState?.covers(it) != true }
                        if (revealPending) {
                            AssistantTypingBubble(model = model, assistant = assistant)
                        }
                        // 放字中: 每段气泡按这段「已收到的完整文本」定宽 (见 RevealWidthBox), 不随每个字变宽
                        val fullSegments = remember(displayText, reveal.revealing) {
                            if (reveal.revealing) displayText.splitIntoBubbleSegments() else emptyList()
                        }
                        Column {
                            bubbleSegments.fastForEachIndexed { segIndex, segment ->
                                key(segIndex) {
                                  val segVisible = recallState?.covers(segment) != true
                                  // 放字中新长出来的那一段: 只让气泡淡入 + 轻微上浮 (绘制层, 不动布局, 头像不动);
                                  // 第一段是接替等待跳点气泡的, 不上浮、从半透明起, 看着是原位换内容
                                  val enter = rememberBubbleEnter(
                                      animate = reveal.revealing && segIndex == bubbleSegments.lastIndex,
                                      from = if (segIndex == 0) 0.35f else 0f,
                                  )
                                  val fullSegment = fullSegments.getOrNull(segIndex)
                                      ?.takeIf { it.length > segment.length && it.startsWith(segment) }
                                  // 撤回: 淡出缩小后收拢 (自己算高度, 不用 AnimatedVisibility, 见 BubbleMotion.kt)
                                  RecallCollapsible(visible = segVisible) {
                                  Box(modifier = Modifier.padding(top = if (segIndex > firstVisibleSeg) 12.dp else 0.dp)) {
                                  BubbleAvatarRow(
                                      isUser = false, model = model, assistant = assistant,
                                      showAvatar = !displaySettings.singleAvatarForSplitBubbles || segIndex == firstVisibleSeg,
                                      bubbleModifier = Modifier.bubbleEnter(enter, rise = segIndex != 0),
                                  ) {
                                    if (displaySettings.showAssistantBubble && !segment.isPreviewOnlyCodeBlock()) {
                                        BubbleSurface(
                                            tailOnLeft = true,
                                            imagePath = displaySettings.assistantBubbleImagePath,
                                            cornerRadius = displaySettings.bubbleCornerRadius.dp,
                                            color = displaySettings.assistantBubbleColor?.let { it.toComposeColor() } ?: MaterialTheme.colorScheme.surfaceContainerHigh,
                                            overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
                                            bubbleAlpha = bubbleAlpha,
                                            modifier = bubbleModifier,
                                            onClick = { onBubbleClick(segIndex) },
                                            onLongClick = onBubbleLongClick,
                                            animateSize = animateBubbleSize,
                                        ) {
                                            if (showQuote && segIndex == 0) {
                                                quotePart?.let { MessageQuoteBlock(quote = it) }
                                            }
                                            // 流式光标: 内联跟在最后一个字符后面 (而非独立块掉到下一行)
                                            RevealWidthBox(
                                                fullContent = fullSegment?.let { full ->
                                                    @Composable {
                                                        MarkdownOrCallRecord(
                                                            raw = full,
                                                            content = full.replaceRegexes(
                                                                assistant = assistant,
                                                                scope = AssistantAffectScope.ASSISTANT,
                                                                visual = true,
                                                            ),
                                                            onClickCitation = {},
                                                        )
                                                    }
                                                },
                                            ) {
                                                MarkdownOrCallRecord(
                                                    raw = segment,
                                                    content = segment.replaceRegexes(
                                                        assistant = assistant,
                                                        scope = AssistantAffectScope.ASSISTANT,
                                                        visual = true,
                                                    ),
                                                    onClickCitation = onClickCitation,
                                                )
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = bubbleModifier
                                                .then(if (animateBubbleSize) Modifier.animateContentSize() else Modifier)
                                                .combinedClickable(
                                                    onClick = { onBubbleClick(segIndex) },
                                                    onLongClick = onBubbleLongClick,
                                                )
                                        ) {
                                            if (showQuote && segIndex == 0) {
                                                quotePart?.let { MessageQuoteBlock(quote = it) }
                                            }
                                            RevealWidthBox(
                                                fullContent = fullSegment?.let { full ->
                                                    @Composable {
                                                        MarkdownOrCallRecord(
                                                            raw = full,
                                                            content = full.replaceRegexes(
                                                                assistant = assistant,
                                                                scope = AssistantAffectScope.ASSISTANT,
                                                                visual = true,
                                                            ),
                                                            onClickCitation = {},
                                                        )
                                                    }
                                                },
                                            ) {
                                                MarkdownOrCallRecord(
                                                    raw = segment,
                                                    content = segment.replaceRegexes(
                                                        assistant = assistant,
                                                        scope = AssistantAffectScope.ASSISTANT,
                                                        visual = true,
                                                    ),
                                                    onClickCitation = onClickCitation,
                                                )
                                            }
                                        }
                                    }
                                  }
                                  }
                                  }
                                }
                            }
                        }
                    } else if (revealPending) {
                        AssistantTypingBubble(model = model, assistant = assistant)
                    } else {
                      // 单气泡: 接替等待跳点气泡, 第一个字出现时气泡从半透明淡入 (只动气泡, 不动头像, 不上浮);
                      // 历史消息直接显示。不用 AnimatedVisibility (它默认的 shrinkOut 会让长字的气泡左移抖动)
                      val enter = rememberBubbleEnter(animate = reveal.revealing, from = 0.35f)
                      // 放字中按已收到的完整正文定宽, 气泡不随每个字变宽
                      val fullText = displayText.takeIf { reveal.revealing && it.length > shownText.length }
                      run {
                      BubbleAvatarRow(
                          isUser = false, model = model, assistant = assistant,
                          bubbleModifier = Modifier.bubbleEnter(enter, rise = false),
                      ) {
                        if (displaySettings.showAssistantBubble && !shownText.isPreviewOnlyCodeBlock()) {
                            BubbleSurface(
                                tailOnLeft = true,
                                imagePath = displaySettings.assistantBubbleImagePath,
                                cornerRadius = displaySettings.bubbleCornerRadius.dp,
                                color = displaySettings.assistantBubbleColor?.let { it.toComposeColor() } ?: MaterialTheme.colorScheme.surfaceContainerHigh,
                                overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
                                bubbleAlpha = bubbleAlpha,
                                modifier = bubbleModifier,
                                onClick = { onBubbleClick(0) },
                                onLongClick = onBubbleLongClick,
                                animateSize = animateBubbleSize,
                            ) {
                                if (showQuote) {
                                    quotePart?.let { MessageQuoteBlock(quote = it) }
                                }
                                // 流式光标: 内联跟在最后一个字符后面 (而非独立块掉到下一行)
                                RevealWidthBox(
                                    fullContent = fullText?.let { full ->
                                        @Composable {
                                            MarkdownOrCallRecord(
                                                raw = full,
                                                content = full.replaceRegexes(
                                                    assistant = assistant,
                                                    scope = AssistantAffectScope.ASSISTANT,
                                                    visual = true,
                                                ),
                                                onClickCitation = {},
                                            )
                                        }
                                    },
                                ) {
                                    MarkdownOrCallRecord(
                                        raw = shownText,
                                        content = shownText.replaceRegexes(
                                            assistant = assistant,
                                            scope = AssistantAffectScope.ASSISTANT,
                                            visual = true,
                                        ),
                                        onClickCitation = onClickCitation,
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = bubbleModifier
                                    .then(if (animateBubbleSize) Modifier.animateContentSize() else Modifier)
                                    .combinedClickable(
                                        onClick = { onBubbleClick(0) },
                                        onLongClick = onBubbleLongClick,
                                    )
                            ) {
                                if (showQuote) {
                                    quotePart?.let { MessageQuoteBlock(quote = it) }
                                }
                                RevealWidthBox(
                                    fullContent = fullText?.let { full ->
                                        @Composable {
                                            MarkdownOrCallRecord(
                                                raw = full,
                                                content = full.replaceRegexes(
                                                    assistant = assistant,
                                                    scope = AssistantAffectScope.ASSISTANT,
                                                    visual = true,
                                                ),
                                                onClickCitation = {},
                                            )
                                        }
                                    },
                                ) {
                                    MarkdownOrCallRecord(
                                        raw = shownText,
                                        content = shownText.replaceRegexes(
                                            assistant = assistant,
                                            scope = AssistantAffectScope.ASSISTANT,
                                            visual = true,
                                        ),
                                        onClickCitation = onClickCitation,
                                    )
                                }
                            }
                        }
                      }
                      }
                    }
                }
                // 快捷菜单浮层: 只在锚定的气泡块上渲染
                if (showBubbleMenu) {
                    bubbleMenu?.invoke(role == MessageRole.USER, menuAnchor)
                }
                }
            }
        }

        is UIMessagePart.Video -> {
            Surface(
                tonalElevation = 2.dp,
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW)
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    intent.data = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        part.url.toUri().toFile()
                    )
                    val chooserIndent = Intent.createChooser(intent, null)
                    context.startActivity(chooserIndent)
                },
                modifier = sideIndent,
                shape = RoundedCornerShape(8.dp),
            ) {
                Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                    Icon(HugeIcons.Video01, null)
                }
            }
        }

        is UIMessagePart.Audio -> {
            // 音频文件 (如工具返回的语音) 同样是语音条: 带头像 + 同款气泡尾巴
            BubbleAvatarRow(isUser = isUserRole, model = model, assistant = assistant) {
                AudioPlayerBubble(url = part.url, bubbleAlpha = bubbleAlpha, isUser = isUserRole)
            }
        }

        is UIMessagePart.VoiceMessage -> {
            // 转写/语气行在气泡外下方 (与 meta 小字同款样式), 气泡本体只有播放条
            val isUserMsg = role == MessageRole.USER
            Column(
                horizontalAlignment = if (isUserMsg) Alignment.End else Alignment.Start
            ) {
                BubbleAvatarRow(isUser = isUserMsg, model = model, assistant = assistant) {
                    VoiceMessageBubble(
                        voiceMessage = part,
                        isUser = isUserMsg,
                        bubbleAlpha = bubbleAlpha,
                    )
                }
                val emoLine = buildString {
                    if (part.emotion.isNotBlank()) append(part.emotion)
                    if (part.voiceEvents.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(part.voiceEvents.split(",").joinToString(" · "))
                    }
                }
                val hasFoldText = part.transcript.isNotBlank() || emoLine.isNotBlank()
                // 转写 + 语气默认收起; 展开开关在组末「宝宝 · 时间」小字左边 (见 ChatList 的 meta 行)
                val foldOpen = VoiceTextFold.open[part.url] == true
                AnimatedVisibility(visible = foldOpen && hasFoldText, modifier = sideIndent) {
                    Column(horizontalAlignment = if (isUserMsg) Alignment.End else Alignment.Start) {
                        if (part.transcript.isNotBlank()) {
                            Text(
                                text = part.transcript,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                modifier = Modifier.padding(top = 3.dp),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (emoLine.isNotBlank()) {
                            Text(
                                text = emoLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                                modifier = Modifier.padding(top = 2.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        is UIMessagePart.Image -> {
            val isImageLoading =
                part.url.isBlank() || part.url.matches(Regex("^data:image/[^;]*;base64,\\s*$"))
            if (isImageLoading) {
                Box(
                    modifier = sideIndent
                        .size(72.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .shimmer(isLoading = true)
                )
            } else if (me.rerere.rikkahub.data.sticker.StickerLibraryRepository.isStickerFileUrl(part.url) &&
                remember(part.url) {
                    runCatching { !java.io.File(part.url.removePrefix("file://")).exists() }.getOrDefault(false)
                }
            ) {
                // 表情包图片文件已丢失 (旧版删除消息/会话时被连带删掉): 显示一行小字占位, 不再留一块空白
                BubbleAvatarRow(isUser = isUserRole, model = model, assistant = assistant) {
                    Text(
                        text = "[表情包]",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                }
            } else if (me.rerere.rikkahub.data.sticker.StickerLibraryRepository.isStickerFileUrl(part.url)) {
                // 表情包: 按图片真实比例定框 (长边 100dp), 圆角裁的是图片本身,
                // 不再是 96dp 方框里留白 (长方形图以前上下空一截, 四角也不圆)
                val stickerPainter = coil3.compose.rememberAsyncImagePainter(model = part.url)
                val intrinsic = stickerPainter.intrinsicSize
                val ratio = if (intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f) {
                    intrinsic.width / intrinsic.height
                } else 1f
                val maxSide = 100.dp
                val stickerW = if (ratio >= 1f) maxSide else maxSide * ratio
                val stickerH = if (ratio >= 1f) maxSide / ratio else maxSide
                // 表情包同样每张旁边带头像 (同样垂直居中), 不套气泡、不带尾巴
                BubbleAvatarRow(isUser = isUserRole, model = model, assistant = assistant) {
                    androidx.compose.foundation.Image(
                        painter = stickerPainter,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .size(width = stickerW, height = stickerH)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
            } else {
                ZoomableAsyncImage(
                    model = part.url,
                    contentDescription = null,
                    modifier = sideIndent
                        .clip(MaterialTheme.shapes.medium)
                        .height(72.dp)
                )
            }
        }

        is UIMessagePart.Document -> {
            Surface(
                tonalElevation = 2.dp,
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW)
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    intent.data = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        part.url.toUri().toFile()
                    )
                    val chooserIndent = Intent.createChooser(intent, null)
                    context.startActivity(chooserIndent)
                },
                modifier = sideIndent,
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.tertiaryContainer
            ) {
                ProvideTextStyle(MaterialTheme.typography.labelSmall) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when (part.mime) {
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                                Icon(
                                    painter = painterResource(R.drawable.docx),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            "application/pdf" -> {
                                Icon(
                                    painter = painterResource(R.drawable.pdf),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            else -> {
                                Icon(
                                    imageVector = HugeIcons.File02,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Text(
                            text = part.fileName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 200.dp)
                        )
                    }
                }
            }
        }

        else -> {
            // Skip unknown part types (e.g., deprecated ToolCall, ToolResult, Search)
        }
    }
}

// 用户消息的引用条: 挂在气泡下面, 微信式小灰条, "名字：原话" 最多两行
// 名字跟随备注: 引用的是助手时显示当前备注名 (无备注显示助手名), 改备注后旧引用也跟着变
@Composable
private fun MessageQuoteBar(
    quote: UIMessagePart.Quote,
    assistant: Assistant?,
    modifier: Modifier = Modifier,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val nameColor = if (dark) Color(0xFF5E5E5E) else Color(0xFFBDBDBD)
    val textColor = if (dark) Color(0xFF808080) else Color(0xFFA6A6A6)
    val bg = Color(0xFF1B1B1B)
    val lineColor = Color(0xFFE2E2E2)
    val author = assistant?.let { a ->
        val remark = a.contactRemark.ifBlank { a.name }
        if (quote.quotedAuthor == a.name || (a.contactRemark.isNotBlank() && quote.quotedAuthor == a.contactRemark)) remark.ifBlank { quote.quotedAuthor } else null
    } ?: quote.quotedAuthor
    Text(
        text = androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = nameColor)) {
                append(author)
                append("：")
            }
            append(recalledQuoteText(quote).replace(Regex("\\s*\n\\s*"), " "))
        },
        fontSize = 11.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Light,
        color = textColor,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = if (dark) {
            modifier
                .clip(RoundedCornerShape(5.dp))
                .background(bg)
                .padding(horizontal = 8.dp, vertical = 5.dp)
        } else {
            // 浅色：无底色，左侧一条细灰线
            modifier
                .drawBehind {
                    drawLine(
                        color = lineColor,
                        start = Offset(x = 0.75.dp.toPx(), y = 0f),
                        end = Offset(x = 0.75.dp.toPx(), y = size.height),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                }
                .padding(start = 7.dp, top = 1.dp, bottom = 1.dp)
        },
    )
}

// 消息内引用块: 正文气泡内顶部展示被引用的消息 (玫瑰粉左边框 + 浅色底)
@Composable
private fun MessageQuoteBlock(
    quote: UIMessagePart.Quote,
    modifier: Modifier = Modifier,
) {
    val rose = Color(0xFFD3A9A3)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(rose.copy(alpha = 0.10f))
            .drawBehind {
                drawLine(
                    color = rose.copy(alpha = 0.45f),
                    start = Offset(x = 1.dp.toPx(), y = 0f),
                    end = Offset(x = 1.dp.toPx(), y = size.height),
                    strokeWidth = 2.dp.toPx(),
                )
            }
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = quote.quotedAuthor,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF9A6F68),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = recalledQuoteText(quote),
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


// 等待动画: 三个 6dp 粉点上下跳动 (周期 1.1s, 相位差 0.15s)。
// ChatList 的独立等待项与消息内等待态共用, 保证两处样式完全一致
@Composable
internal fun BouncingLoadingDots(modifier: Modifier = Modifier) {
    // 跟随「思考链爱心颜色」, 没设就是原来的裸粉
    val dotColor = LocalDisplaySettings.current.thinkingHeartColor?.let { it.toComposeColor() }
        ?: Color(0xFFD3A9A3)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BouncingLoadingDot(delayMillis = 0, color = dotColor)
        BouncingLoadingDot(delayMillis = 150, color = dotColor)
        BouncingLoadingDot(delayMillis = 300, color = dotColor)
    }
}

// 他在打字: AI 头像 (32dp) + 带尾巴的 AI 气泡 (同色同透明度), 气泡里是三个跳动粉点。
// ChatList 的独立等待项 和 消息内等待态 (思考中尚无正文) 共用, 正文到达后由第一个文字气泡原位接替
@Composable
internal fun AssistantTypingBubble(
    model: Model?,
    assistant: Assistant?,
    modifier: Modifier = Modifier,
) {
    val displaySettings = LocalDisplaySettings.current
    val bubbleAlpha = 1f - displaySettings.chatBubbleTransparency / 100f
    BubbleAvatarRow(isUser = false, model = model, assistant = assistant, modifier = modifier) {
        if (displaySettings.showAssistantBubble) {
            BubbleSurface(
                tailOnLeft = true,
                imagePath = displaySettings.assistantBubbleImagePath,
                cornerRadius = displaySettings.bubbleCornerRadius.dp,
                color = displaySettings.assistantBubbleColor?.let { it.toComposeColor() } ?: MaterialTheme.colorScheme.surfaceContainerHigh,
                overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
                bubbleAlpha = bubbleAlpha,
            ) {
                // 跳点上跳 6dp, 上下各留一点空间, 气泡高度与单行文字气泡接近
                BouncingLoadingDots(modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp))
            }
        } else {
            BouncingLoadingDots()
        }
    }
}

// 单个跳动粉点: 6dp 圆点, 550ms 上跳 + 550ms 回落 (一个周期 1.1s), 用 StartOffset 做相位差
@Composable
private fun BouncingLoadingDot(
    delayMillis: Int,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFD3A9A3),
) {
    val transition = rememberInfiniteTransition(label = "bouncingDot")
    val offsetY by transition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = StartOffset(delayMillis),
        ),
        label = "bouncingDotOffset",
    )
    Box(
        modifier = modifier
            .offset(y = offsetY.dp)
            .size(6.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@OptIn(FlowPreview::class)
@Composable
private fun MessagePartsBlock(
    // 消息 id: 正文匀速显示按 (消息, 内容块) 记账
    messageId: String,
    assistant: Assistant?,
    role: MessageRole,
    model: Model?,
    parts: List<UIMessagePart>,
    annotations: List<UIMessageAnnotation>,
    loading: Boolean,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    showSideAvatar: Boolean = false,
    onBubbleClick: (blockIndex: Int, segmentIndex: Int) -> Unit = { _, _ -> },
    onBubbleLongClick: () -> Unit = {},
    // 点气泡快捷菜单浮层: showBubbleMenu 为 true 且内容块索引等于 menuBlockIndex 时,
    // 锚定渲染在该气泡块上方 (alignEnd 表示是否靠气泡右缘对齐, anchor 为气泡块的位置尺寸信息)
    bubbleMenu: (@Composable (alignEnd: Boolean, anchor: BubbleMenuAnchor) -> Unit)? = null,
    showBubbleMenu: Boolean = false,
    menuBlockIndex: Int = -1,
    showStreamingCursor: Boolean = false,
) {
    val context = LocalContext.current
    val contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)

    // 消息输出HapticFeedback
    val hapticFeedback = LocalHapticFeedback.current
    val displaySettings = LocalDisplaySettings.current
    // AI / 用户气泡透明度分开: 用户未单独设置时跟随 AI
    val bubbleAlpha = 1f - (
        if (role == MessageRole.USER) displaySettings.userBubbleTransparency ?: displaySettings.chatBubbleTransparency
        else displaySettings.chatBubbleTransparency
    ) / 100f
    val partsState by rememberUpdatedState(parts)

    val handleClickCitation: (String) -> Unit = remember {
        handler@{ citationId ->
            partsState.forEach { part ->
                if (part is UIMessagePart.Tool && part.toolName == "search_web" && part.isExecuted) {
                    val outputText = part.output.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
                    val items =
                        runCatching { JsonInstant.parseToJsonElement(outputText).jsonObject["items"]?.jsonArray }.getOrNull()
                            ?: return@forEach
                    items.forEach { item ->
                        val id = item.jsonObject["id"]?.jsonPrimitive?.content ?: return@forEach
                        val url = item.jsonObject["url"]?.jsonPrimitive?.content ?: return@forEach
                        if (citationId == id) {
                            context.openUrl(url)
                            return@handler
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(displaySettings) {
        snapshotFlow { partsState }
            .debounce(50.milliseconds)
            .collect { parts ->
                if (parts.isNotEmpty() && loading && displaySettings.enableMessageGenerationHapticEffect) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                }
            }
    }

    // 等待跳点: 正在生成的 assistant 消息 (最后一条且生成中) 还没有任何可见输出
    // (无思考/工具/正文文本/媒体附件) 时, 在本消息自己的内容列顶部显示三粉点;
    // 思考/正文一旦到达, 这里立即消失, 思考链行在同一个头像列原地出现。
    // 独立 loading item 此时已隐藏 (见 ChatList), 保证 "等待 -> 思考 -> 正文" 全程只有一个头像
    // (等待跳点改为画在各内容块之后, 见下方 showTypingBubble: 思考链出现后跳点气泡仍留在其下方)

    // Render parts in original order (group thinking/tool as chain-of-thought)
    // 气泡最大宽度: 0.75 屏宽
    val maxBubbleWidth = (LocalConfiguration.current.screenWidthDp * 0.75).dp
    // 分头像规则: 只有消息里实际用了工具时才分阶段头像 (思考/工具/回复各带一个);
    // 普通回复 (思考+正文) 一体, 全部排在组头像下方
    val hasToolParts = remember(parts) {
        parts.any { it is UIMessagePart.Tool && it.toolName != me.rerere.rikkahub.data.ai.tools.RECALL_TOOL_NAME }
    }
    // 撤回: 本条回复撤了几条, 思考标题末尾显示「 · 撤回了N条」
    val recallSuffix = remember(parts) {
        val n = parts.filterIsInstance<UIMessagePart.Tool>()
            .filter { it.toolName == me.rerere.rikkahub.data.ai.tools.RECALL_TOOL_NAME }
            .sumOf { it.recallCount() }
        if (n > 0) " · 撤回了${n}条" else ""
    }
    val stageAvatar = showSideAvatar && hasToolParts
    // 非分头像模式: 回复后面单独出现的动作并进前面的思考标题 (「已深度思考 · N秒 · M个动作」)
    val groupedParts = remember(parts, stageAvatar) {
        val g = parts.groupMessageParts()
        if (stageAvatar) g else g.hoistToolOnlyBlocks()
    }
    // 工具调用折叠进思考链标题: 「已深度思考 · 1秒 · N个动作」, 默认收起, 点标题展开工具列表
    val toolCount = remember(parts) {
        parts.count { it is UIMessagePart.Tool && it.toolName != me.rerere.rikkahub.data.ai.tools.RECALL_TOOL_NAME }
    }
    val firstReasoning = remember(parts) { parts.firstOrNull { it is UIMessagePart.Reasoning } as? UIMessagePart.Reasoning }
    val firstToolBlockIndex = remember(groupedParts) {
        groupedParts.indexOfFirst { b ->
            b is MessagePartBlock.ThinkingBlock && b.steps.any { it is ThinkingStep.ToolStep }
        }
    }
    // 等待跳点气泡: 正在生成的 assistant 消息还没有可见正文 (文字/语音条/媒体) 时,
    // 在思考链/工具下方显示 头像 + 带尾巴的三点气泡; 第一段正文到达后由文字气泡原位接替,
    // 头像全程不消失。还没有任何输出时它就是唯一内容 (等同原来的顶部跳点)
    val showTypingBubble = showStreamingCursor && role == MessageRole.ASSISTANT &&
        groupedParts.none { b ->
            when (b) {
                is MessagePartBlock.ThinkingBlock -> false
                is MessagePartBlock.TtsBlock -> true
                is MessagePartBlock.ContentBlock -> b.part.isRenderedContentPart() &&
                    ((b.part as? UIMessagePart.Text)?.text?.isNotBlank() ?: true)
            }
        }
    var toolsExpanded by remember { mutableStateOf(false) }
    val setToolsExpanded: (Boolean) -> Unit = { toolsExpanded = it }
    // 思考链合并 (非分头像模式): 每个思考块 (挨着的思考+动作) 只显示一行标题,
    // 展开状态按块记; 中间夹了回复就是另一个块, 第二个起标题叫「又想了想」
    val blockExpanded = remember { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>() }
    val firstReasoningBlockIndex = remember(groupedParts) {
        groupedParts.indexOfFirst { b ->
            b is MessagePartBlock.ThinkingBlock && b.steps.any { it is ThinkingStep.ReasoningStep }
        }
    }
    groupedParts.fastForEachIndexed { blockIndex, block ->
        when (block) {
            is MessagePartBlock.ThinkingBlock -> {
                if (block.steps.isNotEmpty()) {
                    val isReasoningOnlyBlock = block.steps.fastAll { it is ThinkingStep.ReasoningStep }
                    // 分头像时把思考与工具按连续段拆开, 各自带一个头像 (对应原型分阶段结构)
                    val stageRuns = remember(block.steps) {
                        val runs = mutableListOf<Pair<Boolean, MutableList<ThinkingStep>>>()
                        block.steps.forEach { step ->
                            val isReasoning = step is ThinkingStep.ReasoningStep
                            if (runs.isNotEmpty() && runs.last().first == isReasoning) {
                                runs.last().second.add(step)
                            } else {
                                runs.add(isReasoning to mutableListOf(step))
                            }
                        }
                        runs
                    }
                    // 本块的标题思考 (块内第一段思考) / 本块动作数 / 其余思考的耗时 (加到标题秒数里)
                    val blockHeader = remember(block.steps) {
                        block.steps.firstOrNull { it is ThinkingStep.ReasoningStep }
                            ?.let { (it as ThinkingStep.ReasoningStep).reasoning }
                    }
                    val blockToolCount = remember(block.steps) { block.steps.count { it is ThinkingStep.ToolStep } }
                    val blockExtraDuration = remember(block.steps) {
                        block.steps.filterIsInstance<ThinkingStep.ReasoningStep>()
                            .map { it.reasoning }
                            .filter { blockHeader == null || it.createdAt != blockHeader.createdAt }
                            .fold(kotlin.time.Duration.ZERO) { acc, r ->
                                acc + ((r.finishedAt ?: kotlin.time.Clock.System.now()) - r.createdAt)
                            }
                    }
                    // 本块还在进行: 正在生成且它是最后一块 (后面还没有正文)
                    val blockLive = loading && blockIndex == groupedParts.lastIndex
                    val thisBlockExpanded = blockExpanded[blockIndex] == true
                    val blockTitle = if (blockIndex == firstReasoningBlockIndex) stringResource(R.string.rely_thought_deep) else stringResource(R.string.rely_thought_again)
                    // 收起时隐藏工具条目; 运行中 / 等待审批 / 等待回答的工具始终显示 (需要用户看见或操作)
                    val shownSteps = block.steps.filter { step ->
                        when (step) {
                            // 块内第二段起的思考: 展开或正在吐字时才显示 (挂在同一行标题下)
                            is ThinkingStep.ReasoningStep -> blockHeader == null ||
                                step.reasoning.createdAt == blockHeader.createdAt ||
                                thisBlockExpanded || step.reasoning.finishedAt == null
                            is ThinkingStep.ToolStep -> thisBlockExpanded ||
                                (loading && !step.tool.isExecuted) ||
                                step.tool.approvalState is me.rerere.ai.ui.ToolApprovalState.Pending
                        }
                    }
                    // 没有思考链但有工具: 在第一个工具块顶部放一个只写「N个动作」的小标题
                    val showActionsOnlyHeader = if (stageAvatar) {
                        toolCount > 0 && firstReasoning == null && blockIndex == firstToolBlockIndex
                    } else {
                        blockToolCount > 0 && blockHeader == null
                    }
                    val segments: List<List<ThinkingStep>> =
                        if (stageAvatar) stageRuns.map { it.second } else listOf(shownSteps)
                    // 分头像结构 (定稿 v4): 每个环节 (思考/工具/第二段思考) 各带一个头像,
                    // 环节之间留出呼吸间距, 像微信语音序列那样一列排下来
                    val stageGap = 12.dp
                    segments.forEachIndexed { segIndex, steps ->
                        val segmentContent: @Composable () -> Unit = {
                            ChainOfThought(
                                modifier = Modifier.animateContentSize(),
                                steps = steps,
                                collapsedAdaptiveWidth = isReasoningOnlyBlock,
                            ) { step ->
                                when (step) {
                                    is ThinkingStep.ReasoningStep -> {
                                        key(step.reasoning.createdAt) {
                                            if (stageAvatar) {
                                                val isHeaderReasoning = firstReasoning != null &&
                                                    step.reasoning.createdAt == firstReasoning.createdAt
                                                ChatMessageReasoningStep(
                                                    reasoning = step.reasoning,
                                                    model = model,
                                                    assistant = assistant,
                                                    collapsedAdaptiveWidth = isReasoningOnlyBlock,
                                                    onLongClick = onBubbleLongClick,
                                                    toolCount = if (isHeaderReasoning) toolCount else 0,
                                                    onToolsExpandedChange = if (isHeaderReasoning && toolCount > 0) setToolsExpanded else null,
                                                    extraSuffix = if (isHeaderReasoning) recallSuffix else "",
                                                )
                                            } else {
                                                val isBlockHeader = blockHeader != null &&
                                                    step.reasoning.createdAt == blockHeader.createdAt
                                                ChatMessageReasoningStep(
                                                    reasoning = step.reasoning,
                                                    model = model,
                                                    assistant = assistant,
                                                    collapsedAdaptiveWidth = isReasoningOnlyBlock,
                                                    onLongClick = onBubbleLongClick,
                                                    toolCount = if (isBlockHeader) blockToolCount else 0,
                                                    onToolsExpandedChange = if (isBlockHeader) ({ v: Boolean -> blockExpanded[blockIndex] = v }) else null,
                                                    titlePrefix = if (isBlockHeader) blockTitle else stringResource(R.string.rely_thought_more),
                                                    groupLoading = if (isBlockHeader) blockLive else null,
                                                    extraDuration = if (isBlockHeader) blockExtraDuration else kotlin.time.Duration.ZERO,
                                                    showSeconds = isBlockHeader,
                                                    extraSuffix = if (isBlockHeader && blockIndex == firstReasoningBlockIndex) recallSuffix else "",
                                                )
                                            }
                                        }
                                    }

                                    is ThinkingStep.ToolStep -> {
                                        key(step.tool.toolCallId.ifBlank { step.hashCode().toString() }) {
                                            ChatMessageToolStep(
                                                tool = step.tool,
                                                loading = loading && !step.tool.isExecuted,
                                                allParts = parts,
                                                onToolApproval = onToolApproval,
                                                onToolAnswer = onToolAnswer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        when {
                            stageAvatar && segIndex == 0 -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ChatMessageSideAvatar(
                                        isUser = false,
                                        model = model,
                                        assistant = assistant,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        segmentContent()
                                    }
                                }
                            }
                            stageAvatar -> {
                                // 后续环节: 同样带头像, 与上一环节拉开呼吸间距
                                Row(
                                    modifier = Modifier.padding(top = stageGap),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ChatMessageSideAvatar(
                                        isUser = false,
                                        model = model,
                                        assistant = assistant,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        segmentContent()
                                    }
                                }
                            }
                            else -> {
                                // 思考链/工具不带头像, 缩进到与气泡左缘对齐
                                if (steps.isNotEmpty() || showActionsOnlyHeader) {
                                    Column(modifier = Modifier.padding(start = BUBBLE_AVATAR_SLOT)) {
                                        if (showActionsOnlyHeader) {
                                            ToolActionsHeader(
                                                count = blockToolCount,
                                                expanded = thisBlockExpanded,
                                                onToggle = { blockExpanded[blockIndex] = !thisBlockExpanded },
                                            )
                                        }
                                        if (steps.isNotEmpty()) {
                                            segmentContent()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is MessagePartBlock.TtsBlock -> {
                // v4: TTS 语音条作为独立消息, 跟随 AI 气泡外壳, 带头像
                if (stageAvatar) {
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChatMessageSideAvatar(
                            isUser = false,
                            model = model,
                            assistant = assistant,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            TtsMessageBubble(
                                text = block.text,
                                bubbleAlpha = bubbleAlpha,
                                maxBubbleWidth = maxBubbleWidth,
                            )
                        }
                    }
                } else {
                    TtsMessageBubble(
                        text = block.text,
                        bubbleAlpha = bubbleAlpha,
                        maxBubbleWidth = maxBubbleWidth,
                        model = model,
                        assistant = assistant,
                        modifier = Modifier.padding(
                            top = if (groupedParts.hasVisibleBlockBefore(blockIndex)) 8.dp else 0.dp
                        ),
                    )
                }
            }

            // 等待跳点气泡显示期间, 空白正文 (流式刚建出的空 Text) 不画空气泡, 由跳点气泡占位
            is MessagePartBlock.ContentBlock -> {
                val recallPart = (block.part as? UIMessagePart.Tool)
                    ?.takeIf { it.toolName == me.rerere.rikkahub.data.ai.tools.RECALL_TOOL_NAME }
                if (recallPart != null) {
                    // 撤回工具: 进行中显示「正在撤回…」; 完成后数字并进思考标题, 没有思考标题时单独一行
                    if (!recallPart.isExecuted) {
                        RecallStatusLine("正在撤回…")
                    } else if (firstReasoning == null) {
                        val n = recallPart.recallCount()
                        if (n > 0) RecallStatusLine("撤回了${n}条")
                    }
                } else if (block.part.isRenderedContentPart() &&
                !(showTypingBubble && (block.part as? UIMessagePart.Text)?.text?.isBlank() == true)) {
                // 气泡之间 ~12dp: 外层 Column 已有 4dp, 前面有可见内容时再补 8dp
                val prevIsThinking = blockIndex > 0 && groupedParts[blockIndex - 1] is MessagePartBlock.ThinkingBlock
                val contentTopGap = if (!prevIsThinking && groupedParts.hasVisibleBlockBefore(blockIndex)) 8.dp else 0.dp
                val content: @Composable () -> Unit = {
                    key(block.index) {
                      Box(modifier = Modifier.padding(top = contentTopGap)) {
                        MessageContentBlock(
                            block = block,
                            messageId = messageId,
                            role = role,
                            assistant = assistant,
                            model = model,
                            parts = parts,
                            isLastBlock = blockIndex == groupedParts.lastIndex,
                            bubbleAlpha = bubbleAlpha,
                            maxBubbleWidth = maxBubbleWidth,
                            showStreamingCursor = showStreamingCursor,
                            onBubbleClick = { segmentIdx -> onBubbleClick(blockIndex, segmentIdx) },
                            onBubbleLongClick = onBubbleLongClick,
                            onClickCitation = handleClickCitation,
                            showBubbleMenu = showBubbleMenu && blockIndex == menuBlockIndex,
                            bubbleMenu = bubbleMenu,
                        )
                      }
                    }
                }
                if (stageAvatar) {
                    // 回复阶段: 同样带头像, 与上方环节拉开呼吸间距
                    Row(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChatMessageSideAvatar(
                            isUser = false,
                            model = model,
                            assistant = assistant,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            content()
                        }
                    }
                } else {
                    content()
                }
            } }
        }
    }

    if (showTypingBubble) {
        AssistantTypingBubble(
            model = model,
            assistant = assistant,
            modifier = Modifier.padding(top = if (stageAvatar) 12.dp else 0.dp),
        )
    }
 
    // Annotations (always rendered at the end)
    if (annotations.isNotEmpty()) {
        Column(
            modifier = avatarSideIndent(role == MessageRole.USER).animateContentSize(),
        ) {
            var expand by remember { mutableStateOf(false) }
            if (expand) {
                ProvideTextStyle(
                    MaterialTheme.typography.labelMedium.copy(
                        color = MaterialTheme.extendColors.gray8.copy(alpha = 0.65f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .drawWithContent {
                                drawContent()
                                drawRoundRect(
                                    color = contentColor.copy(alpha = 0.2f),
                                    size = Size(width = 10f, height = size.height),
                                )
                            }
                            .padding(start = 16.dp)
                            .padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        annotations.fastForEachIndexed { index, annotation ->
                            when (annotation) {
                                is UIMessageAnnotation.UrlCitation -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Favicon(annotation.url, modifier = Modifier.size(20.dp))
                                        Text(
                                            text = buildAnnotatedString {
                                                append("${index + 1}. ")
                                                withLink(LinkAnnotation.Url(annotation.url)) {
                                                    append(annotation.title.urlDecode())
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            TextButton(
                onClick = {
                    expand = !expand
                }
            ) {
                Text(stringResource(R.string.citations_count, annotations.size))
            }
        }
    }
 
    // 工作区文件 chip: assistant 消息下方展示被 workspace_write_file/
    // workspace_edit_file 写入/编辑的文件, 点击可导出/分享。
    // 仅在归属工作区的 assistant 消息中渲染, 不影响用户消息和其它布局。
    if (role == MessageRole.ASSISTANT) {
        EditedFilesList(
            parts = parts,
            assistant = assistant,
            modifier = Modifier.padding(start = BUBBLE_AVATAR_SLOT),
        )
    }
}
 
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BubbleSurface(
    imagePath: String,
    cornerRadius: Dp,
    color: Color,
    overlayEnabled: Boolean,
    bubbleAlpha: Float,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    // 非 null 时使用带小尾巴的 18dp 气泡形状 (true = 尾巴在左下, AI; false = 尾巴在右下, 用户),
    // 内边距改为 水平 16dp / 垂直 9dp; null 时保持原来的圆角与 8dp 内边距
    tailOnLeft: Boolean? = null,
    // 流式放字期间关掉尺寸动画: animateContentSize 会先按旧尺寸裁掉新长出的字再慢慢追上
    animateSize: Boolean = true,
    content: @Composable () -> Unit,
) {
    val sizeAnim = if (animateSize) Modifier.animateContentSize() else Modifier
    val bubbleShape: Shape = if (tailOnLeft != null) {
        BubbleTailShape(cornerRadius = BUBBLE_TAIL_RADIUS, tailOnLeft = tailOnLeft)
    } else {
        RoundedCornerShape(cornerRadius)
    }
    val contentPadding: PaddingValues = if (tailOnLeft != null) {
        PaddingValues(
            start = if (tailOnLeft) 10.dp + BUBBLE_TAIL_OVERHANG else 10.dp,
            end = if (tailOnLeft) 10.dp else 10.dp + BUBBLE_TAIL_OVERHANG,
            top = 6.dp,
            bottom = 6.dp,
        )
    } else {
        PaddingValues(8.dp)
    }
    // 点按弹快捷菜单, 长按打开完整操作面板
    val clickableModifier = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(
            onClick = onClick ?: {},
            onLongClick = onLongClick,
        )
    } else {
        Modifier
    }
    val hasImage = imagePath.isNotBlank() && java.io.File(imagePath).exists()
    val liquidGlassOn = LocalLiquidGlass.current != null
    if (liquidGlassOn) {
        // 液态玻璃: 形状不变 (带尾巴 / 圆角), 填充换成折射玻璃; 用户气泡叠「我的气泡底色」
        Box(
            modifier = modifier
                .then(sizeAnim)
                .clip(bubbleShape)
                .liquidGlass(
                    shape = bubbleShape,
                    isMine = tailOnLeft == false,
                    cornerRadius = if (tailOnLeft != null) BUBBLE_TAIL_RADIUS else cornerRadius,
                )
                .then(clickableModifier)
        ) {
            Column(modifier = Modifier.padding(contentPadding)) { content() }
        }
    } else if (hasImage) {
        Box(
            modifier = modifier
                .then(sizeAnim)
                .clip(bubbleShape)
                .then(clickableModifier)
        ) {
            AsyncImage(
                model = imagePath,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            if (overlayEnabled) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(color.copy(alpha = bubbleAlpha))
                )
            }
            Column(modifier = Modifier.padding(contentPadding)) { content() }
        }
    } else {
        // 气泡磨砂玻璃 (iMessage 风格): 模糊透出背景颜色, 不发白不发黑
        // 生效条件: 开关开启 + 存在聊天背景图/背景色 + 系统支持
        val settings = LocalSettings.current
        val displaySettings = LocalDisplaySettings.current
        val hazeState = LocalHazeState.current
        val hasChatBg = settings.getCurrentAssistant().background != null ||
            displaySettings.chatBackgroundColor != null
        val glass = displaySettings.bubbleGlassEnabled && hazeState != null && hasChatBg
        // 旧版「气泡液体玻璃」已停用 (开关改绑到新的液态玻璃, 见上面 liquidGlassOn 分支), 这里固定不走
        val liquid = false
        if (liquid) {
            // 液体玻璃: 轻模糊透出背景 + 细内描边 + 顶部柔光, 底色 = 气泡色 × 用户透明度
            val shape = bubbleShape
            Box(
                modifier = modifier
                    .then(sizeAnim)
                    .clip(shape)
                    .then(
                        if (hazeState != null && hasChatBg) Modifier.hazeEffect(
                            state = hazeState,
                            style = HazeStyle(
                                backgroundColor = Color.Transparent,
                                tints = listOf(HazeTint(color.copy(alpha = bubbleAlpha))),
                                blurRadius = LIQUID_GLASS_BLUR,
                            )
                        ) else Modifier.background(color.copy(alpha = bubbleAlpha))
                    )
                    .liquidGlassEdge(shape)
                    .then(clickableModifier)
            ) {
                Column(modifier = Modifier.padding(contentPadding)) { content() }
            }
        } else if (glass) {
            // 磨砂模式: 用普通 Box 而非 Surface(onClick), 去掉 48dp 最小触摸尺寸撑高,
            // 气泡物理上紧贴内容, 大小和关闭磨砂时观感一致
            Box(
                modifier = modifier
                    .then(sizeAnim)
                    // 先裁圆角再模糊: 磨砂层不会溢出气泡圆角
                    .clip(bubbleShape)
                    .then(
                        Modifier.hazeEffect(
                            state = hazeState!!,
                            // tint = 气泡色 × 用户透明度: 模糊透出背景图颜色, 不发白/不发黑
                            style = HazeStyle(
                                backgroundColor = Color.Transparent,
                                tints = listOf(HazeTint(color.copy(alpha = bubbleAlpha))),
                            )
                        )
                    )
                    .then(clickableModifier)
            ) {
                Column(modifier = Modifier.padding(contentPadding)) { content() }
            }
        } else {
            Box(
                modifier = modifier
                    .then(sizeAnim)
                    .clip(bubbleShape)
                    .background(color.copy(alpha = bubbleAlpha))
                    .then(clickableModifier)
            ) {
                Column(modifier = Modifier.padding(contentPadding)) { content() }
            }
        }
    }
}
 
/**
 * 每条气泡一行: 头像 (32dp 圆) + 12dp 间距 + 气泡, 头像与气泡垂直居中;
 * AI 头像在左, 用户头像在右. 气泡用 weight(fill = false) 收在剩余宽度内.
 */
@Composable
private fun BubbleAvatarRow(
    isUser: Boolean,
    model: Model?,
    assistant: Assistant?,
    modifier: Modifier = Modifier,
    showAvatar: Boolean = true,
    // 只作用在气泡 (不含头像) 上的修饰, 如流式入场的淡入; 头像始终钉在原位
    bubbleModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BUBBLE_AVATAR_GAP),
    ) {
        if (!isUser) {
            // 分气泡单头像: 非首个气泡只留同宽空位, 保持对齐
            if (showAvatar) ChatMessageSideAvatar(isUser = false, model = model, assistant = assistant)
            else Spacer(modifier = Modifier.size(BUBBLE_AVATAR_SIZE))
        }
        Box(modifier = Modifier.weight(1f, fill = false).then(bubbleModifier)) {
            content()
        }
        // 拉黑期间被拒收: AI 气泡旁一个红色圆形感叹号
        if (!isUser && LocalContactRejected.current) {
            // 微信式: 红底小圆 + 细竖线 + 小圆点, 紧贴气泡
            Canvas(
                modifier = Modifier
                    .offset(x = (-6).dp)
                    .size(15.dp)
            ) {
                val w = size.width
                drawCircle(color = Color(0xFFFA5151))
                drawLine(
                    color = Color.White,
                    start = Offset(w / 2f, w * 0.26f),
                    end = Offset(w / 2f, w * 0.56f),
                    strokeWidth = w * 0.082f,
                    cap = StrokeCap.Round,
                )
                drawCircle(color = Color.White, radius = w * 0.05f, center = Offset(w / 2f, w * 0.71f))
            }
        }
        if (isUser) {
            if (showAvatar) ChatMessageSideAvatar(isUser = true, model = model, assistant = assistant)
            else Spacer(modifier = Modifier.size(BUBBLE_AVATAR_SIZE))
        }
    }
}

/** 当前消息是否在拉黑期间被拒收 (由 ChatList 按消息提供) */
val LocalContactRejected = androidx.compose.runtime.compositionLocalOf { false }

/** 当前块前面是否已有可见内容 (思考/语音条/正文/媒体), 用于在气泡之间补间距 */
private fun List<MessagePartBlock>.hasVisibleBlockBefore(index: Int): Boolean {
    if (index <= 0) return false
    return take(index).any { b ->
        when (b) {
            is MessagePartBlock.ThinkingBlock -> b.steps.isNotEmpty()
            is MessagePartBlock.TtsBlock -> true
            is MessagePartBlock.ContentBlock -> b.part.isRenderedContentPart() &&
                ((b.part as? UIMessagePart.Text)?.text?.isNotBlank() ?: true)
        }
    }
}

/** MessageContentBlock 实际会画东西的 part 类型 (其余类型如 Quote 在那里直接跳过) */
private fun UIMessagePart.isRenderedContentPart(): Boolean = when (this) {
    is UIMessagePart.Text,
    is UIMessagePart.Image,
    is UIMessagePart.Video,
    is UIMessagePart.Audio,
    is UIMessagePart.VoiceMessage,
    is UIMessagePart.Document -> true
    else -> false
}

/** 无头像内容 (思考链/工具/图片/文件等) 在头像一侧的缩进, 与气泡边缘对齐 */
private fun avatarSideIndent(isUser: Boolean): Modifier =
    if (isUser) Modifier.padding(end = BUBBLE_AVATAR_SLOT) else Modifier.padding(start = BUBBLE_AVATAR_SLOT)

/** 语音条内的小播放三角 / 暂停双竖条 (实心, 约 12dp) */
@Composable
private fun VoiceGlyph(isPlaying: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(12.dp)) {
        if (isPlaying) {
            val barW = size.width * 0.28f
            val top = size.height * 0.12f
            val h = size.height * 0.76f
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.14f, top),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 3f, barW / 3f),
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.86f - barW, top),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 3f, barW / 3f),
            )
        } else {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width * 0.18f, size.height * 0.08f)
                lineTo(size.width * 0.92f, size.height * 0.5f)
                lineTo(size.width * 0.18f, size.height * 0.92f)
                close()
            }
            drawPath(path = path, color = color)
        }
    }
}

/** 语音条波形: 细竖条 (3dp 宽 / 3dp 间距, 高 6~18dp), 按 seed 确定性生成, 条数随时长 6~10 根 */
@Composable
private fun VoiceWave(seed: String, durationSec: Int, color: Color, modifier: Modifier = Modifier) {
    val barCount = (5 + durationSec / 2).coerceIn(6, 10)
    val heights = remember(seed, barCount) {
        val rnd = java.util.Random(seed.hashCode().toLong())
        List(barCount) { 6f + rnd.nextFloat() * 12f }
    }
    val barW = 3.dp
    val gap = 3.dp
    Canvas(
        modifier = modifier
            .width(barW * barCount + gap * (barCount - 1))
            .height(18.dp)
    ) {
        val wPx = barW.toPx()
        val gPx = gap.toPx()
        heights.forEachIndexed { i, hDp ->
            val h = hDp.dp.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (wPx + gPx), (size.height - h) / 2f),
                size = Size(wPx, h),
                cornerRadius = CornerRadius(wPx / 2f, wPx / 2f),
            )
        }
    }
}

/** 气泡内文字颜色: 用户气泡跟随用户字体颜色设置, 否则跟随聊天文字颜色 / 当前内容色 */
@Composable
private fun bubbleTextColor(isUser: Boolean): Color {
    val displaySettings = LocalDisplaySettings.current
    val userColor = if (isUser) displaySettings.userMessageFontColor?.let { it.toComposeColor() } else null
    if (userColor != null) return userColor
    val styleColor = LocalTextStyle.current.color
    return if (styleColor != Color.Unspecified) styleColor else LocalContentColor.current
}

/** 液体玻璃模糊半径: 比磨砂轻很多, 背景纹理仍可辨 */
internal val LIQUID_GLASS_BLUR = 6.dp

/**
 * 液体玻璃边缘: 去掉描边, 只留顶部一抹极淡柔光 (画在内容之下, 不影响文字颜色)
 */
@Composable
internal fun Modifier.liquidGlassEdge(shape: androidx.compose.ui.graphics.Shape): Modifier {
    val dark = me.rerere.rikkahub.ui.theme.LocalDarkMode.current
    val glow = Color.White.copy(alpha = if (dark) 0.04f else 0.16f)
    return this.drawBehind {
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to glow, 0.4f to Color.Transparent,
            )
        )
    }
}

@Composable
internal fun AudioPlayerBubble(
    url: String,
    bubbleAlpha: Float = 1f,
    isUser: Boolean = false,
) {
    val context = LocalContext.current
    val displaySettings = LocalDisplaySettings.current
    var isPlaying by remember { mutableStateOf(false) }
    var isPrepared by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var currentMs by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    // 异步读音频时长: 宽度按时长自适应, 短语音是短条 (定稿 v4)
    LaunchedEffect(url) {
        if (durationMs > 0) return@LaunchedEffect
        runCatching {
            val retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(context, android.net.Uri.parse(url))
            val d = retriever.extractMetadata(
                android.media.MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L
            retriever.release()
            if (d > 0) durationMs = d.toInt()
        }
    }

    fun toggle() {
        errorMsg = null
        if (isPlaying) {
            mediaPlayer?.pause()
            isPlaying = false
            return
        }
        if (mediaPlayer != null && isPrepared) {
            mediaPlayer?.start()
            isPlaying = true
            return
        }
        mediaPlayer?.release()
        mediaPlayer = null
        val mp = MediaPlayer()
        try {
            mp.setDataSource(context, android.net.Uri.parse(url))
            mp.prepare()
            durationMs = mp.duration
            mp.setOnCompletionListener {
                isPlaying = false
                currentMs = 0
            }
            mp.start()
            isPlaying = true
            isPrepared = true
            mediaPlayer = mp
        } catch (e: Exception) {
            mp.release()
            errorMsg = "播放失败，点一下重试"
        }
    }

    // 波形: 按 url 确定性生成, 短语音短条长语音封顶
    val waveformBars = remember(url) {
        val rnd = java.util.Random(url.hashCode().toLong())
        List(48) { 0.15f + rnd.nextFloat() * 0.85f }
    }
    val progress = if (durationMs > 0) currentMs.toFloat() / durationMs else 0f
    val barWidth = (128 + (durationMs / 1000) * 6).dp.coerceIn(150.dp, 260.dp)
    val playedColor = MaterialTheme.colorScheme.primary
    val idleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)

    DisposableEffect(Unit) {
        onDispose {
            mediaPlayer?.release()
            mediaPlayer = null
        }
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            mediaPlayer?.let {
                if (it.isPlaying) currentMs = it.currentPosition
            }
            kotlinx.coroutines.delay(50)
        }
    }

    // 定稿预览: 与文字气泡同款形状 + 小尾巴 + 颜色; AI 侧 ▶ / 波形 / 秒数, 用户侧镜像
    val voiceTextColor = bubbleTextColor(isUser)
    val displaySec = if (isPlaying || currentMs > 0) {
        ((durationMs - currentMs) / 1000).coerceAtLeast(0)
    } else {
        durationMs / 1000
    }
    Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
        BubbleSurface(
            imagePath = if (isUser) displaySettings.userBubbleImagePath else displaySettings.assistantBubbleImagePath,
            cornerRadius = displaySettings.bubbleCornerRadius.dp,
            color = if (isUser) displaySettings.userBubbleColor?.let { it.toComposeColor() }
                ?: MaterialTheme.colorScheme.secondaryContainer
            else displaySettings.assistantBubbleColor?.let { it.toComposeColor() }
                ?: MaterialTheme.colorScheme.surfaceContainerHigh,
            overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
            bubbleAlpha = bubbleAlpha,
            tailOnLeft = !isUser,
            onClick = { toggle() },
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val secondsText: @Composable () -> Unit = {
                    Text(
                        text = "${displaySec}\"",
                        fontSize = 13.sp,
                        color = voiceTextColor.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                }
                if (isUser) {
                    secondsText()
                    VoiceWave(seed = url, durationSec = durationMs / 1000, color = voiceTextColor.copy(alpha = 0.8f))
                    VoiceGlyph(isPlaying = isPlaying, color = voiceTextColor)
                } else {
                    VoiceGlyph(isPlaying = isPlaying, color = voiceTextColor)
                    VoiceWave(seed = url, durationSec = durationMs / 1000, color = voiceTextColor.copy(alpha = 0.8f))
                    secondsText()
                }
            }
        }
        if (errorMsg != null) {
            Text(
                text = errorMsg ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                fontSize = 10.sp,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

/**
 * 细线播放/暂停图标: 细描边圆圈 + 圆角三角/双竖条, 圆润纤细
 */
@Composable
private fun VoicePlayIcon(isPlaying: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.4.dp.toPx()
        drawCircle(
            color,
            radius = (size.minDimension - stroke) / 2f,
            style = Stroke(width = stroke)
        )
        if (!isPlaying) {
            // 圆角三角 (顶点用贝塞尔圆化), 细描边
            val a = androidx.compose.ui.geometry.Offset(size.width * 0.40f, size.height * 0.30f)
            val b = androidx.compose.ui.geometry.Offset(size.width * 0.40f, size.height * 0.70f)
            val c = androidx.compose.ui.geometry.Offset(size.width * 0.76f, size.height * 0.50f)
            fun dir(from: androidx.compose.ui.geometry.Offset, to: androidx.compose.ui.geometry.Offset): androidx.compose.ui.geometry.Offset {
                val dx = to.x - from.x; val dy = to.y - from.y
                val len = kotlin.math.sqrt(dx * dx + dy * dy)
                return androidx.compose.ui.geometry.Offset(dx / len, dy / len)
            }
            val ab = dir(a, b); val bc = dir(b, c); val ca = dir(c, a)
            val r = size.minDimension * 0.09f
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(a.x + ab.x * r, a.y + ab.y * r)
                lineTo(b.x - ab.x * r, b.y - ab.y * r)
                quadraticBezierTo(b.x, b.y, b.x + bc.x * r, b.y + bc.y * r)
                lineTo(c.x - bc.x * r, c.y - bc.y * r)
                quadraticBezierTo(c.x, c.y, c.x + ca.x * r, c.y + ca.y * r)
                lineTo(a.x - ca.x * r, a.y - ca.y * r)
                quadraticBezierTo(a.x, a.y, a.x + ab.x * r, a.y + ab.y * r)
                close()
            }
            drawPath(
                path, color,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        } else {
            drawLine(
                color,
                start = androidx.compose.ui.geometry.Offset(size.width * 0.44f, size.height * 0.36f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.44f, size.height * 0.64f),
                strokeWidth = stroke, cap = StrokeCap.Round
            )
            drawLine(
                color,
                start = androidx.compose.ui.geometry.Offset(size.width * 0.58f, size.height * 0.36f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.58f, size.height * 0.64f),
                strokeWidth = stroke, cap = StrokeCap.Round
            )
        }
    }
}

/**
 * TTS 语音条 (text_to_speech 工具): v4 定稿独立消息样式,
 * 外壳与 AI 气泡完全同款 (宽度/圆角/毛玻璃/背景图/颜色/透明度全部跟随气泡设置),
 * 唯一独立的是播放键圆圈颜色 (voicePlayButtonColor, 默认思考链爱心玫瑰粉),
 * 播放走系统 TTS 引擎, 波形按文本确定性生成.
 * 气泡正下方紧贴翻译小字: 内容为粤语/英文时自动翻译成普通话 (样式与消息 meta line 一致).
 */
@Composable
private fun TtsMessageBubble(
    text: String,
    bubbleAlpha: Float = 1f,
    maxBubbleWidth: Dp,
    model: Model? = null,
    assistant: Assistant? = null,
    modifier: Modifier = Modifier,
) {
    val displaySettings = LocalDisplaySettings.current
    val ttsState = LocalTTSState.current
    val playbackState by ttsState.playbackState.collectAsState()
    val isSpeaking by ttsState.isSpeaking.collectAsState()
    val currentTag by ttsState.currentTag.collectAsState()
    val ttsError by ttsState.error.collectAsState()

    // 身份标记: 只有"正在播的是本条"时播放键才是暂停键.
    // 修复: 共享播放队列在播任何内容时, 点语音条会误触发 pause() 导致"一点就停".
    val myTag = remember(text) { "tts_${text.hashCode()}" }
    val isMine = currentTag == myTag
    val playing = isMine && isSpeaking && playbackState.status == PlaybackStatus.Playing
    val buffering = isMine && isSpeaking && playbackState.status == PlaybackStatus.Buffering
    val pausedMine = isMine && playbackState.status == PlaybackStatus.Paused

    // 时长估算: TTS 中文约 4 字/秒, 限 2~180 秒
    val estimatedSec = (text.length / 4).coerceIn(2, 180)
    val progress = if (playing && playbackState.durationMs > 0) {
        (playbackState.positionMs.toFloat() / playbackState.durationMs).coerceIn(0f, 1f)
    } else 0f
    val displaySec = if (playing && playbackState.durationMs > 0) {
        ((playbackState.durationMs - playbackState.positionMs) / 1000).toInt().coerceAtLeast(0)
    } else {
        estimatedSec
    }

    val waveformBars = remember(text) {
        val rnd = java.util.Random(text.hashCode().toLong())
        List(48) { 0.15f + rnd.nextFloat() * 0.85f }
    }
    // 播放键圆圈 + 已播放波形: 自定义色优先, 默认与思考链爱心同色系玫瑰粉
    val playColor = displaySettings.voicePlayButtonColor?.let { it.toComposeColor() }
        ?: Color(0xFFD3A9A3)
    val idleColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)

    // ---- 翻译行: 剥掉 (breath)/<#0.3#> 等合成标记后, 粤语/英文语音条自动翻译 ----
    val fontSizeRatio = displaySettings.fontSizeRatio
    val settingsStore = koinInject<SettingsStore>()
    val chatService = koinInject<ChatService>()
    val cleanTtsText = remember(text) { text.stripTtsMarkup() }
    val shouldTranslate = remember(cleanTtsText) { cleanTtsText.needsTranslation() }
    var ttsTranslation by remember(cleanTtsText) { mutableStateOf("") }
    var ttsFailed by remember(cleanTtsText) { mutableStateOf(false) }
    var ttsRetryKey by remember(cleanTtsText) { mutableIntStateOf(0) }
    LaunchedEffect(cleanTtsText, shouldTranslate, ttsRetryKey) {
        if (!shouldTranslate) return@LaunchedEffect
        TtsTranslationCache.get(cleanTtsText)?.let {
            ttsTranslation = it
            ttsFailed = false
            return@LaunchedEffect
        }
        ttsFailed = false
        try {
            val settings = settingsStore.settingsFlow.first()
            var last = ""
            withContext(Dispatchers.IO) {
                chatService.translateTextFlow(
                    settings = settings,
                    sourceText = cleanTtsText,
                    targetLanguage = java.util.Locale.CHINESE,
                ).collect { result ->
                    last = result
                    ttsTranslation = result
                }
            }
            if (last.isNotBlank()) {
                TtsTranslationCache.put(cleanTtsText, last)
            } else {
                // 流正常结束但没产出译文: 大概率被翻译模型/内容审核拒绝
                ttsTranslation = ""
                ttsFailed = true
            }
        } catch (e: Exception) {
            android.util.Log.w("TtsMessageBubble", "语音条翻译失败", e)
            ttsTranslation = ""
            ttsFailed = true
        }
    }

    Column(modifier = modifier.widthIn(max = maxBubbleWidth + BUBBLE_AVATAR_SLOT)) {
        // 定稿预览: 与文字气泡同款形状 + 小尾巴 + 颜色, 里面是 ▶ / 波形 / 秒数 (AI 侧顺序)
        val voiceTextColor = bubbleTextColor(isUser = false)
        BubbleAvatarRow(isUser = false, model = model, assistant = assistant) {
            BubbleSurface(
                imagePath = displaySettings.assistantBubbleImagePath,
                cornerRadius = displaySettings.bubbleCornerRadius.dp,
                color = displaySettings.assistantBubbleColor?.let { it.toComposeColor() }
                    ?: MaterialTheme.colorScheme.surfaceContainerHigh,
                overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
                bubbleAlpha = bubbleAlpha,
                tailOnLeft = true,
                onClick = {
                    when {
                        // 只有"正在播本条"才是暂停键; 别人的内容在播时点本条 = 重新播本条
                        playing -> ttsState.pause()
                        pausedMine -> ttsState.resume()
                        else -> ttsState.speak(text, emotion = null, tag = myTag)
                    }
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (buffering) {
                        CircularProgressIndicator(
                            color = voiceTextColor,
                            strokeWidth = 1.5.dp,
                            modifier = Modifier.size(12.dp),
                        )
                    } else {
                        VoiceGlyph(isPlaying = playing, color = voiceTextColor)
                    }
                    VoiceWave(
                        seed = text,
                        durationSec = estimatedSec,
                        color = voiceTextColor.copy(alpha = 0.8f),
                    )
                    Text(
                        text = "${displaySec}\"",
                        fontSize = 13.sp,
                        color = voiceTextColor.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                }
            }
        }

        // 播放失败: 合成请求失败时显示可点按的重试, 不再"闪一下就没了"
        if (isMine && !isSpeaking && ttsError != null) {
            Text(
                text = "播放失败 · 点按重试",
                fontSize = 9.sp * fontSizeRatio,
                lineHeight = 14.sp * fontSizeRatio,
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(start = BUBBLE_AVATAR_SLOT + 4.dp, top = 2.dp)
                    .clickable { ttsState.speak(text, tag = myTag) },
            )
        }

        // 翻译小字: 紧贴语音条气泡正下方, 字号/粗细/颜色与「称呼 · 时间」meta line 完全一致,
        // 宽度不超过语音条气泡, 超宽自动换行
        if (shouldTranslate && ttsFailed) {
            // 翻译失败: 显示可点按的重试行 (整行可点)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(start = BUBBLE_AVATAR_SLOT)
                    .clickable { ttsRetryKey++ }
                    .padding(start = 4.dp, top = 2.dp),
            ) {
                Text(
                    text = "翻译失败",
                    fontSize = 9.sp * fontSizeRatio,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = HugeIcons.Refresh03,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(10.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "点按重试",
                            fontSize = 9.sp * fontSizeRatio,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        } else if (shouldTranslate && ttsTranslation.isNotBlank()) {
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            color = playColor,
                            fontSize = 8.sp * fontSizeRatio,
                            fontWeight = FontWeight.Medium,
                        )
                    ) { append("译 ") }
                    append(ttsTranslation)
                },
                fontSize = 9.sp * fontSizeRatio,
                lineHeight = 14.sp * fontSizeRatio,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .padding(start = BUBBLE_AVATAR_SLOT + 4.dp, top = 2.dp)
                    .widthIn(max = maxBubbleWidth),
            )
        }
    }
}

/** 语音条翻译缓存: 清洗后原文 -> 译文, 避免 LazyList 滚动回收后重复翻译 */
private object TtsTranslationCache {
    private val map = java.util.concurrent.ConcurrentHashMap<String, String>()
    private const val MAX = 64

    fun get(key: String): String? = map[key]

    fun put(key: String, value: String) {
        if (key.isBlank() || value.isBlank()) return
        if (map.size >= MAX) map.clear()
        map[key] = value
    }
}

@Composable
internal fun VoiceMessageBubble(
    voiceMessage: UIMessagePart.VoiceMessage,
    isUser: Boolean,
    bubbleAlpha: Float = 1f,
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    // 气泡外壳与普通消息气泡完全同款: 用户/助手气泡色 + 毛玻璃 + 背景图 + 圆角 + 透明度全跟随设置
    val displaySettings = LocalDisplaySettings.current
    // 用户气泡内内容色: 跟随显示设置里的用户字体颜色 (未设置时用主题默认)
    val userContentColor = if (isUser) displaySettings.userMessageFontColor?.let { it.toComposeColor() }
        ?: MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.primary
 
    val durationSec = (voiceMessage.duration / 1000).coerceAtLeast(1)
 
    DisposableEffect(voiceMessage.url) {
        onDispose {
            mediaPlayer?.release()
            mediaPlayer = null
        }
    }
 
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            mediaPlayer?.let {
                if (!it.isPlaying) {
                    isPlaying = false
                }
            }
            kotlinx.coroutines.delay(50)
        }
    }
 
    // 定稿预览: 与文字气泡同款形状 + 小尾巴 + 颜色;
    // AI 侧顺序 ▶ / 波形 / 秒数, 用户侧镜像为 秒数 / 波形 / ▶
    val voiceTextColor = bubbleTextColor(isUser)
    BubbleSurface(
        imagePath = if (isUser) displaySettings.userBubbleImagePath else displaySettings.assistantBubbleImagePath,
        cornerRadius = displaySettings.bubbleCornerRadius.dp,
        color = if (isUser) displaySettings.userBubbleColor?.let { it.toComposeColor() }
        ?: MaterialTheme.colorScheme.secondaryContainer
        else displaySettings.assistantBubbleColor?.let { it.toComposeColor() }
        ?: MaterialTheme.colorScheme.surfaceContainerHigh,
        overlayEnabled = displaySettings.bubbleImageOverlayEnabled,
        bubbleAlpha = bubbleAlpha,
        tailOnLeft = !isUser,
        onClick = {
            if (isPlaying) {
                mediaPlayer?.let {
                    it.stop()
                    it.reset()
                }
                isPlaying = false
            } else {
                try {
                    val mp = MediaPlayer()
                    mp.setDataSource(voiceMessage.url)
                    mp.prepare()
                    mp.setOnCompletionListener {
                        isPlaying = false
                    }
                    mp.start()
                    isPlaying = true
                    mediaPlayer?.release()
                    mediaPlayer = mp
                } catch (e: Exception) {
                    // File might not exist
                }
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val secondsText: @Composable () -> Unit = {
                Text(
                    text = "${durationSec}\"",
                    fontSize = 13.sp,
                    color = voiceTextColor.copy(alpha = 0.85f),
                    maxLines = 1,
                )
            }
            if (isUser) {
                secondsText()
                VoiceWave(
                    seed = voiceMessage.url,
                    durationSec = durationSec.toInt(),
                    color = voiceTextColor.copy(alpha = 0.8f),
                )
                VoiceGlyph(isPlaying = isPlaying, color = voiceTextColor)
            } else {
                VoiceGlyph(isPlaying = isPlaying, color = voiceTextColor)
                VoiceWave(
                    seed = voiceMessage.url,
                    durationSec = durationSec.toInt(),
                    color = voiceTextColor.copy(alpha = 0.8f),
                )
                secondsText()
            }
        }
    }
}
 

// 撤回状态小字: 与思考链标题同字号同颜色 (跟随主题 / 自定义思考链颜色)
@Composable
private fun RecallStatusLine(text: String) {
    val displaySettings = LocalDisplaySettings.current
    Text(
        text = text,
        fontSize = 12.sp * displaySettings.fontSizeRatio,
        color = displaySettings.thinkingTextColor?.let { it.toComposeColor() }
            ?: MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = avatarSideIndent(false).padding(vertical = 4.dp),
    )
}

// 引用条: 被引用的那句已被撤回时, 文字换成「引用内容已撤回」(样式不变)
@Composable
private fun recalledQuoteText(quote: UIMessagePart.Quote): String {
    val state = quote.quotedMessageId?.let { LocalRecallMap.current[it] } ?: return quote.quotedText
    val segs = quote.quotedText.splitIntoBubbleSegments().filter { it.isNotBlank() }
    return if (state.whole || (segs.isNotEmpty() && segs.all { state.covers(it) })) RECALLED_QUOTE_TEXT
    else quote.quotedText
}

/**
 * 气泡正文: 通话记录 ("[通话记录] 已拒绝" / "[通话记录] 通话时长 03:12") 显示为 细线电话图标 + 文字,
 * 其余照常渲染 Markdown.
 */
@Composable
private fun MarkdownOrCallRecord(
    raw: String,
    content: String,
    onClickCitation: (String) -> Unit,
) {
    val record = remember(raw) { VoiceCallRecord.parse(raw) }
    val sleep = remember(raw) { me.rerere.rikkahub.ui.pages.sleep.SleepRecord.parse(raw) }
    if (record != null) {
        CallRecordLabel(text = record)
    } else if (sleep != null) {
        me.rerere.rikkahub.ui.pages.sleep.SleepRecordBubble(body = sleep)
    } else {
        MarkdownBlock(
            content = content,
            onClickCitation = onClickCitation,
        )
    }
}

// 整段只是一个 html / svg 代码块时 (写完的, 或还在写的), 不再套聊天气泡,
// 直接显示「他做的小页面」卡片 (卡片自己有边框, 套气泡会框中框)
private fun String.isPreviewOnlyCodeBlock(): Boolean {
    val t = trim()
    if (t.length < 4 || !t.startsWith("```")) return false
    val lang = t.substring(3).substringBefore('\n').trim().lowercase()
    if (lang != "html" && lang != "svg") return false
    val parts = t.split("```")
    return when (parts.size) {
        2 -> true
        3 -> t.endsWith("```")
        else -> false
    }
}
