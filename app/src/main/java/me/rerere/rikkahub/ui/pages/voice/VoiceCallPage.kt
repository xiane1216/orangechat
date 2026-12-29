/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.service.VoiceCallService
import me.rerere.rikkahub.ui.components.ui.permission.PermissionRecordAudio
import me.rerere.rikkahub.ui.components.ui.permission.rememberPermissionState
import me.rerere.rikkahub.ui.context.LocalDisplaySettings
import org.koin.compose.koinInject
import kotlin.math.PI
import kotlin.math.sin
import kotlin.uuid.Uuid

private const val TAG = "VoiceCallPage"

/**
 * 语音通话页面
 *
 * 布局 (自上而下):
 * - 背景: TA 的头像放大 + 模糊 (API 31+), 上面一层浅/深色蒙层; 没头像时深色渐变
 * - 左上角最小化按钮 (回到聊天, 通话继续, App 内显示通话小窗)
 * - 头像 64dp + 两圈随说话音量变亮的细环, 名字细体, 状态胶囊 · 计时
 * - 字幕: 无气泡无竖线, 名字小灰字 + 正文; TA 靠左衬线体, 她靠右细体
 * - 底部磨砂按键栏: 静音 / 翻译 / 扬声器 / 挂断
 *
 * 性能: uiState 按用途拆成几路 distinctUntilChanged 的小流, 各自只在相关字段变化时重组;
 * 音量/动画只在 Canvas、graphicsLayer 的绘制阶段读取, 不会每 50ms 整页重组.
 *
 * @param onBack 最小化/返回 (通话继续); 挂断时先停服务再调用
 */
@Composable
fun VoiceCallPage(
    conversationId: Uuid,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var boundService by remember { mutableStateOf<VoiceCallService?>(null) }
    val partnerTitle = LocalDisplaySettings.current.partnerTitle
    val settingsStore: SettingsStore = koinInject()
    var showTitleEdit by remember { mutableStateOf(false) }
    var titleDraft by remember { mutableStateOf(partnerTitle) }
    val scope = rememberCoroutineScope()
    val colors = rememberCallColors()

    val asrPermission = rememberPermissionState(PermissionRecordAudio)

    val connection = remember {
        object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                boundService = (binder as? VoiceCallService.LocalBinder)?.getService()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                boundService = null
            }
        }
    }

    DisposableEffect(conversationId) {
        if (VoiceCallService.activeConversationId.value != conversationId.toString()) {
            if (asrPermission.allRequiredPermissionsGranted) {
                VoiceCallService.start(context, conversationId.toString())
            }
        }
        val intent = Intent(context, VoiceCallService::class.java)
        context.bindService(intent, connection, Context.BIND_AUTO_CREATE)

        onDispose {
            try {
                context.unbindService(connection)
            } catch (e: Exception) {
                Log.e(TAG, "unbindService 失败", e)
            }
        }
    }

    LaunchedEffect(asrPermission.allRequiredPermissionsGranted) {
        if (asrPermission.allRequiredPermissionsGranted &&
            VoiceCallService.activeConversationId.value == null
        ) {
            VoiceCallService.start(context, conversationId.toString())
        }
    }

    LaunchedEffect(Unit) {
        if (!asrPermission.allRequiredPermissionsGranted) {
            asrPermission.requestPermissions()
        }
    }

    // 不直接 collect 整个 uiState (振幅每 50ms 变一次会导致整页重组),
    // 只拿到 StateFlow, 由各区块按需取自己关心的字段
    val fallbackFlow = remember { MutableStateFlow(VoiceCallUiState()) }
    val stateFlow: StateFlow<VoiceCallUiState> = boundService?.uiState ?: fallbackFlow
    val anim = rememberCallAnimState(stateFlow)

    // 返回 = 最小化 (通话继续, 由 RouteActivity 显示小窗)
    BackHandler {
        onBack()
    }

    // 头像选择 (点头像更换): 复制完成后再刷新版本号, 让各处头像重新读取
    var avatarVersion by remember { mutableIntStateOf(0) }
    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    context.voiceCallAvatarFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }.onFailure { Log.e(TAG, "保存通话头像失败", it) }
            avatarVersion++
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 背景: 放大模糊的头像 + 蒙层
        CallBackground(avatarVersion = avatarVersion, colors = colors)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 顶部: 最小化按钮 (左上角)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, top = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(colors.glassBtn)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CallIcons.ChevronDown,
                        contentDescription = "最小化",
                        tint = colors.ink,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            // 头像 + 细环 (环画在头像框外, 不占布局)
            Spacer(modifier = Modifier.height(4.dp))
            HeadAvatar(
                anim = anim,
                colors = colors,
                avatarVersion = avatarVersion,
                onClick = {
                    avatarPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
            )

            // 名字 (对TA称呼, 点击修改) — 极细体 + 字间距
            Text(
                text = partnerTitle,
                color = colors.ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraLight,
                letterSpacing = 3.4.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 12.dp, start = 24.dp, end = 24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        titleDraft = partnerTitle
                        showTitleEdit = true
                    },
            )

            // 状态胶囊 · 计时
            StatusRow(
                stateFlow = stateFlow,
                anim = anim,
                colors = colors,
                modifier = Modifier.padding(top = 8.dp),
            )

            // 字幕: 弹性占据中间空间, 内容在区域内滚动, 不挤压底部按键
            Transcript(
                stateFlow = stateFlow,
                colors = colors,
                onReplay = { text -> boundService?.replayText(text) },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )

            // 底部按键栏
            CallDock(
                stateFlow = stateFlow,
                colors = colors,
                enabled = boundService != null,
                onToggleMute = { boundService?.toggleMute() },
                onToggleTranslation = { boundService?.toggleTranslation() },
                onToggleSpeaker = { boundService?.toggleSpeaker() },
                onHangUp = {
                    VoiceCallService.stop(context)
                    onBack()
                },
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 16.dp),
            )
        }

        // 对TA称呼编辑
        if (showTitleEdit) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showTitleEdit = false },
                title = { Text("修改称呼") },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { titleDraft = it },
                        singleLine = true,
                        label = { Text("对TA的称呼") },
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        val v = titleDraft.trim().ifEmpty { "Daddy" }
                        scope.launch { settingsStore.update { it.copy(displaySetting = it.displaySetting.copy(partnerTitle = v)) } }
                        showTitleEdit = false
                    }) { Text("保存") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showTitleEdit = false }) { Text("取消") }
                },
            )
        }
    }
}

/**
 * 背景: 头像放大 1.25 倍 + 模糊 + 蒙层.
 * Modifier.blur 只在 API 31+ 生效, 低版本不模糊, 改用更重的蒙层压住.
 */
@Composable
private fun CallBackground(avatarVersion: Int, colors: CallColors) {
    val context = LocalContext.current
    val file = remember { context.voiceCallAvatarFile }
    val stamp = remember(avatarVersion) { if (file.exists()) file.lastModified() else 0L }
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(modifier = Modifier.fillMaxSize()) {
        if (stamp > 0L) {
            val request = remember(stamp) {
                ImageRequest.Builder(context)
                    .data(file)
                    .memoryCacheKey("${file.absolutePath}#$stamp")
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.25f
                        scaleY = 1.25f
                    }
                    .blur(38.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CallAvatarFallbackBrush)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (canBlur || stamp == 0L) colors.veilTint else colors.veilTintNoBlur)
        )
    }
}

/**
 * 顶部头像: 64dp, 外面两圈缓慢扩散的细环, 环的亮度随 TA 说话音量增强.
 * 呼吸只用 graphicsLayer 缩放, 不改变布局尺寸.
 */
@Composable
private fun HeadAvatar(
    anim: CallAnimState,
    colors: CallColors,
    avatarVersion: Int,
    onClick: () -> Unit,
) {
    val ringColor = colors.accent
    Box(
        modifier = Modifier.size(64.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 细环: 画在 64dp 框外 (Canvas 不裁剪), 不占布局
        Canvas(modifier = Modifier.size(64.dp)) {
            val level = anim.level.floatValue
            val t = anim.time.floatValue
            val c = Offset(size.width / 2f, size.height / 2f)
            val base = 33.dp.toPx()
            val spread = 12.dp.toPx() + level * 14.dp.toPx()
            val stroke = Stroke(width = 1.2.dp.toPx())
            for (k in 0 until 2) {
                val p = ((t / 2.2f) + k / 2f) % 1f
                val alpha = ((1f - p) * (0.1f + level * 0.55f)).coerceIn(0f, 1f)
                drawCircle(
                    color = ringColor.copy(alpha = alpha),
                    radius = base + p * spread,
                    center = c,
                    style = stroke,
                )
            }
        }
        CallAvatarImage(
            size = 64.dp,
            version = avatarVersion,
            modifier = Modifier
                .graphicsLayer {
                    // 轻微呼吸 + 说话时略微放大
                    val t = anim.time.floatValue
                    val s = 1f + 0.012f * sin(t * 2f * PI.toFloat() / 3.2f) + anim.level.floatValue * 0.025f
                    scaleX = s
                    scaleY = s
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
        )
    }
}

/** 状态胶囊需要的字段 */
@Immutable
private data class StatusInfo(
    val status: VoiceCallStatus,
    val toolCallInfo: String?,
    val errorMessage: String?,
    val callStartTime: Long,
)

@Composable
private fun StatusRow(
    stateFlow: StateFlow<VoiceCallUiState>,
    anim: CallAnimState,
    colors: CallColors,
    modifier: Modifier = Modifier,
) {
    val info by remember(stateFlow) {
        stateFlow
            .map { StatusInfo(it.status, it.toolCallInfo, it.errorMessage, it.callStartTime) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = StatusInfo(VoiceCallStatus.Idle, null, null, 0L))

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.glassBtn)
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (info.status) {
                VoiceCallStatus.Listening -> {
                    BreathingDot(anim = anim, color = colors.accent)
                    StatusText("在听你说", colors)
                }

                VoiceCallStatus.Processing -> {
                    LoadingStatusText("思考中", colors)
                }

                VoiceCallStatus.Working -> {
                    SmallSpinner(anim = anim, color = colors.accent, track = colors.faint)
                    LoadingStatusText(
                        shortToolText(info.toolCallInfo) ?: "调用工具中",
                        colors,
                    )
                }

                VoiceCallStatus.Speaking -> {
                    CallWaveform(
                        anim = anim,
                        color = colors.accent,
                        bars = 4,
                        modifier = Modifier.size(width = 22.dp, height = 12.dp),
                    )
                    StatusText("正在说话", colors)
                }

                VoiceCallStatus.Error -> {
                    StatusText(
                        info.errorMessage?.takeIf { it.isNotBlank() }?.let {
                            if (it.length > 16) it.take(16) + "…" else it
                        } ?: "出错了",
                        colors,
                    )
                }

                VoiceCallStatus.Idle -> {
                    LoadingStatusText("连接中", colors)
                }
            }
        }
        Text(text = "·", color = colors.faint, fontSize = 13.sp)
        CallTimerText(
            startTime = info.callStartTime,
            color = colors.sub,
            fontSize = 13.sp,
        )
    }
}

/** "正在使用工具：xxx..." → "xxx" (胶囊里放不下长句) */
private fun shortToolText(info: String?): String? {
    if (info.isNullOrBlank()) return null
    val t = info.removePrefix("正在使用工具：").removeSuffix("...").trim()
    if (t.isEmpty()) return null
    return if (t.length > 14) t.take(14) + "…" else t
}

@Composable
private fun StatusText(text: String, colors: CallColors) {
    Text(
        text = text,
        color = colors.ink,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 带 "..." 循环的状态文字 (只有这一小块按 350ms 重组) */
@Composable
private fun LoadingStatusText(text: String, colors: CallColors) {
    var dots by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(350)
            dots = (dots + 1) % 4
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusText(text, colors)
        // 点占固定宽度, 文字不左右跳
        Box(modifier = Modifier.width(14.dp)) {
            Text(
                text = ".".repeat(dots),
                color = colors.ink,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

/** 在听: 呼吸小圆点 */
@Composable
private fun BreathingDot(anim: CallAnimState, color: Color) {
    Canvas(modifier = Modifier.size(6.dp)) {
        val t = anim.time.floatValue
        // 1.6s 一个周期: 透明度 1 → 0.3, 大小 1 → 0.7
        val phase = (1f - kotlin.math.cos(t * 2f * PI.toFloat() / 1.6f)) / 2f
        val alpha = 1f - 0.7f * phase
        val scale = 1f - 0.3f * phase
        drawCircle(
            color = color.copy(alpha = alpha),
            radius = size.minDimension / 2f * scale,
        )
    }
}

/** 工具调用中: 小转圈 */
@Composable
private fun SmallSpinner(anim: CallAnimState, color: Color, track: Color) {
    Canvas(modifier = Modifier.size(11.dp)) {
        val strokePx = 1.4.dp.toPx()
        val inset = strokePx / 2f
        val arcSize = androidx.compose.ui.geometry.Size(size.width - strokePx, size.height - strokePx)
        val topLeft = Offset(inset, inset)
        drawArc(
            color = track,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx),
        )
        val angle = (anim.time.floatValue / 0.9f % 1f) * 360f
        drawArc(
            color = color,
            startAngle = angle - 90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx),
        )
    }
}

/** 字幕区需要的字段 */
@Immutable
private data class TranscriptInfo(
    val history: List<SubtitleEntry>,
    val liveUser: String,
    val liveAssistant: String,
    val liveTranslation: String,
    val translationEnabled: Boolean,
)

/** 字幕里的一条 (历史或实时) */
@Immutable
private data class TranscriptLine(
    val key: Any,
    val isAssistant: Boolean,
    val text: String,
    val translation: String,
    val isLive: Boolean,
)

private fun VoiceCallUiState.toTranscriptInfo(): TranscriptInfo {
    val liveUser = if (status == VoiceCallStatus.Listening) userTranscript else ""
    val assistantLive = status == VoiceCallStatus.Speaking ||
        status == VoiceCallStatus.Processing ||
        status == VoiceCallStatus.Working
    return TranscriptInfo(
        history = subtitleHistory,
        liveUser = liveUser.takeIf { it.isNotBlank() } ?: "",
        liveAssistant = if (assistantLive) assistantText.takeIf { it.isNotBlank() } ?: "" else "",
        liveTranslation = if (assistantLive) assistantTranslation else "",
        translationEnabled = translationEnabled,
    )
}

/**
 * 字幕: 无气泡、无竖线.
 * 每条 = 名字小灰字 + 正文. TA 靠左 (衬线体, 译文在下), 她靠右 (细体).
 * 旧条目淡一些, 最新一条全亮. 实时转写/实时回复作为最后一条显示.
 */
@Composable
private fun Transcript(
    stateFlow: StateFlow<VoiceCallUiState>,
    colors: CallColors,
    onReplay: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val info by remember(stateFlow) {
        stateFlow.map { it.toTranscriptInfo() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = TranscriptInfo(emptyList(), "", "", "", true)
    )
    val partnerTitle = LocalDisplaySettings.current.partnerTitle

    val lines = remember(info) {
        buildList {
            info.history.forEach { entry ->
                add(
                    TranscriptLine(
                        key = entry.id,
                        isAssistant = entry.isAssistant,
                        text = entry.text,
                        translation = entry.translation,
                        isLive = false,
                    )
                )
            }
            if (info.liveUser.isNotBlank()) {
                add(TranscriptLine("live_user", false, info.liveUser, "", true))
            }
            if (info.liveAssistant.isNotBlank()) {
                add(TranscriptLine("live_assistant", true, info.liveAssistant, info.liveTranslation, true))
            }
        }
    }

    val listState = rememberLazyListState()
    // 新条目或实时文字变长时平滑滚到底部
    val last = lines.lastOrNull()
    LaunchedEffect(lines.size, last?.key, last?.text?.length, last?.translation?.length) {
        if (lines.isNotEmpty()) {
            runCatching { listState.scrollToBottomSmooth() }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            // 上下边缘渐隐 (类似 CSS mask)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fadeTop = 22.dp.toPx() / size.height
                val fadeBottom = 10.dp.toPx() / size.height
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        fadeTop.coerceIn(0f, 0.5f) to Color.Black,
                        (1f - fadeBottom).coerceIn(0.5f, 1f) to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
        contentPadding = PaddingValues(horizontal = 26.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(
            count = lines.size,
            key = { lines[it].key },
        ) { index ->
            val line = lines[index]
            TranscriptItem(
                line = line,
                name = if (line.isAssistant) partnerTitle else "宝宝",
                showTranslation = info.translationEnabled,
                isOld = index < lines.lastIndex,
                colors = colors,
                onReplay = onReplay,
            )
        }
    }
}

/** 滚到底部: 最后一条不在可见范围就先滚到它, 再把它的底边对齐到可视区底部 */
private suspend fun LazyListState.scrollToBottomSmooth() {
    val total = layoutInfo.totalItemsCount
    if (total == 0) return
    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
    if (lastVisible == null || lastVisible.index < total - 1) {
        animateScrollToItem(total - 1)
    }
    val info = layoutInfo
    val item = info.visibleItemsInfo.lastOrNull() ?: return
    if (item.index != info.totalItemsCount - 1) return
    val overflow = (item.offset + item.size) - (info.viewportEndOffset - info.afterContentPadding)
    if (overflow > 0) {
        animateScrollBy(overflow.toFloat())
    }
}

@Composable
private fun TranscriptItem(
    line: TranscriptLine,
    name: String,
    showTranslation: Boolean,
    isOld: Boolean,
    colors: CallColors,
    onReplay: (String) -> Unit,
) {
    val itemAlpha by animateFloatAsState(
        targetValue = if (isOld) 0.72f else 1f,
        animationSpec = tween(durationMillis = 600),
        label = "transcript_alpha",
    )
    val align = if (line.isAssistant) Alignment.Start else Alignment.End
    val textAlign = if (line.isAssistant) TextAlign.Start else TextAlign.End

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = itemAlpha },
        horizontalAlignment = align,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(0.82f),
            horizontalAlignment = align,
        ) {
            // 名字: 两边同一种淡灰, 与正文颜色区分
            Text(
                text = name,
                color = colors.faint,
                fontSize = 10.5.sp,
                letterSpacing = 0.6.sp,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(3.dp))
            if (line.isAssistant) {
                Text(
                    text = line.text,
                    color = colors.ink,
                    fontSize = 14.5.sp,
                    lineHeight = 23.sp,
                    fontFamily = FontFamily.Serif,
                    letterSpacing = 0.3.sp,
                    textAlign = textAlign,
                )
                if (showTranslation && line.translation.isNotBlank()) {
                    Text(
                        text = line.translation,
                        color = colors.sub,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        fontFamily = FontFamily.Serif,
                        letterSpacing = 0.25.sp,
                        textAlign = textAlign,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                // 重播语音 (小而不显眼, 只给已完成的回复)
                if (!line.isLive) {
                    Text(
                        text = "重播",
                        color = colors.faint,
                        fontSize = 10.5.sp,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onReplay(line.text) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            } else {
                Text(
                    text = line.text,
                    color = colors.ink,
                    fontSize = 14.5.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Light,
                    textAlign = textAlign,
                )
            }
        }
    }
}

/** 底部按键栏需要的字段 */
@Immutable
private data class DockInfo(
    val isMuted: Boolean,
    val translationEnabled: Boolean,
    val speakerOn: Boolean,
)

@Composable
private fun CallDock(
    stateFlow: StateFlow<VoiceCallUiState>,
    colors: CallColors,
    enabled: Boolean,
    onToggleMute: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onHangUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val info by remember(stateFlow) {
        stateFlow.map { DockInfo(it.isMuted, it.translationEnabled, it.speakerOn) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = DockInfo(false, true, true))

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(colors.glass)
            .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.Top,
    ) {
        DockButton(
            icon = if (info.isMuted) CallIcons.MicOff else CallIcons.Mic,
            label = "静音",
            on = info.isMuted,
            colors = colors,
            enabled = enabled,
            onClick = onToggleMute,
        )
        DockButton(
            icon = CallIcons.Languages,
            label = "翻译",
            on = info.translationEnabled,
            colors = colors,
            enabled = enabled,
            onClick = onToggleTranslation,
        )
        DockButton(
            icon = CallIcons.Volume,
            label = "扬声器",
            on = info.speakerOn,
            colors = colors,
            enabled = enabled,
            onClick = onToggleSpeaker,
        )
        // 挂断: 随时可点 (服务未连上也能停)
        DockButton(
            icon = CallIcons.PhoneFilled,
            label = "挂断",
            on = false,
            colors = colors,
            enabled = true,
            background = colors.hang,
            tint = Color.White,
            iconRotation = 135f,
            onClick = onHangUp,
        )
    }
}

@Composable
private fun DockButton(
    icon: ImageVector,
    label: String,
    on: Boolean,
    colors: CallColors,
    enabled: Boolean,
    onClick: () -> Unit,
    background: Color? = null,
    tint: Color? = null,
    iconRotation: Float = 0f,
    size: Dp = 46.dp,
) {
    val bg = background ?: if (on) colors.btnOn else colors.glassBtn
    val fg = tint ?: if (on) colors.btnOnInk else colors.btnInk
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.graphicsLayer { alpha = if (enabled) 1f else 0.5f },
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bg)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(iconRotation),
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            color = colors.ink,
            fontSize = 10.5.sp,
        )
    }
}
