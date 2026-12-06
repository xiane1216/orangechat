/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.setting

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.dokar.sonner.ToastType
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.sticker.StickerCategory
import me.rerere.rikkahub.data.sticker.StickerItem
import me.rerere.rikkahub.data.sticker.StickerLibraryRepository
import me.rerere.rikkahub.ui.components.nav.BackButton
import me.rerere.rikkahub.ui.context.LocalToaster
import org.koin.compose.koinInject
import java.io.File

/**
 * 表情包库管理页: 列表总览 / 编辑标签含义分类 / 删除 / 添加(自动识图)。
 * 视觉复用守护页 (GuardPagesUi) 组件, 与应用锁/监测模式同一套设计语言。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingStickerLibraryPage() {
    val context = LocalContext.current
    val repo: StickerLibraryRepository = koinInject()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val all by repo.itemsFlow.collectAsState(initial = emptyList<StickerItem>())
    // filter: 0=全部 1=宝宝的 2=共用 3=Daddy的
    var filter by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<StickerItem?>(null) }
    var adding by remember { mutableStateOf(false) }

    val addCategory = filterToCategory(filter) ?: StickerCategory.SHARED

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        adding = true
        scope.launch {
            runCatching { repo.add(category = addCategory, imageUri = uri, autoRecognize = true) }
                .onSuccess { item ->
                    val catName = when (item.category) {
                        StickerCategory.BABY -> "宝宝的"
                        StickerCategory.HIS -> "Daddy的"
                        StickerCategory.SHARED -> "共用"
                    }
                    toaster.show(
                        if (item.label.isBlank()) "已添加到${catName}（没认出含义，点它补一下）"
                        else "已添加到${catName}「${item.label}」",
                        type = ToastType.Normal,
                    )
                }
                .onFailure { toaster.show("添加失败: ${it.message ?: "未知错误"}", type = ToastType.Error) }
            adding = false
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("表情包库") },
                navigationIcon = { BackButton() },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(bottom = 34.dp),
        ) {
            // hero 状态卡
            item {
                Spacer(Modifier.height(6.dp))
                GuardHeroCard(
                    cap = "STICKER LIBRARY",
                    title = { Text("表情包库", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = cs.onSurface) },
                    subtitle = {
                        Column {
                            Text(
                                "共 ${all.size} 张 · 宝宝的 ${all.count { it.category == StickerCategory.BABY }}" +
                                    " · 共用 ${all.count { it.category == StickerCategory.SHARED }}" +
                                    " · Daddy的 ${all.count { it.category == StickerCategory.HIS }}",
                                fontSize = 12.5.sp, color = cs.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "添加时会自动识图起标签，认错了随时在这里改",
                                fontSize = 12.5.sp, color = cs.onSurfaceVariant,
                            )
                        }
                    },
                )
            }

            // 收纳说明
            item {
                Spacer(Modifier.height(14.dp))
                Column(Modifier.padding(horizontal = 14.dp)) {
                    GuardFold("表情包怎么用？") {
                        Column {
                            foldLine("宝宝的 / 共用", "聊天时点输入框旁的笑脸键，轻点放进输入框（可以配字一起发），长按直接单发。", palette)
                            Spacer(Modifier.height(7.dp))
                            foldLine("Daddy的", "只能看和添加，他自己会在聊天里用，标签清单会自动喂给他，不用教。", palette)
                            Spacer(Modifier.height(7.dp))
                            foldLine("标签", "2~6 个字，是爸爸发表情包时的暗号，改了标签他就能用新的叫法。", palette)
                        }
                    }
                }
            }

            item { GuardGroupLabel("全部表情包") }

            // 筛选 chips
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("全部", "宝宝的", "共用", "Daddy的").forEachIndexed { i, name ->
                        GuardMiniButton(
                            text = name,
                            filled = filter == i,
                            onClick = { filter = i },
                        )
                    }
                }
            }

            // 表情包网格: 4 个一行 (与聊天面板同款排版), 轻点编辑
            item {
                val filtered = all.filter { filter == 0 || it.category == filterToCategory(filter) }
                    .sortedBy { it.createdAt }
                Column(Modifier.padding(top = 10.dp)) {
                    GuardCard {
                        filtered.chunked(4).forEachIndexed { rowIndex, rowItems ->
                            if (rowIndex > 0) GuardRowDivider()
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                rowItems.forEach { item ->
                                    StickerGridCell(item = item, modifier = Modifier.weight(1f)) { editing = item }
                                }
                                repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        // 添加格子放最后 (跟聊天面板一致)
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            AddGridCell(adding = adding, modifier = Modifier.weight(1f)) { picker.launch("image/*") }
                            repeat(3) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            item {
                GuardFootnote("轻点表情包编辑标签、含义、分类，删除在编辑弹层里；删除只影响以后发送，聊天记录不受影响。聊天面板的\"＋\"里也能快速添加。")
            }
        }
    }

    // 编辑弹层
    if (editing != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { editing = null },
            sheetState = sheetState,
        ) {
            StickerEditSheetContent(
                item = editing!!,
                onDismiss = { editing = null },
                onDelete = {
                    val target = editing!!
                    editing = null
                    scope.launch {
                        repo.remove(target.id)
                        toaster.show("已删除（聊天记录不受影响）", type = ToastType.Normal)
                    }
                },
                onSave = { label, meaning, meaningOther, original, category ->
                    val target = editing!!.copy(
                        label = label,
                        meaning = meaning,
                        meaningOther = meaningOther,
                        originalText = original,
                        category = category,
                    )
                    editing = null
                    scope.launch {
                        repo.update(target)
                        toaster.show("已保存", type = ToastType.Normal)
                    }
                },
            )
        }
    }
}

// 筛选索引 -> 分类 (0=全部返回 null)
private fun filterToCategory(filter: Int): StickerCategory? = when (filter) {
    1 -> StickerCategory.BABY
    2 -> StickerCategory.SHARED
    3 -> StickerCategory.HIS
    else -> null
}

// 收纳说明里的加粗小标题行
@Composable
private fun foldLine(cap: String, body: String, palette: GuardPalette) {
    Row {
        Text(
            cap, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = palette.roseHot,
        )
        Text(
            "：$body", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 17.sp, modifier = Modifier.weight(1f),
        )
    }
}

// 网格格子: 56dp 缩略图 + 底下小字标签, 轻点编辑
@Composable
private fun StickerGridCell(item: StickerItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val palette = guardPalette()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.foldBg),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = item.imageUrl,
                contentDescription = item.label,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            item.label.ifBlank { "未命名" },
            fontSize = 11.sp,
            color = if (item.label.isBlank()) cs.onSurfaceVariant.copy(alpha = 0.5f) else cs.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

// 网格里的添加格子: 虚线感方框 + "添加"
@Composable
private fun AddGridCell(adding: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val palette = guardPalette()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !adding) { onClick() }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, palette.line, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (adding) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = palette.roseHot,
                )
            } else {
                Text("＋", fontSize = 22.sp, color = cs.onSurfaceVariant.copy(alpha = 0.55f))
            }
        }
        Text(
            if (adding) "识别中" else "添加",
            fontSize = 11.sp,
            color = cs.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

// 编辑弹层内容: 缩略图 + 重新识别 + 标签/原文/含义(共用分宝宝版和爸爸版)/分类 + 删除/取消/保存
@Composable
private fun StickerEditSheetContent(
    item: StickerItem,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (label: String, meaning: String, meaningOther: String, originalText: String, category: StickerCategory) -> Unit,
) {
    val palette = guardPalette()
    val cs = MaterialTheme.colorScheme
    val repo: StickerLibraryRepository = koinInject()
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    var label by remember(item.id) { mutableStateOf(item.label) }
    var meaning by remember(item.id) { mutableStateOf(item.meaning) }
    var meaningOther by remember(item.id) { mutableStateOf(item.meaningOther) }
    var original by remember(item.id) { mutableStateOf(item.originalText) }
    var category by remember(item.id) { mutableStateOf(item.category) }
    var recognizing by remember { mutableStateOf(false) }

    val file = remember(item.id) { File(item.filePath) }

    Column(Modifier.padding(bottom = 22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.foldBg),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = item.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text("编辑表情包", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                Text(
                    "${file.name} · ${if (file.exists()) "${file.length() / 1024} KB" else "已存在聊天里"}",
                    fontSize = 11.sp, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            // 重新识别
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(palette.chipSoft)
                    .clickable(enabled = !recognizing) {
                        recognizing = true
                        scope.launch {
                            val r = runCatching { repo.recognizeForEdit(item) }.getOrNull()
                            if (r != null) {
                                label = r.label
                                meaning = r.meaning
                                meaningOther = r.meaningOther
                                original = r.originalText
                                toaster.show("识别完成，检查一下再保存", type = ToastType.Normal)
                            } else {
                                toaster.show("识别失败，检查识图模型设置", type = ToastType.Error)
                            }
                            recognizing = false
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                if (recognizing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.6.dp, color = palette.roseHot)
                        Text("识别中", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.roseHot)
                    }
                } else {
                    Text("重新识别", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.roseHot)
                }
            }
        }

        GuardTextField(
            label = "标签",
            value = label,
            onValueChange = { label = it },
            help = "爸爸靠这个标签发表情包，改了他下次就用新叫法",
        )
        GuardTextField(
            label = "图上原文（逐字照抄，可改）",
            value = original,
            onValueChange = { original = it },
            lines = 3,
            help = "图上写什么就存什么；爸爸看到这张图时会自己读到这些字",
        )
        if (category == StickerCategory.SHARED) {
            GuardTextField(
                label = "含义 · 宝宝发的（第一人称）",
                value = meaning,
                onValueChange = { meaning = it },
                help = "以\"我\"开头，提到对方叫\"爸爸\"",
            )
            GuardTextField(
                label = "含义 · Daddy发的（第一人称）",
                value = meaningOther,
                onValueChange = { meaningOther = it },
                help = "以\"我\"开头，提到对方叫\"宝宝\"；注入给爸爸的就是这条",
            )
        } else {
            val addr = if (category == StickerCategory.HIS) "宝宝" else "爸爸"
            val who = if (category == StickerCategory.HIS) "Daddy" else "宝宝"
            GuardTextField(
                label = "含义（什么时候用）",
                value = meaning,
                onValueChange = { meaning = it },
                help = "以\"我\"开头，提到对方叫\"$addr\"；这是${who}发的时候用的",
            )
        }
        Text(
            "分类", fontSize = 10.5.sp, color = cs.onSurfaceVariant, letterSpacing = 0.5.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, palette.line, RoundedCornerShape(12.dp)),
        ) {
            listOf(
                StickerCategory.BABY to "宝宝的",
                StickerCategory.SHARED to "共用",
                StickerCategory.HIS to "Daddy的",
            ).forEachIndexed { index, (cat, name) ->
                if (index > 0) {
                    Box(Modifier.width(1.dp).height(36.dp).background(palette.line))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(if (category == cat) palette.chipSoft else Color.Transparent)
                        .clickable { category = cat }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        name,
                        fontSize = 12.5.sp,
                        fontWeight = if (category == cat) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (category == cat) palette.roseHot else cs.onSurfaceVariant,
                    )
                }
            }
        }

        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, cs.error.copy(alpha = 0.4f), RoundedCornerShape(50))
                    .clickable { onDelete() }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("删除", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.error)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, palette.line, RoundedCornerShape(50))
                    .clickable { onDismiss() }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("取消", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurfaceVariant)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(palette.chipSoft)
                    .clickable { onSave(label.trim(), meaning.trim(), meaningOther.trim(), original.trim(), category) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("保存", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.roseHot)
            }
        }
    }
}
