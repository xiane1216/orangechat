/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.message
 
import me.rerere.rikkahub.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import com.composables.icons.lucide.Heart
import com.composables.icons.lucide.Lucide
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.replaceRegexes
import me.rerere.rikkahub.ui.components.richtext.MarkdownBlock
import me.rerere.rikkahub.ui.components.ui.ChainOfThoughtScope
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import kotlin.time.Clock
import kotlin.time.Duration
 
enum class ReasoningCardState(val expanded: Boolean) {
    Collapsed(false),
    Preview(true),
    Expanded(true),
}
 
@Stable
private class ReasoningState(
    val scrollState: ScrollState,
    initialDuration: Duration,
) {
    var expandState by mutableStateOf(ReasoningCardState.Collapsed)
    var duration by mutableStateOf(initialDuration)
 
    fun onExpandedChange(nextExpanded: Boolean, loading: Boolean) {
        expandState = if (loading) {
            if (nextExpanded) ReasoningCardState.Expanded else ReasoningCardState.Preview
        } else {
            if (nextExpanded) ReasoningCardState.Expanded else ReasoningCardState.Collapsed
        }
    }
}
 
@Composable
private fun rememberReasoningState(reasoning: UIMessagePart.Reasoning): Pair<ReasoningState, Boolean> {
    val displaySettings = LocalDisplaySettings.current
    val loading = reasoning.finishedAt == null
    val scrollState = rememberScrollState()
 
    val state = remember(reasoning.createdAt) {
        ReasoningState(
            scrollState = scrollState,
            initialDuration = reasoning.finishedAt?.let { it - reasoning.createdAt }
                ?: (Clock.System.now() - reasoning.createdAt)
        )
    }
 
    // 思考中默认显示滚动小框 (Preview), 点标题才展开全文; 思考结束收回「已深度思考 · N秒」标题。
    // 原来自动预览被「显示思考内容」开关卡着 (关掉时只剩标题), 而手动展开再收起走的是
    // onExpandedChange -> Preview, 不看开关, 所以只有「先展开再收起」才出现小框。现在预览不再受该开关限制。
    LaunchedEffect(reasoning.reasoning, loading) {
        if (loading) {
            if (!state.expandState.expanded) state.expandState = ReasoningCardState.Preview
        } else if (state.expandState.expanded) {
            // 流里偶尔夹一帧不带思考的增量, 会把 finishedAt 先记上、下一帧又续上;
            // 稍等一下再收, 续上时本协程被取消, 小框不会闪一下收起又弹出
            delay(300)
            state.expandState = when {
                // 自动出来的预览: 思考完就收回标题
                state.expandState == ReasoningCardState.Preview -> ReasoningCardState.Collapsed
                // 她自己点开的全文: 按「自动折叠思考」设置
                displaySettings.autoCloseThinking -> ReasoningCardState.Collapsed
                else -> ReasoningCardState.Expanded
            }
        }
    }

    // 预览小框一直滚到最新一行: 跟着内容高度 (maxValue) 走, 而不是在文本变化那一刻取旧的 maxValue
    LaunchedEffect(loading, state.expandState) {
        if (loading && state.expandState == ReasoningCardState.Preview) {
            snapshotFlow { scrollState.maxValue }.collectLatest { max ->
                if (scrollState.value < max) scrollState.animateScrollTo(max)
            }
        }
    }
 
    LaunchedEffect(loading) {
        if (loading) {
            while (isActive) {
                state.duration = (reasoning.finishedAt ?: Clock.System.now()) - reasoning.createdAt
                delay(50)
            }
        }
    }
 
    return state to loading
}
 
@Composable
private fun ReasoningContent(
    reasoning: UIMessagePart.Reasoning,
    assistant: Assistant?,
    expandState: ReasoningCardState,
    scrollState: ScrollState,
    fadeHeight: Float,
    loading: Boolean,
    thinkingColor: Color? = null,
) {
    val isPreview = expandState == ReasoningCardState.Preview
    val displaySettings = LocalDisplaySettings.current
    // 思考全文样式: 11.5sp 灰、行距宽松, 跟随思考链字号比例
    val contentFontSize = 11.5.sp * displaySettings.thinkingFontSizeRatio
    val thinkingStyle = MaterialTheme.typography.bodySmall.copy(
        fontSize = contentFontSize,
        lineHeight = contentFontSize * 1.8f,
    ).let { style ->
        if (thinkingColor != null) style.copy(color = thinkingColor) else style
    }
 
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .let { contentModifier ->
                if (isPreview) {
                    contentModifier
                        .graphicsLayer { alpha = 0.99f }
                        .drawWithCache {
                            // 小框变矮后渐隐不超过高度的 1/4, 中间一行保持清晰
                            val fade = minOf(fadeHeight, size.height * 0.25f)
                            val brush = Brush.verticalGradient(
                                startY = 0f,
                                endY = size.height,
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    (fade / size.height) to Color.Black,
                                    (1 - fade / size.height) to Color.Black,
                                    1.0f to Color.Transparent
                                )
                            )
                            onDrawWithContent {
                                drawContent()
                                drawRect(
                                    brush = brush,
                                    size = Size(size.width, size.height),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        }
                        // 小框约 3 行高 (行高 = 字号 x 1.8)
                        .heightIn(max = with(LocalDensity.current) { (contentFontSize * 1.8f * 3).toDp() } + 2.dp)
                        .verticalScroll(scrollState)
                } else {
                    contentModifier
                }
            }
    ) {
        SelectionContainer {
            // 渲染性能关键路径: 流式期间 (loading) 每个 chunk 都会触发重组,
            // MarkdownBlock 会对全文重新做 markdown 解析+排版, 文本越长开销越大,
            // 表现为"思考链吐字特别慢" (3 秒的内容渲染成几十秒).
            // 流式期间用纯 Text 直接显示 (零解析开销), 结束后再切换成 Markdown 渲染.
            if (loading) {
                Text(
                    text = reasoning.reasoning.replaceRegexes(
                        assistant = assistant,
                        scope = AssistantAffectScope.ASSISTANT,
                        visual = true,
                    ),
                    style = thinkingStyle,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                MarkdownBlock(
                    content = reasoning.reasoning.replaceRegexes(
                        assistant = assistant,
                        scope = AssistantAffectScope.ASSISTANT,
                        visual = true,
                    ),
                    style = thinkingStyle,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
 
@Composable
fun ChainOfThoughtScope.ChatMessageReasoningStep(
    reasoning: UIMessagePart.Reasoning,
    model: Model?,
    assistant: Assistant?,
    fadeHeight: Float = 64f,
    collapsedAdaptiveWidth: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    // 本条消息的工具调用数: > 0 时标题末尾追加「 · N个动作」
    toolCount: Int = 0,
    // 点标题展开/收起时同步通知工具列表 (与思考内容共用同一个展开开关)
    onToolsExpandedChange: ((Boolean) -> Unit)? = null,
    // 合并标题用: 标题前缀 (已深度思考 / 又想了想 / 再想想)
    titlePrefix: String = stringResource(R.string.rely_thought_deep),
    // 整块是否还在进行 (覆盖这一段自己的 loading, 只影响标题和爱心); null = 用自己的
    groupLoading: Boolean? = null,
    // 同块其余思考的耗时, 加进标题秒数
    extraDuration: Duration = Duration.ZERO,
    showSeconds: Boolean = true,
    // 标题末尾额外后缀 (撤回: 「 · 撤回了N条」), 只在思考结束后显示
    extraSuffix: String = "",
) {
    val (state, loading) = rememberReasoningState(reasoning)
    val live = groupLoading ?: loading
    // 思考链字体颜色: 自定义设置优先, null 时头部用主题灰, 玫瑰粉仅作为心形兜底色
    val customThinkingColor = LocalDisplaySettings.current.thinkingTextColor?.let { it.toComposeColor() }
    val headerColor = customThinkingColor ?: MaterialTheme.colorScheme.onSurfaceVariant
    // 爱心颜色: 专属设置 > 思考链字体颜色 > 默认裸粉
    val heartColor = LocalDisplaySettings.current.thinkingHeartColor?.let { it.toComposeColor() }
        ?: customThinkingColor
        ?: Color(0xFFD3A9A3)
    // 头部字号跟随全局字号比例
    val headerFontSize = 12.sp * LocalDisplaySettings.current.fontSizeRatio

    // 收起动画期间内容框还在画: 用收起前最后的形态 (预览小框 / 全文), 不然 Collapsed 会把全文撑开再收
    val lastShownState = remember { arrayOf(ReasoningCardState.Preview) }
    if (state.expandState != ReasoningCardState.Collapsed) lastShownState[0] = state.expandState
    val contentState = lastShownState[0]
    // 预览小框宽度跟 AI 气泡差不多 (约 70% 屏宽), 不再占满整行
    val previewMaxWidth = (LocalConfiguration.current.screenWidthDp * 0.7f).dp

    ControlledChainOfThoughtStep(
        expanded = state.expandState == ReasoningCardState.Expanded,
        onExpandedChange = {
            state.onExpandedChange(it, loading)
            onToolsExpandedChange?.invoke(it)
        },
        icon = {
            // Lucide 描边爱心 (镂空字形); 心跳动画隔离在 ThinkingHeartIcon 内部,
            // 只有心形图标自己参与动画, 不会带动思考链行/消息列表重组
            ThinkingHeartIcon(
                loading = live,
                tint = heartColor,
                // 和「已深度思考」字一样大
                modifier = Modifier.size(with(androidx.compose.ui.platform.LocalDensity.current) { headerFontSize.toDp() }),
            )
        },
        label = {
            val actionsSuffix = if (toolCount > 0) " · " + stringResource(R.string.rely_actions_count, toolCount) else ""
            Text(
                text = if (live) {
                    stringResource(R.string.rely_thinking_now) + actionsSuffix
                } else {
                    val seconds = (state.duration + extraDuration).inWholeSeconds
                    (if (showSeconds && seconds > 0) "$titlePrefix · " + stringResource(R.string.rely_seconds, seconds) else titlePrefix) + actionsSuffix + extraSuffix
                },
                fontSize = headerFontSize,
                color = headerColor,
            )
        },
        collapsedAdaptiveWidth = collapsedAdaptiveWidth,
        onLongClick = onLongClick,
        contentVisible = state.expandState != ReasoningCardState.Collapsed,
        contentMaxWidth = if (contentState == ReasoningCardState.Preview) previewMaxWidth else Dp.Unspecified,
        // 思考结束小框收回标题时高度平滑收起, 列表不跳
        animateContentVisibility = true,
        content = {
            ReasoningContent(
                reasoning = reasoning,
                assistant = assistant,
                expandState = contentState,
                scrollState = state.scrollState,
                fadeHeight = fadeHeight,
                loading = loading,
                thinkingColor = customThinkingColor,
            )
        },
    )
}

// 思考步骤心形图标: 心跳缩放动画被隔离在这个最小 composable 里,
// 动画值只在 graphicsLayer (绘制阶段) 读取, 不会向上扩散引起思考链行/消息列表重组;
// 非生成中不创建无限动画, 避免历史消息的心形一直空转消耗帧
@Composable
private fun ThinkingHeartIcon(
    loading: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (!loading) {
        Icon(
            imageVector = Lucide.Heart,
            contentDescription = null,
            modifier = modifier,
            tint = tint,
        )
        return
    }
    // 生成中: 心形心跳缩放动画
    val heartTransition = rememberInfiniteTransition(label = "thinkingHeart")
    val heartScale by heartTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "thinkingHeartScale",
    )
    Icon(
        imageVector = Lucide.Heart,
        contentDescription = null,
        modifier = modifier.graphicsLayer {
            scaleX = heartScale
            scaleY = heartScale
        },
        tint = tint,
    )
}

/**
 * 有工具调用但没有思考链时的小标题: 只写「N个动作」, 字号/颜色与思考链标题一致 (不加粗不加深),
 * 点一下展开/收起工具列表.
 */
@Composable
fun ToolActionsHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val displaySettings = LocalDisplaySettings.current
    val headerColor = displaySettings.thinkingTextColor?.let { it.toComposeColor() }
        ?: MaterialTheme.colorScheme.onSurfaceVariant
    val headerFontSize = 12.sp * displaySettings.fontSizeRatio
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onToggle() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.rely_actions_count, count),
            fontSize = headerFontSize,
            color = headerColor,
        )
        Icon(
            imageVector = if (expanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
