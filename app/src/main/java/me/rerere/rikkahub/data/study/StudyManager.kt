/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.study

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/** 一条任务。subject：语文 / 数学 / 英语 / 职测（也允许别的） */
@Serializable
data class StudyTask(
    val subject: String = "",
    val text: String = "",
    val done: Boolean = false,
)

/** 某一天的学习记录。checkins 为当天拍照打卡的时间（epoch 毫秒） */
@Serializable
data class StudyDay(
    val note: String = "",
    val tasks: List<StudyTask> = emptyList(),
    val planAt: Long = 0L,
    val checkins: List<Long> = emptyList(),
)

/** 一科的进度 */
@Serializable
data class StudyProgress(
    val subject: String,
    val done: Int = 0,
    val total: Int = 0,
    val unit: String = "",
)

@Serializable
data class StudyData(
    val examDate: String = StudyManager.DEFAULT_EXAM_DATE,
    /** key 为 yyyy-MM-dd */
    val days: Map<String, StudyDay> = emptyMap(),
    val progress: List<StudyProgress> = emptyList(),
)

/** 一周七格的状态 */
enum class StudyDayMark { DONE, OWED, NONE, FUTURE }

/**
 * 学习：数据存本地文件 files/study/study.json。
 *
 * 规则：
 * - 某天「打卡」= 当天拍过照打卡，或当天有任务且全部划掉。
 * - 某天「欠着」= 今天以前、当天有计划但没打卡。
 * - 连续 = 从今天（今天还没打卡就从昨天）往前数连续打卡的天数。
 */
object StudyManager : KoinComponent {
    private const val TAG = "StudyManager"
    const val DEFAULT_EXAM_DATE = "2027-04-17"
    const val STUDY_IMAGE_PREFIX = "study_"
    val SUBJECTS = listOf("语文", "数学", "英语", "职测")

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    private val appContext: Context by lazy { get<Context>() }
    private val file: File by lazy {
        File(appContext.filesDir, "study").apply { if (!exists()) mkdirs() }.resolve("study.json")
    }

    private val _data: MutableStateFlow<StudyData> by lazy { MutableStateFlow(load()) }
    val data: StateFlow<StudyData> by lazy { _data.asStateFlow() }

    private fun load(): StudyData = runCatching {
        if (file.exists()) json.decodeFromString(StudyData.serializer(), file.readText()) else StudyData()
    }.getOrElse {
        Log.w(TAG, "load failed", it)
        StudyData()
    }

    private fun update(block: (StudyData) -> StudyData): StudyData = synchronized(lock) {
        val next = block(_data.value)
        _data.value = next
        runCatching {
            val tmp = File(file.parentFile, "study.json.tmp")
            tmp.writeText(json.encodeToString(StudyData.serializer(), next))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        }.onFailure { Log.w(TAG, "save failed", it) }
        next
    }

    private fun parse(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun today(): LocalDate = LocalDate.now()

    // ---------- 读 ----------

    fun day(d: StudyData, date: LocalDate): StudyDay = d.days[date.toString()] ?: StudyDay()

    fun isDone(day: StudyDay): Boolean =
        day.checkins.isNotEmpty() || (day.tasks.isNotEmpty() && day.tasks.all { it.done })

    fun examDate(d: StudyData): LocalDate = parse(d.examDate) ?: LocalDate.parse(DEFAULT_EXAM_DATE)

    /** 距考试天数（考试当天为 0，已过为负） */
    fun daysToExam(d: StudyData, today: LocalDate = today()): Long =
        ChronoUnit.DAYS.between(today, examDate(d))

    fun streak(d: StudyData, today: LocalDate = today()): Int {
        var cur = if (isDone(day(d, today))) today else today.minusDays(1)
        var n = 0
        while (n < 3650 && isDone(day(d, cur))) {
            n++
            cur = cur.minusDays(1)
        }
        return n
    }

    fun totalDays(d: StudyData): Int = d.days.values.count { isDone(it) }

    /** 欠着的日期（今天以前、有计划但没打卡），从早到晚 */
    fun owedDates(d: StudyData, today: LocalDate = today()): List<LocalDate> =
        d.days.entries.mapNotNull { (k, v) ->
            val date = parse(k) ?: return@mapNotNull null
            if (date.isBefore(today) && v.tasks.isNotEmpty() && !isDone(v)) date else null
        }.sorted()

    fun mark(d: StudyData, date: LocalDate, today: LocalDate = today()): StudyDayMark {
        val day = day(d, date)
        return when {
            isDone(day) -> StudyDayMark.DONE
            date.isAfter(today) -> StudyDayMark.FUTURE
            date.isBefore(today) && day.tasks.isNotEmpty() -> StudyDayMark.OWED
            else -> StudyDayMark.NONE
        }
    }

    /** 本周一到周日 */
    fun thisWeek(today: LocalDate = today()): List<LocalDate> {
        val monday = today.minusDays((today.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
        return (0L..6L).map { monday.plusDays(it) }
    }

    /** 各科进度：已有的按顺序，缺的四科补 0 */
    fun progressList(d: StudyData): List<StudyProgress> {
        val known = d.progress
        val missing = SUBJECTS.filter { s -> known.none { it.subject == s } }.map { StudyProgress(it) }
        return known + missing
    }

    // ---------- 写 ----------

    fun setExamDate(date: LocalDate) {
        update { it.copy(examDate = date.toString()) }
    }

    /** 覆盖当天计划（保留当天的拍照打卡记录） */
    fun setPlan(note: String, tasks: List<StudyTask>, date: LocalDate = today()) {
        update { d ->
            val key = date.toString()
            val old = d.days[key] ?: StudyDay()
            d.copy(
                days = d.days + (key to old.copy(
                    note = note,
                    tasks = tasks.map { it.copy(done = false) },
                    planAt = System.currentTimeMillis(),
                ))
            )
        }
    }

    /** 勾选 / 取消勾选当天第 index 条（从 0 开始） */
    fun toggleTask(index: Int, date: LocalDate = today()) {
        update { d ->
            val key = date.toString()
            val old = d.days[key] ?: return@update d
            if (index !in old.tasks.indices) return@update d
            val tasks = old.tasks.mapIndexed { i, t -> if (i == index) t.copy(done = !t.done) else t }
            d.copy(days = d.days + (key to old.copy(tasks = tasks)))
        }
    }

    /** 划掉当天若干条（从 0 开始）。返回实际划掉的序号 */
    fun markDone(indices: List<Int>, date: LocalDate = today()): List<Int> {
        var changed = emptyList<Int>()
        update { d ->
            val key = date.toString()
            val old = d.days[key] ?: return@update d
            val valid = indices.filter { it in old.tasks.indices }.distinct()
            changed = valid
            if (valid.isEmpty()) return@update d
            val tasks = old.tasks.mapIndexed { i, t -> if (i in valid) t.copy(done = true) else t }
            d.copy(days = d.days + (key to old.copy(tasks = tasks)))
        }
        return changed
    }

    fun addCheckin(date: LocalDate = today()) {
        update { d ->
            val key = date.toString()
            val old = d.days[key] ?: StudyDay()
            d.copy(days = d.days + (key to old.copy(checkins = old.checkins + System.currentTimeMillis())))
        }
    }

    fun setProgress(subject: String, done: Int, total: Int, unit: String) {
        update { d ->
            val p = StudyProgress(subject.trim(), done.coerceAtLeast(0), total.coerceAtLeast(0), unit.trim())
            val idx = d.progress.indexOfFirst { it.subject == p.subject }
            val list = if (idx >= 0) d.progress.toMutableList().apply { this[idx] = p } else d.progress + p
            d.copy(progress = list)
        }
    }

    // ---------- 打卡照片 ----------

    /** 学习页发出的打卡照片：存在 files/upload/ 下，文件名以 study_ 开头。识图时据此走学习识图提示词 */
    fun isStudyImageUrl(url: String): Boolean =
        url.startsWith("file:") && url.substringAfterLast('/').startsWith(STUDY_IMAGE_PREFIX)

    /** 新建一个打卡照片文件（相机直接写进去） */
    fun newStudyImageFile(): File {
        val dir = File(appContext.filesDir, "upload").apply { if (!exists()) mkdirs() }
        return File(dir, "$STUDY_IMAGE_PREFIX${System.currentTimeMillis()}_${(1000..9999).random()}.jpg")
    }

    /** 把相册里选的图复制成打卡照片，返回 file: uri；失败返回 null */
    fun copyToStudyImage(src: Uri): Uri? = runCatching {
        val target = newStudyImageFile()
        appContext.contentResolver.openInputStream(src)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("open failed")
        if (target.length() <= 0L) error("empty")
        target.toUri()
    }.onFailure { Log.w(TAG, "copyToStudyImage failed", it) }.getOrNull()

    // ---------- 给模型 ----------

    const val STUDY_BG_MARK = "【背景·"

    /**
     * 今日学习状态：一行陈述，照经期背景的做法追加到 system 末尾（见 StudyContextTransformer）。
     * 今天没计划也没打卡时返回 null（不注入）。
     * 只写计数不写时刻、不列未完成内容：状态变化时才变，少破坏缓存，也不给他反复念叨的素材。
     */
    fun buildContext(name: String, today: LocalDate = today()): String? {
        val d = _data.value
        val day = day(d, today)
        if (day.tasks.isEmpty() && day.checkins.isEmpty()) return null
        val parts = mutableListOf<String>()
        parts += if (day.tasks.isNotEmpty()) "计划${day.tasks.size}条已完成${day.tasks.count { it.done }}条" else "今天还没定计划"
        parts += if (day.checkins.isNotEmpty()) "已拍照打卡" else "未拍照打卡"
        parts += "连续${streak(d, today)}天"
        val owed = owedDates(d, today).size
        if (owed > 0) parts += "欠${owed}天"
        val left = daysToExam(d, today)
        if (left >= 0) parts += "距考试${left}天"
        return "$STUDY_BG_MARK${name}的学习】" + parts.joinToString("，") + "。" +
            "这是背景，不要每句都提。只在她提到学习、早上还没定计划、或晚上还没打卡时提一次。"
    }
}
