/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.components.ai

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import me.rerere.rikkahub.ui.components.ui.toComposeColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.sticker.StickerCategory
import me.rerere.rikkahub.data.sticker.StickerItem
import me.rerere.rikkahub.data.sticker.StickerLibraryRepository
import me.rerere.rikkahub.ui.hooks.ChatInputState
import org.koin.compose.koinInject

private val StickerPinkDefault = Color(0xFFE8A1B2)

/** 跟随「我的消息气泡」颜色, 没设就是原来的粉 */
private val StickerPink: Color
    @androidx.compose.runtime.Composable get() =
        me.rerere.rikkahub.ui.context.LocalDisplaySettings.current.userBubbleColor
            ?.toComposeColor()?.copy(alpha = 1f)
            ?: StickerPinkDefault

/** 输入框里的笑脸按钮图标 (自绘, 不依赖图标库) */
@Composable
internal fun SmileIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 21.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.085f
        drawCircle(color = tint, radius = w / 2 - sw / 2, style = Stroke(width = sw))
        drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.36f, w * 0.40f))
        drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.64f, w * 0.40f))
        drawArc(
            color = tint,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(w * 0.30f, w * 0.34f),
            size = Size(w * 0.40f, w * 0.34f),
            style = Stroke(width = sw, cap = StrokeCap.Round),
        )
    }
}

/** 输入框待发送内容里是否已有表情包 */
internal fun ChatInputState.stickerPart(): UIMessagePart.Image? =
    messageContent.filterIsInstance<UIMessagePart.Image>()
        .firstOrNull { StickerLibraryRepository.isStickerFileUrl(it.url) }

/** 选中表情包: 放进输入框 (一次只带一张, 再选就替换) */
internal fun ChatInputState.putSticker(item: StickerItem) {
    messageContent = messageContent.filterNot {
        it is UIMessagePart.Image && StickerLibraryRepository.isStickerFileUrl(it.url)
    } + UIMessagePart.Image(url = item.imageUrl)
}

/**
 * 表情包面板: 顶替键盘位置, 显示在输入框下方.
 * 轻点 = 放进输入框 (和文字一起发); 长按 = 马上单发.
 * 分类: 宝宝的 / 共用 / Daddy的(只看, 不能发, 但可以添加)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StickerPanel(
    partnerTitle: String,
    onPick: (StickerItem) -> Unit,
    onSendNow: (StickerItem) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val repo: StickerLibraryRepository = koinInject()
    val all by repo.itemsFlow.collectAsState(initial = emptyList())
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val category = when (tab) {
        0 -> StickerCategory.BABY
        1 -> StickerCategory.SHARED
        else -> StickerCategory.HIS
    }
    val items = remember(all, category) {
        all.filter { it.category == category }.sortedBy { it.createdAt }
    }
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            adding = true
            scope.launch {
                runCatching { repo.add(category = category, imageUri = uri, autoRecognize = true) }
                    .onSuccess {
                        onToast(if (it.label.isBlank()) "已添加 (没认出含义, 可以去管理页补一下)" else "已添加「${it.label}」")
                    }
                    .onFailure { onToast("添加失败: ${it.message ?: "未知错误"}") }
                adding = false
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth().height(268.dp)) {
        // 分类: 下划线式, 简约
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("宝宝的", "共用", "${partnerTitle}的").forEachIndexed { i, name ->
                val on = tab == i
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { tab = i }
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = name,
                            fontSize = 14.sp,
                            color = if (on) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                        )
                        if (i == 2) {
                            Text(
                                text = " 只看",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .width(if (on) 22.dp else 0.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(StickerPink)
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(items, key = { it.id }) { item ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .combinedClickable(
                            onClick = {
                                if (category == StickerCategory.HIS) onToast("${partnerTitle}的表情包只能看")
                                else onPick(item)
                            },
                            onLongClick = {
                                if (category == StickerCategory.HIS) {
                                    onToast("${partnerTitle}的表情包只能看")
                                } else {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onSendNow(item)
                                }
                            },
                        )
                        .padding(vertical = 6.dp),
                ) {
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = item.label,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(58.dp),
                    )
                    Text(
                        text = item.label.ifBlank { "未命名" },
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                    )
                }
            }
            // 添加
            item(key = "__add") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !adding) { picker.launch("image/*") }
                        .padding(vertical = 6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(14.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (adding) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = StickerPink)
                        } else {
                            Text("+", fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                        }
                    }
                    Text(
                        text = if (adding) "识别中" else "添加",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }

        if (items.isNotEmpty() && category != StickerCategory.HIS) {
            Text(
                text = "轻点放进输入框 · 长按直接发",
                fontSize = 10.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp, bottom = 4.dp),
            )
        }
    }
}
