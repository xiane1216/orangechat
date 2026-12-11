/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Avatar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 设置项图标的柔和配色 */
object SoftTint {
    val Pink = Color(0xFFE8A3B4)
    val Blue = Color(0xFF9FB4D8)
    val Green = Color(0xFFA7C7A2)
    val Gold = Color(0xFFD8B98F)
    val Purple = Color(0xFFB8A6D9)
    val Grey = Color(0xFFBDBDBD)
    val Teal = Color(0xFF8FCFC8)
    val Coral = Color(0xFFE9A48C)
}

/** 圆角方块底 + 着色图标（底色为同色低透明度，深浅色模式下都柔和） */
@Composable
fun TintedIcon(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    boxSize: Dp = 34.dp,
    iconSize: Dp = 19.dp,
) {
    Box(
        modifier = modifier
            .size(boxSize)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 圆角方形头像（图片按方形裁切，不做圆形裁剪） */
@Composable
fun SquareAvatar(
    avatar: Avatar,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    corner: Dp = 11.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        when (avatar) {
            is Avatar.Image -> {
                AsyncImage(
                    model = avatar.url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            is Avatar.Emoji -> {
                Text(
                    text = avatar.content,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
            }

            is Avatar.Dummy -> {
                Text(
                    text = name.trim().firstOrNull()?.toString()?.uppercase() ?: "A",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** 联系人显示名：备注名优先，其次助手名 */
@Composable
fun Assistant.contactDisplayName(): String {
    val base = name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
    return contactRemark.ifBlank { base }
}

/** 微信式时间：今天 HH:mm，昨天，今年 M月d日，更早 yyyy/M/d */
fun formatChatTime(instant: Instant): String {
    val zone = ZoneId.systemDefault()
    val dateTime = instant.atZone(zone)
    val date = dateTime.toLocalDate()
    val today = LocalDate.now(zone)
    return when {
        date == today -> dateTime.format(DateTimeFormatter.ofPattern("HH:mm"))
        date == today.minusDays(1) -> "昨天"
        date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日"
        else -> "${date.year}/${date.monthValue}/${date.dayOfMonth}"
    }
}
