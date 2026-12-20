/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Avatar
import me.rerere.rikkahub.ui.components.ui.Greeting
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 在一起起始日默认值 */
private val DefaultTogetherDate: LocalDate = LocalDate.of(2026, 6, 22)
private const val DefaultBirthdayMonth = 12
private const val DefaultBirthdayDay = 27
private const val MaxFieldLength = 40

/** 资料页强调色（演示稿 --ac）：天数数字 */
val wxProfileAccent: Color
    @Composable get() = if (LocalDarkMode.current) Color(0xFFE8899B) else Color(0xFFD9667C)

/** 没选封面时的粉色渐变（深 / 浅） */
@Composable
fun profileCoverBrush(): Brush = if (LocalDarkMode.current) {
    Brush.linearGradient(listOf(Color(0xFF3A2B2E), Color(0xFF1D1718)))
} else {
    Brush.linearGradient(listOf(Color(0xFFF6DDE2), Color(0xFFFBEFF1)))
}

fun DisplaySetting.togetherStartDate(): LocalDate =
    anniversaryStartDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: DefaultTogetherDate

fun DisplaySetting.togetherDays(today: LocalDate = LocalDate.now()): Long =
    ChronoUnit.DAYS.between(togetherStartDate(), today).coerceAtLeast(0L)

/** 生日 MM-DD（阳历生日，与纪念日设置共用；未设置时默认 12-27） */
fun DisplaySetting.birthdayText(): String {
    val m = if (anniversarySolarBirthdayMonth in 1..12) anniversarySolarBirthdayMonth else DefaultBirthdayMonth
    val d = if (anniversarySolarBirthdayDay in 1..31) anniversarySolarBirthdayDay else DefaultBirthdayDay
    return "%02d-%02d".format(m, d)
}

/** 解析 MM-DD / M-D / M月D日，失败返回 null */
private fun parseMonthDay(input: String): Pair<Int, Int>? {
    val nums = Regex("\\d+").findAll(input).map { it.value.toInt() }.toList()
    if (nums.size != 2) return null
    val (m, d) = nums
    if (m !in 1..12 || d !in 1..31) return null
    return m to d
}

/** 解析 yyyy-MM-dd（也接受 / 和 . 分隔），失败返回 null */
private fun parseDate(input: String): LocalDate? {
    val nums = Regex("\\d+").findAll(input).map { it.value.toInt() }.toList()
    if (nums.size != 3) return null
    return runCatching { LocalDate.of(nums[0], nums[1], nums[2]) }.getOrNull()
}

private enum class ProfileField { NICKNAME, SIGNATURE, RELY_ID, BIRTHDAY, REGION, PAT_SUFFIX, TOGETHER }

/**
 * 我的资料页（演示稿 我页收纳 · 资料页）：封面（点击从相册换图，存 App 私有目录）、头像、昵称、签名、
 * 「和 他 在一起 N 天」，下面 昵称 / 个性签名 / Rely ID / 生日 / 地区 / 拍一拍 可编辑。
 */
@Composable
fun MyProfilePage() {
    val vm: MainVM = koinViewModel()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val filesManager: FilesManager = koinInject()
    val display = settings.displaySetting
    val defaultName = stringResource(R.string.rely_default_user_name)
    val userName = display.userNickname.ifBlank { defaultName }
    val assistant = settings.getCurrentAssistant()
    val partnerName = assistant.contactRemark.trim().ifBlank { assistant.name.trim() }.ifBlank { "Daddy" }
    val notSet = stringResource(R.string.rely_not_set)

    var editing by remember { mutableStateOf<ProfileField?>(null) }

    fun updateDisplay(block: (DisplaySetting) -> DisplaySetting) {
        val current = vm.settings.value
        vm.updateSettings(current.copy(displaySetting = block(current.displaySetting)))
    }

    // 封面 / 头像：从相册选图，复制到 App 私有目录（不走网络）
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            filesManager.createChatFilesByContents(listOf(it)).firstOrNull()?.let { localUri ->
                updateDisplay { d -> d.copy(userCoverPath = localUri.toString()) }
            }
        }
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let {
            filesManager.createChatFilesByContents(listOf(it)).firstOrNull()?.let { localUri ->
                updateDisplay { d -> d.copy(userAvatar = Avatar.Image(localUri.toString())) }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            item("top") {
                // 封面 110dp；头像 56dp 压在封面下沿（上移 26dp），名字贴着头像底部
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(profileCoverBrush())
                            .clickable { coverPicker.launch("image/*") }
                    ) {
                        if (display.userCoverPath.isNotBlank()) {
                            AsyncImage(
                                model = display.userCoverPath,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.padding(start = 26.dp, end = 26.dp, top = 84.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        SquareAvatar(
                            avatar = display.userAvatar,
                            name = userName,
                            size = 56.dp,
                            corner = 10.dp,
                            modifier = Modifier
                                .border(2.dp, WxColors.pageBackground, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { avatarPicker.launch("image/*") },
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = userName,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            color = WxColors.t1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
            }
            item("sig") {
                Box(modifier = Modifier.padding(start = 26.dp, end = 26.dp, top = 6.dp, bottom = 12.dp)) {
                    if (display.userSignature.isNotBlank()) {
                        Text(
                            text = display.userSignature,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = WxColors.t2,
                        )
                    } else {
                        Greeting(style = WxType.greeting.copy(color = WxColors.t2))
                    }
                }
            }
            item("days") {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .fillMaxWidth()
                        .wxCard(WxColors.card, WxColors.cardBorder, corner = 20.dp)
                        .clickable { editing = ProfileField.TOGETHER }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.rely_together_prefix, partnerName),
                        fontSize = 12.sp,
                        color = WxColors.t2,
                    )
                    Text(
                        text = display.togetherDays().toString(),
                        fontSize = 20.sp,
                        color = wxProfileAccent,
                        modifier = Modifier.padding(horizontal = 5.dp),
                    )
                    Text(
                        text = stringResource(R.string.rely_together_suffix),
                        fontSize = 12.sp,
                        color = WxColors.t2,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = display.togetherStartDate().toString(),
                        fontSize = 11.sp,
                        color = WxColors.t3,
                    )
                }
            }
            item("fields") {
                WxCardGroup(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                    item(
                        onClick = { editing = ProfileField.NICKNAME },
                        headlineContent = { Text(stringResource(R.string.rely_profile_nickname)) },
                        trailingContent = { WxValueChevron(display.userNickname.ifBlank { notSet }) },
                    )
                    item(
                        onClick = { editing = ProfileField.SIGNATURE },
                        headlineContent = { Text(stringResource(R.string.rely_profile_signature)) },
                        trailingContent = { WxValueChevron(display.userSignature.ifBlank { notSet }) },
                    )
                    item(
                        onClick = { editing = ProfileField.RELY_ID },
                        headlineContent = { Text("Rely ID") },
                        trailingContent = { WxValueChevron(display.userRelyId.ifBlank { notSet }) },
                    )
                    item(
                        onClick = { editing = ProfileField.BIRTHDAY },
                        headlineContent = { Text(stringResource(R.string.rely_profile_birthday)) },
                        trailingContent = { WxValueChevron(display.birthdayText()) },
                    )
                    item(
                        onClick = { editing = ProfileField.REGION },
                        headlineContent = { Text(stringResource(R.string.rely_profile_region)) },
                        trailingContent = { WxValueChevron(display.userRegion.ifBlank { notSet }) },
                    )
                    item(
                        onClick = { editing = ProfileField.PAT_SUFFIX },
                        headlineContent = { Text(stringResource(R.string.rely_profile_pat)) },
                        trailingContent = { WxValueChevron(display.userPatSuffix.ifBlank { notSet }) },
                    )
                }
            }
            item("note") {
                Text(
                    text = stringResource(R.string.rely_profile_cover_hint),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = WxColors.t3,
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 12.dp),
                )
            }
            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }

    editing?.let { field ->
        val initial = when (field) {
            ProfileField.NICKNAME -> display.userNickname
            ProfileField.SIGNATURE -> display.userSignature
            ProfileField.RELY_ID -> display.userRelyId
            ProfileField.BIRTHDAY -> display.birthdayText()
            ProfileField.REGION -> display.userRegion
            ProfileField.PAT_SUFFIX -> display.userPatSuffix
            ProfileField.TOGETHER -> display.togetherStartDate().toString()
        }
        val title = when (field) {
            ProfileField.NICKNAME -> stringResource(R.string.rely_profile_nickname)
            ProfileField.SIGNATURE -> stringResource(R.string.rely_profile_signature)
            ProfileField.RELY_ID -> "Rely ID"
            ProfileField.BIRTHDAY -> stringResource(R.string.rely_profile_birthday)
            ProfileField.REGION -> stringResource(R.string.rely_profile_region)
            ProfileField.PAT_SUFFIX -> stringResource(R.string.rely_profile_pat)
            ProfileField.TOGETHER -> stringResource(R.string.rely_profile_together_date)
        }
        val hint = when (field) {
            ProfileField.BIRTHDAY -> "12-27"
            ProfileField.TOGETHER -> "2026-06-22"
            ProfileField.PAT_SUFFIX -> stringResource(R.string.rely_profile_pat_hint)
            else -> ""
        }
        var value by remember(field) { mutableStateOf(initial) }
        var error by remember(field) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it.take(MaxFieldLength)
                        error = false
                    },
                    singleLine = true,
                    isError = error,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { if (hint.isNotEmpty()) Text(hint) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val v = value.trim()
                    when (field) {
                        ProfileField.NICKNAME -> updateDisplay { it.copy(userNickname = v) }
                        ProfileField.SIGNATURE -> updateDisplay { it.copy(userSignature = v) }
                        ProfileField.RELY_ID -> updateDisplay { it.copy(userRelyId = v) }
                        ProfileField.REGION -> updateDisplay { it.copy(userRegion = v) }
                        ProfileField.PAT_SUFFIX -> updateDisplay { it.copy(userPatSuffix = v) }
                        ProfileField.BIRTHDAY -> {
                            val md = parseMonthDay(v)
                            if (md == null) {
                                error = true
                                return@TextButton
                            }
                            updateDisplay {
                                it.copy(anniversarySolarBirthdayMonth = md.first, anniversarySolarBirthdayDay = md.second)
                            }
                        }
                        ProfileField.TOGETHER -> {
                            val date = parseDate(v)
                            if (date == null) {
                                error = true
                                return@TextButton
                            }
                            updateDisplay { it.copy(anniversaryStartDate = date.toString()) }
                        }
                    }
                    editing = null
                }) { Text(stringResource(R.string.chat_page_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) {
                    Text(stringResource(R.string.chat_page_cancel))
                }
            },
        )
    }
}
