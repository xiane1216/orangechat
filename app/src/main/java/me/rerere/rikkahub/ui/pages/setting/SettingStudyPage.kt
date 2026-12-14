/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.study.StudyDayMark
import me.rerere.rikkahub.data.study.StudyManager
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.ui.context.LocalNavController
import me.rerere.rikkahub.ui.pages.main.WxColors
import me.rerere.rikkahub.ui.pages.main.WxSubTopBar
import me.rerere.rikkahub.ui.theme.LocalDarkMode
import me.rerere.rikkahub.utils.navigateToChatPage
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

/** 陪伴 › 学习：考试倒计时 + 三格统计 + 今天的计划和打卡 + 本周 + 各科进度。数据在 StudyManager（本地文件） */
@Composable
fun SettingStudyPage(vm: SettingVM = koinInject()) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val chatService = koinInject<ChatService>()
    val conversationRepo = koinInject<ConversationRepository>()
    val appScope = koinInject<AppScope>()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val data by StudyManager.data.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val dark = LocalDarkMode.current
    val ink = if (dark) Color(0xFFE8E8E8) else Color(0xFF222222)
    val onInk = if (dark) Color(0xFF111111) else Color.White
    val owedColor = if (dark) Color(0xFFC77B7B) else Color(0xFFCC6666)
    val track = if (dark) Color(0xFF262626) else Color(0xFFF0F0F0)

    val day = StudyManager.day(data, today)
    val partnerName = settings.getCurrentAssistant().name.trim().ifEmpty { "他" }

    var showPick by remember { mutableStateOf(false) }
    var showExamEdit by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    /** 打卡照片发进与他最近的聊天，并记一次今天的打卡，然后打开聊天 */
    fun sendPhoto(uri: Uri) {
        if (sending) return
        sending = true
        val assistantId = settings.getCurrentAssistant().id
        appScope.launch {
            try {
                val cid = conversationRepo.getRecentConversations(assistantId, limit = 1)
                    .firstOrNull()?.id ?: Uuid.random()
                StudyManager.addCheckin()
                chatService.sendMessage(
                    conversationId = cid,
                    content = listOf(UIMessagePart.Image(uri.toString())),
                    answer = true,
                )
                Toast.makeText(context, "已发给$partnerName", Toast.LENGTH_SHORT).show()
                navigateToChatPage(navController, chatId = cid)
            } catch (e: Exception) {
                Toast.makeText(context, "发送失败：${e.message ?: "未知错误"}", Toast.LENGTH_SHORT).show()
            } finally {
                sending = false
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile
        cameraFile = null
        if (ok && f != null && f.exists() && f.length() > 0L) {
            sendPhoto(f.toUri())
        } else {
            f?.delete()
        }
    }

    fun launchCamera() {
        runCatching {
            val f = StudyManager.newStudyImageFile()
            cameraFile = f
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
            cameraLauncher.launch(uri)
        }.onFailure {
            cameraFile = null
            Toast.makeText(context, "打不开相机", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
        else Toast.makeText(context, "需要相机权限才能拍照", Toast.LENGTH_SHORT).show()
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val local = StudyManager.copyToStudyImage(uri)
            if (local != null) sendPhoto(local)
            else Toast.makeText(context, "读取图片失败", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WxColors.pageBackground)
    ) {
        WxSubTopBar(title = "学习")
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            // 考试倒计时
            item("exam") {
                Spacer(Modifier.height(6.dp))
                StudyCard(onClick = { showExamEdit = true }) {
                    val left = StudyManager.daysToExam(data, today)
                    val exam = StudyManager.examDate(data)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("距考试", fontSize = 11.sp, color = WxColors.t2)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                when {
                                    left > 0 -> "$left 天"
                                    left == 0L -> "就是今天"
                                    else -> "已过 ${-left} 天"
                                },
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Light,
                                color = WxColors.t1,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("考试日期", fontSize = 11.sp, color = WxColors.t2)
                            Spacer(Modifier.height(2.dp))
                            Text(exam.toString(), fontSize = 12.sp, color = WxColors.t1)
                        }
                    }
                }
            }

            // 三格统计
            item("stats") {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val owed = StudyManager.owedDates(data, today).size
                    StatCell("连续打卡", "${StudyManager.streak(data, today)} 天", WxColors.t1, Modifier.weight(1f))
                    StatCell("累计学习", "${StudyManager.totalDays(data)} 天", WxColors.t1, Modifier.weight(1f))
                    StatCell("欠着", "$owed 天", if (owed > 0) owedColor else WxColors.t1, Modifier.weight(1f))
                }
            }

            // 今天
            item("today_label") { GuardGroupLabel("今天 ${today.monthValue}月${today.dayOfMonth}日") }
            item("today") {
                StudyCard {
                    if (day.tasks.isEmpty() && day.note.isBlank()) {
                        Text("$partnerName 还没定今天的计划", fontSize = 12.sp, color = WxColors.t2)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$partnerName 定的", fontSize = 12.sp, color = WxColors.t1)
                            if (day.planAt > 0L) {
                                val hm = remember(day.planAt) {
                                    Instant.ofEpochMilli(day.planAt).atZone(ZoneId.systemDefault())
                                        .toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
                                }
                                Text(" · $hm", fontSize = 11.sp, color = WxColors.t3)
                            }
                        }
                        if (day.note.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(day.note, fontSize = 12.sp, color = WxColors.t2, lineHeight = 19.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        day.tasks.forEachIndexed { i, t ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(WxColors.divider)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { StudyManager.toggleTask(i, today) }
                                    .padding(vertical = 9.dp),
                            ) {
                                CheckBox(t.done, ink, onInk)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    t.text,
                                    fontSize = 13.sp,
                                    color = if (t.done) WxColors.t3 else WxColors.t1,
                                    textDecoration = if (t.done) TextDecoration.LineThrough else null,
                                    modifier = Modifier.weight(1f),
                                )
                                if (t.subject.isNotBlank()) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        t.subject,
                                        fontSize = 10.sp,
                                        color = WxColors.t2,
                                        modifier = Modifier
                                            .border(1.dp, WxColors.cardBorder, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sending) WxColors.t3 else ink)
                            .clickable(enabled = !sending) { showPick = true }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (sending) "正在发送" else "拍照打卡", fontSize = 13.sp, color = onInk)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (day.checkins.isNotEmpty()) "今天已拍照打卡 ${day.checkins.size} 次 · 照片会发进聊天，$partnerName 看完帮你划掉"
                        else "照片会发进聊天，$partnerName 看完帮你划掉",
                        fontSize = 11.sp,
                        color = WxColors.t3,
                        lineHeight = 16.sp,
                    )
                }
            }

            // 本周
            item("week_label") { GuardGroupLabel("这周") }
            item("week") {
                StudyCard {
                    val names = listOf("一", "二", "三", "四", "五", "六", "日")
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StudyManager.thisWeek(today).forEachIndexed { i, date ->
                            val m = StudyManager.mark(data, date, today)
                            val isToday = date == today
                            val bg = when (m) {
                                StudyDayMark.DONE -> ink
                                StudyDayMark.OWED -> Color.Transparent
                                else -> track
                            }
                            val fg = when (m) {
                                StudyDayMark.DONE -> onInk
                                StudyDayMark.OWED -> owedColor
                                else -> WxColors.t3
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(bg)
                                    .then(
                                        when {
                                            m == StudyDayMark.OWED -> Modifier.border(1.dp, owedColor, RoundedCornerShape(5.dp))
                                            isToday && m != StudyDayMark.DONE -> Modifier.border(1.dp, WxColors.t2, RoundedCornerShape(5.dp))
                                            else -> Modifier
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(names[i], fontSize = 10.sp, color = fg)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(ink, null)
                        Text(" 打卡", fontSize = 10.sp, color = WxColors.t3)
                        Spacer(Modifier.width(10.dp))
                        LegendDot(Color.Transparent, owedColor)
                        Text(" 欠着", fontSize = 10.sp, color = WxColors.t3)
                        Spacer(Modifier.width(10.dp))
                        LegendDot(track, null)
                        Text(" 未到 / 没安排", fontSize = 10.sp, color = WxColors.t3)
                    }
                }
            }

            // 各科进度
            item("prog_label") { GuardGroupLabel("进度") }
            item("prog") {
                StudyCard {
                    val list = StudyManager.progressList(data)
                    list.forEachIndexed { i, p ->
                        if (i > 0) Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.subject, fontSize = 13.sp, color = WxColors.t1, modifier = Modifier.weight(1f))
                            Text(
                                if (p.total > 0) "${p.done} / ${p.total} ${p.unit}".trim() else "未设置",
                                fontSize = 11.sp,
                                color = WxColors.t2,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        val frac = if (p.total > 0) (p.done.toFloat() / p.total).coerceIn(0f, 1f) else 0f
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(track)
                        ) {
                            if (frac > 0f) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(frac)
                                        .height(3.dp)
                                        .background(ink)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("进度由$partnerName 在聊天里帮你更新", fontSize = 11.sp, color = WxColors.t3)
                }
            }

            item("bottom") { Spacer(Modifier.navigationBarsPadding()) }
        }
    }

    if (showPick) {
        AlertDialog(
            onDismissRequest = { showPick = false },
            title = { Text("拍照打卡", fontSize = 15.sp) },
            text = {
                Column {
                    StudyDialogOption("拍照") {
                        showPick = false
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            launchCamera()
                        } else {
                            cameraPermLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                    StudyDialogOption("从相册选") {
                        showPick = false
                        galleryLauncher.launch("image/*")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPick = false }) { Text("取消", fontSize = 13.sp) }
            },
        )
    }

    if (showExamEdit) {
        var input by remember { mutableStateOf(StudyManager.examDate(data).toString()) }
        val parsed = runCatching { LocalDate.parse(input.trim()) }.getOrNull()
        AlertDialog(
            onDismissRequest = { showExamEdit = false },
            title = { Text("考试日期", fontSize = 15.sp) },
            text = {
                Column {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        placeholder = { Text("2027-04-17", fontSize = 13.sp) },
                        isError = parsed == null,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("格式 年-月-日，例如 2027-04-17", fontSize = 11.sp, color = WxColors.t3)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = parsed != null,
                    onClick = {
                        parsed?.let { StudyManager.setExamDate(it) }
                        showExamEdit = false
                    },
                ) { Text("保存", fontSize = 13.sp) }
            },
            dismissButton = {
                TextButton(onClick = { showExamEdit = false }) { Text("取消", fontSize = 13.sp) }
            },
        )
    }
}

@Composable
private fun StudyCard(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(WxColors.card)
            .border(1.dp, WxColors.cardBorder, RoundedCornerShape(12.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp)
    ) { content() }
}

@Composable
private fun StatCell(label: String, value: String, valueColor: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(WxColors.card)
            .border(1.dp, WxColors.cardBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 11.sp, color = WxColors.t2)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Light, color = valueColor)
    }
}

/** 15dp 小方框；勾上时实心 + 细勾 */
@Composable
private fun CheckBox(checked: Boolean, ink: Color, onInk: Color) {
    Box(
        modifier = Modifier
            .size(15.dp)
            .clip(RoundedCornerShape(4.dp))
            .then(
                if (checked) Modifier.background(ink)
                else Modifier.border(1.dp, WxColors.t3, RoundedCornerShape(4.dp))
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Canvas(Modifier.size(9.dp)) {
                val w = size.width
                val h = size.height
                val stroke = 1.3.dp.toPx()
                drawLine(onInk, Offset(w * 0.08f, h * 0.52f), Offset(w * 0.40f, h * 0.82f), stroke, StrokeCap.Round)
                drawLine(onInk, Offset(w * 0.40f, h * 0.82f), Offset(w * 0.94f, h * 0.20f), stroke, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun LegendDot(fill: Color, border: Color?) {
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(fill)
            .then(if (border != null) Modifier.border(1.dp, border, RoundedCornerShape(2.dp)) else Modifier)
    )
}

@Composable
private fun StudyDialogOption(text: String, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 14.sp,
        color = WxColors.t1,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
    )
}
