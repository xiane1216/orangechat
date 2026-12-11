/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.sticker

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Modality
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.io.File

private const val TAG = "StickerLibrary"

private val Context.stickerStore by preferencesDataStore(name = "sticker_library")

/** AI 消息里表情包的发送标记格式：回复末尾单独写 [STICKER:标签] */
const val STICKER_MARKER_PREFIX = "[STICKER:"

/** 匹配消息里的表情包标记（标签不允许出现 ] 和换行） */
val STICKER_MARKER_REGEX = Regex("\\[STICKER:([^\\[\\]\\n]{1,32})]")

/**
 * 表情包库仓库：表情包的增删改查、图片文件管理、自动识别、提示词与记忆同步的公共工具。
 *
 * 持久化：独立的 DataStore（"sticker_library"）存 JSON 列表，图片文件复制到 `filesDir/stickers/`。
 * 消息协议：AI 在回复末尾写 `[STICKER:标签]`，由 StickerOutputTransformer 转成真正的图片；
 * 用户发送表情包 = 普通的带 `UIMessagePart.Image(file://...)` 的消息（指向 stickers 目录内文件）。
 *
 * ───────────────────────────────────────────────────────────────
 * 给 UI 层的对接契约（管理页 / 输入面板 / 气泡渲染都按这个来）：
 *
 * 1. 管理页
 *    - 列表观察: [itemsFlow] (Flow<List<StickerItem>>)
 *    - 添加: [add] (传 category + 图片 Uri；autoRecognize=true 时自动识图填 label/meaning，
 *      失败时 label 为空串，页面应引导用户手动填写)
 *    - 编辑: [update]（可改 label/meaning/category；label 全局唯一，重复时本仓库自动加后缀）
 *    - 删除: [remove]（会同时删除图片文件）
 *
 * 2. 聊天输入面板
 *    - 可选列表: itemsFlow 过滤 category IN (BABY, SHARED)
 *    - 点选表情包后：把 [StickerItem.imageUrl]（即 "file://" + filePath）作为
 *      `UIMessagePart.Image(url = item.imageUrl)` 追加到待发送消息的 parts 里，
 *      与文字（Text part）共存于同一条 UIMessage 即可一起发出，无需任何特殊消息类型。
 *
 * 3. 气泡渲染
 *    - 判断一张图是不是表情包: [isStickerFileUrl]
 *    - 是表情包的 Image part 建议渲染为固定尺寸的方图（约 86~96dp，不拉伸铺满气泡宽度），
 *      气泡内只显示图片本身；StickerItem 可通过 [suspend findByPath] 反查（拿 label/meaning 做长按提示等）
 *
 * 4. UI 层不需要关心: 识图、[STICKER:] 标记解析、OCR 拦截、提示词注入（后端已全部处理）
 * ───────────────────────────────────────────────────────────────
 */
class StickerLibraryRepository(
    private val context: Context,
) : KoinComponent {
    companion object {
        private val STICKERS_JSON = stringPreferencesKey("stickers_json")
        private const val STICKER_DIR = "stickers"

        private val json = Json { ignoreUnknownKeys = true }
        private val listSerializer = ListSerializer(StickerItem.serializer())

        @Volatile
        private var instance: StickerLibraryRepository? = null

        fun getInstance(): StickerLibraryRepository? = instance

        /**
         * 静态判断一个图片 url/path 是否是表情包文件（不依赖仓库实例，纯路径特征判断）。
         * 表情包图片统一存放在 filesDir/stickers/ 下，消息里以 file:// 协议引用。
         */
        fun isStickerFileUrl(url: String): Boolean {
            return url.startsWith("file:") && url.contains("/$STICKER_DIR/")
        }
    }

    private val stickerDir: File by lazy {
        File(context.filesDir, STICKER_DIR).apply { if (!exists()) mkdirs() }
    }

    /** 内存缓存，供同步查询（findByLabel/findByPath）使用 */
    private val _items = MutableStateFlow<List<StickerItem>>(emptyList())

    /** 全部表情包（观察用） */
    val itemsFlow: Flow<List<StickerItem>> = _items

    init {
        instance = this
        // 数据变化 → 内存缓存（DataStore 冷读很快，且同步查询都有 suspend 兜底）
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            context.stickerStore.data
                .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
                .map { prefs -> prefs[STICKERS_JSON]?.let { runCatching { json.decodeFromString(listSerializer, it) }.getOrNull() } ?: emptyList() }
                .collect { list -> _items.value = list }
        }
    }

    suspend fun items(): List<StickerItem> = _items.value.ifEmpty { loadFromStore() }

    /** 按标签查表情包（全局唯一） */
    suspend fun findByLabel(label: String): StickerItem? =
        items().find { it.label == label }

    /** 按图片 url/path 反查表情包（url 可以是 "file://..." 或裸路径） */
    suspend fun findByPath(urlOrPath: String): StickerItem? {
        val path = urlOrPath.removePrefix("file://")
        return items().find { it.filePath == path }
    }

    /**
     * 添加表情包。
     *
     * 识别按分类选视角：BABY 用宝宝版提示词；HIS 用爸爸版；SHARED 两个视角各跑一次
     * （meaning=宝宝版，meaningOther=爸爸版），原文取第一个非空结果。
     * 识别失败不阻塞添加，label 返回空串由调用方引导手动填写。
     */
    suspend fun add(
        category: StickerCategory,
        imageUri: Uri,
        autoRecognize: Boolean = true,
    ): StickerItem = withContext(Dispatchers.IO) {
        val id = "st_" + kotlin.uuid.Uuid.random().toString().take(8)
        val file = copyImageIntoStickerDir(id, imageUri)
        val imageUrl = "file://${file.absolutePath}"

        var label = ""
        var meaning = ""
        var meaningOther = ""
        var original = ""
        if (autoRecognize) {
            when (category) {
                StickerCategory.BABY -> {
                    recognizeSticker(imageUrl, PROMPT_BABY)?.let {
                        label = it.label; meaning = it.meaning; original = it.originalText
                    }
                }
                StickerCategory.HIS -> {
                    recognizeSticker(imageUrl, PROMPT_DADDY)?.let {
                        label = it.label; meaning = it.meaning; original = it.originalText
                    }
                }
                StickerCategory.SHARED -> {
                    recognizeSticker(imageUrl, PROMPT_BABY)?.let {
                        label = it.label; meaning = it.meaning; original = it.originalText
                    }
                    recognizeSticker(imageUrl, PROMPT_DADDY)?.let {
                        meaningOther = it.meaning
                        if (label.isBlank()) { label = it.label; meaning = it.meaning }
                        if (original.isBlank()) original = it.originalText
                    }
                }
            }
        }

        val current = items()
        label = sanitizeLabel(label).ifBlank { "" }
        if (label.isNotBlank()) label = uniqueLabel(label, current)

        val item = StickerItem(
            id = id,
            label = label,
            meaning = sanitizeMeaning(meaning),
            meaningOther = sanitizeMeaning(meaningOther),
            originalText = sanitizeOriginal(original),
            category = category,
            filePath = file.absolutePath,
            createdAt = System.currentTimeMillis(),
        )
        saveItems(current + item)
        item
    }

    /**
     * 重新识别一张已有表情包（管理页"重新识别"按钮用）。
     * 按它当前分类跑对应视角（SHARED 跑双视角），返回填好的字段；失败返回 null。
     */
    suspend fun recognizeForEdit(item: StickerItem): StickerItem? = withContext(Dispatchers.IO) {
        val imageUrl = item.imageUrl
        var result: StickerItem? = null
        when (item.category) {
            StickerCategory.BABY -> {
                recognizeSticker(imageUrl, PROMPT_BABY)?.let {
                    result = item.copy(label = sanitizeLabel(it.label), meaning = sanitizeMeaning(it.meaning), originalText = sanitizeOriginal(it.originalText))
                }
            }
            StickerCategory.HIS -> {
                recognizeSticker(imageUrl, PROMPT_DADDY)?.let {
                    result = item.copy(label = sanitizeLabel(it.label), meaning = sanitizeMeaning(it.meaning), originalText = sanitizeOriginal(it.originalText))
                }
            }
            StickerCategory.SHARED -> {
                val baby = recognizeSticker(imageUrl, PROMPT_BABY)
                val daddy = recognizeSticker(imageUrl, PROMPT_DADDY)
                if (baby != null || daddy != null) {
                    result = item.copy(
                        label = sanitizeLabel(baby?.label ?: daddy?.label ?: ""),
                        meaning = sanitizeMeaning(baby?.meaning ?: ""),
                        meaningOther = sanitizeMeaning(daddy?.meaning ?: ""),
                        originalText = sanitizeOriginal(baby?.originalText ?: daddy?.originalText ?: ""),
                    )
                }
            }
        }
        // 标签唯一化（排除自己）
        result?.let { r ->
            val label = uniqueLabel(sanitizeLabel(r.label), items().filterNot { it.id == r.id })
            r.copy(label = label)
        }
    }

    /** 更新表情包（label/meaning/meaningOther/originalText/category）；label 重复时自动加后缀保证全局唯一 */
    suspend fun update(item: StickerItem) = withContext(Dispatchers.IO) {
        val current = items().filterNot { it.id == item.id }
        val label = uniqueLabel(sanitizeLabel(item.label), current)
        saveItems(
            current + item.copy(
                label = label,
                meaning = sanitizeMeaning(item.meaning),
                meaningOther = sanitizeMeaning(item.meaningOther),
                originalText = sanitizeOriginal(item.originalText),
            )
        )
    }

    /** 删除表情包（连同图片文件） */
    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        val current = items()
        current.find { it.id == id }?.let { runCatching { File(it.filePath).delete() } }
        saveItems(current.filterNot { it.id == id })
    }

    /**
     * 构建注入给 AI 的"表情包"系统提示段。
     * 仅当 AI 可用的表情包（HIS + SHARED）非空时返回内容，否则返回 null（不注入）。
     */
    suspend fun buildAiPromptSection(): String? {
        // 图片文件已丢失的不进清单, 免得 AI 选了发不出图
        val usable = items().filter {
            it.usableByAi && runCatching { File(it.filePath).exists() }.getOrDefault(true)
        }
        if (usable.isEmpty()) return null
        return buildString {
            appendLine("## 表情包")
            appendLine("你和宝宝聊天时可以发表情包。你的表情包清单（每行：标签|什么时候用|图上的字）：")
            usable.forEach { item ->
                // SHARED 用爸爸版含义（meaningForAi），其余用通用含义
                val meaning = item.meaningForAi.takeIf { it.isNotBlank() } ?: "没有备注"
                // 带上图上的字，让他知道贴纸上写了什么（单行收纳，过长截断）
                val original = item.originalText.trim()
                    .takeIf { it.isNotBlank() }
                    ?.replace(Regex("\\s+"), " ")
                    ?.take(40)
                if (original != null) {
                    appendLine("- ${item.label}|$meaning|图上的字：$original")
                } else {
                    appendLine("- ${item.label}|$meaning")
                }
            }
            appendLine("用法：想发表情包时，在回复的最末尾另起一行单独写 [STICKER:标签]，标签必须从上面清单里选，一次最多一个。")
            appendLine("标记会变成真正的表情包图片发出去，宝宝看不到那行字。想文字加表情包一起发，就把想说的话写在前面，标记放最后一行。")
            appendLine("清单外的标签发不出去，写了也没用。表情包是调味的，不是每条都要带，真的能传神的时候再用，别刷屏。")
        }.trimEnd()
    }

    /**
     * 把消息 parts 组装成外置记忆库(Supabase)用的纯文本内容：
     * Text part 原样保留；表情包 Image part 转成 "[表情包:标签]"，不再被丢掉。
     * 非表情包的图片维持旧行为（忽略，历史消息里的图片本来就不进记忆库）。
     */
    suspend fun buildExternalMemoryText(parts: List<UIMessagePart>): String {
        return parts.mapNotNull { part ->
            when (part) {
                is UIMessagePart.Text -> part.text.trim().takeIf { it.isNotBlank() }
                is UIMessagePart.Image -> {
                    if (isStickerFileUrl(part.url)) {
                        val sticker = findByPath(part.url)
                        if (sticker != null) "[表情包:${sticker.label}]" else "[表情包]"
                    } else null
                }
                else -> null
            }
        }.joinToString("\n")
    }

    /**
     * 表情包图片在 OCR 拦截时的替身文字（模型不支持视觉模态时，OcrTransformer 会把图片换成本文字，
     * 表情包因此免去一次识图 API 调用）。按消息角色区分措辞，让模型知道自己是在收还是在发；
     * 带上"图上的字"，让模型能读到贴纸上写了什么。
     */
    suspend fun buildOcrInterceptionText(url: String, role: MessageRole): String {
        val sticker = findByPath(url)
        val original = sticker?.originalText?.takeIf { it.isNotBlank() }
        fun body(prefix: String, meaning: String?): String = buildString {
            append(
                if (!meaning.isNullOrBlank()) "$prefix${sticker!!.label}（$meaning）]"
                else "$prefix${sticker!!.label}]"
            )
            if (original != null) append("\n图上的字：").append(original)
        }
        return when (role) {
            MessageRole.USER -> when {
                sticker != null -> body("[宝宝发来表情包:", sticker.meaning)
                else -> "[宝宝发来一张表情包]"
            }
            // AI 自己发的: SHARED 走爸爸版含义
            else -> when {
                // 自己发过的表情包在历史里直接写成正确标记, 免得他照着历史抄出错格式
                sticker != null -> "[STICKER:${sticker.label}]"
                else -> "[你发送了一张表情包]"
            }
        }
    }

    // ---------- 内部实现 ----------

    private suspend fun loadFromStore(): List<StickerItem> =
        runCatching {
            context.stickerStore.data.first()[STICKERS_JSON]?.let {
                json.decodeFromString(listSerializer, it)
            } ?: emptyList()
        }.getOrDefault(emptyList())

    private suspend fun saveItems(list: List<StickerItem>) {
        context.stickerStore.edit { prefs ->
            prefs[STICKERS_JSON] = json.encodeToString(listSerializer, list)
        }
        _items.value = list
    }

    /** 标签唯一化：与现有标签冲突时追加序号后缀 */
    private fun uniqueLabel(label: String, current: List<StickerItem>): String {
        if (label.isBlank()) return label
        val taken = current.map { it.label }.toHashSet()
        if (label !in taken) return label
        var n = 2
        while ("$label$n" in taken) n++
        return "$label$n"
    }

    private fun sanitizeLabel(raw: String): String =
        raw.trim().removePrefix(STICKER_MARKER_PREFIX).removeSuffix("]").replace(Regex("[\\[\\]\\n\\r|]"), "").trim()

    private fun sanitizeMeaning(raw: String): String =
        raw.trim().replace(Regex("[\\[\\]\\n\\r|【】]"), "").take(40)

    /** 图上原文：只去首尾空白和标记残留，保留换行 */
    private fun sanitizeOriginal(raw: String): String =
        raw.trim().replace(Regex("【[^】]*】"), "").trim().take(200)

    /** 把图片复制进 stickers 目录，返回目标文件 */
    private fun copyImageIntoStickerDir(id: String, uri: Uri): File = runCatching {
        val ext = resolveExtension(uri)
        val target = File(stickerDir, "$id.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取图片: $uri")
        target
    }.getOrElse { e ->
        Log.w(TAG, "copyImageIntoStickerDir failed for $uri", e)
        throw e
    }

    private fun resolveExtension(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && cursor.moveToFirst()) {
                    val name = cursor.getString(nameIdx)
                    val ext = name?.substringAfterLast('.', "")
                    if (!ext.isNullOrBlank() && ext.length <= 5) return ext.lowercase()
                }
            }
        }
        // 按内容嗅探兜底（png/jpg/gif/webp 魔数）
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val head = ByteArray(12)
                val n = input.read(head)
                if (n >= 4) {
                    return when {
                        head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() -> "png"
                        head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte() -> "gif"
                        head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() -> "webp"
                        head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() -> "jpg"
                        else -> "png"
                    }
                }
            }
        }
        return "png"
    }

    /**
     * 自动识图：用识图模型 + 指定视角的专用提示词，读出标签/图上原文/含义。
     * 与 settings.ocrPrompt 无关；要求短、准、读懂梗和隐喻，原文逐字照抄，不描述画面。
     */
    private suspend fun recognizeSticker(imageUrl: String, prompt: String): RecognitionResult? = runCatching {
        val settings = get<SettingsStore>().settingsFlow.value
        val model = settings.findModelById(settings.ocrModelId) ?: return null
        val providerSetting = model.findProvider(settings.providers) ?: return null
        val provider = get<ProviderManager>().getProviderByType(providerSetting)
        val result = provider.generateText(
            providerSetting = providerSetting,
            messages = listOf(
                UIMessage.system(prompt),
                UIMessage(
                    role = MessageRole.USER,
                    parts = listOf(UIMessagePart.Image(imageUrl))
                )
            ),
            params = TextGenerationParams(
                // 与 OcrTransformer 相同的原因：强制注入 IMAGE 模态，保证图片一定被序列化发送
                model = model.copy(inputModalities = (model.inputModalities + Modality.IMAGE).distinct()),
                customHeaders = model.customHeaders,
                customBody = model.customBodies,
            ),
        )
        val text = result.choices[0].message?.toText()?.trim() ?: return null
        parseRecognition(text) ?: return null
    }.onFailure { e ->
        Log.w(TAG, "recognizeSticker failed", e)
    }.getOrNull()

    /**
     * 解析识别输出。主格式为分块协议：
     * 【标签】xxx 换行 【原文】...（可多行）... 换行 【含义】xxx
     * 兼容旧的单行 "标签|含义" 格式。
     */
    private fun parseRecognition(text: String): RecognitionResult? {
        val labelMark = "【标签】"
        val origMark = "【原文】"
        val meanMark = "【含义】"
        val labelIdx = text.indexOf(labelMark)
        if (labelIdx >= 0) {
            val afterLabel = text.substring(labelIdx + labelMark.length)
            val label = afterLabel.substringBefore("\n").trim()
                .replace(Regex("【[^】]*】"), "").trim()

            val origIdx = text.indexOf(origMark)
            val meanIdx = text.indexOf(meanMark)
            val original = if (origIdx >= 0) {
                val end = if (meanIdx > origIdx) meanIdx else text.length
                text.substring(origIdx + origMark.length, end).trim()
            } else ""
            val meaning = if (meanIdx >= 0) {
                text.substring(meanIdx + meanMark.length).trim()
                    .lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: ""
            } else ""

            val cleanedOriginal = original.takeIf { it.isNotBlank() && it != "无" && it != "无。" } ?: ""
            if (label.isNotBlank() || cleanedOriginal.isNotBlank() || meaning.isNotBlank()) {
                return RecognitionResult(label, meaning, cleanedOriginal)
            }
        }
        // 旧格式兜底: "标签|含义"
        val line = text.lines().firstOrNull { it.isNotBlank() }?.trim() ?: return null
        val parts = line.split("|", limit = 2).map { it.trim() }
        return when {
            parts.size == 2 && parts[0].isNotBlank() -> RecognitionResult(parts[0], parts[1], "")
            parts.size == 1 && parts[0].isNotBlank() && parts[0].length <= 12 -> RecognitionResult(parts[0], "", "")
            else -> null
        }
    }

    /** 单次识别结果 */
    private data class RecognitionResult(val label: String, val meaning: String, val originalText: String)

    /**
     * 表情包自动识别专用提示词（宝宝视角）：用于 BABY 分类与 SHARED 的宝宝版含义。
     * 要求：原文逐字照抄；含义用发送者第一人称；称呼只用"爸爸"；读懂隐喻；不描述画面。
     */
    private val PROMPT_BABY = """
        你在给情侣表情包库编目。这张表情包是"宝宝"（使用者本人）要发的。

        第一步：把图片上的文字一字不差抄下来，保留标点和换行，不改写、不概括、不翻译。
        第二步：看懂它在什么情境下发（卖萌、撒娇、哄人、吃醋、生气、得意、委屈、日常……）。

        只按下面的格式输出，不要输出任何其他内容：
        【标签】2~6个字概括用途或情绪，要读懂梗、隐喻和反讽，不要描述画面元素
        【原文】图上的文字原样抄在这里，可以多行；图上没有文字就写：无
        【含义】以"我"开头的一句话（15字以内），说明什么时候会发它；提到对方只叫"爸爸"

        规矩：
        - 原文必须逐字照抄，图上写"老公"就抄"老公"，不许替换、不许改写
        - 卖萌、贴贴、撒娇就照实写，不许升华成表白、想在一起、承诺这类
        - 标签和含义不要出现"对方""他""她""用户"这种词
    """.trimIndent()

    /**
     * 表情包自动识别专用提示词（爸爸视角）：用于 HIS 分类与 SHARED 的爸爸版含义。
     * 与宝宝版唯一的区别是发送者身份和称呼。
     */
    private val PROMPT_DADDY = """
        你在给情侣表情包库编目。这张表情包是"爸爸"（使用者本人）要发的。

        第一步：把图片上的文字一字不差抄下来，保留标点和换行，不改写、不概括、不翻译。
        第二步：看懂它在什么情境下发（卖萌、撒娇、哄人、吃醋、生气、得意、委屈、装凶、日常……）。

        只按下面的格式输出，不要输出任何其他内容：
        【标签】2~6个字概括用途或情绪，要读懂梗、隐喻和反讽，不要描述画面元素
        【原文】图上的文字原样抄在这里，可以多行；图上没有文字就写：无
        【含义】以"我"开头的一句话（15字以内），说明什么时候会发它；提到对方只叫"宝宝"

        规矩：
        - 原文必须逐字照抄，不许替换、不许改写
        - 委屈自嘲、装凶、吃醋都要按本意理解，不许升华成表白、想在一起、承诺这类
        - 标签和含义不要出现"对方""她""用户"这种词
    """.trimIndent()
}

/**
 * 顶层便捷函数：把消息 parts 组装成外置记忆库用的纯文本（表情包转成 "[表情包:标签]"）。
 * 仓库尚未初始化时退化为旧行为（只取 Text part）。
 * 调用方：ChatService / ProactiveMessageService 保存消息到 Supabase 时。
 */
suspend fun buildExternalMemoryText(parts: List<UIMessagePart>): String {
    val repo = StickerLibraryRepository.getInstance() ?: run {
        return parts.mapNotNull { part ->
            (part as? UIMessagePart.Text)?.text?.takeIf { it.isNotBlank() }
        }.joinToString("\n")
    }
    return repo.buildExternalMemoryText(parts)
}
