/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.period

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.datastore.SettingsStore

/** 一次经期：start / end 为 ISO yyyy-MM-dd，end 为空表示进行中 */
@Serializable
data class PeriodRecord(
    val start: String,
    val end: String? = null,
)

/** 当前经期状态 */
sealed interface PeriodStatus {
    /** 褐色分泌物，可能快来了 */
    data class Spotting(val since: LocalDate, val expected: LocalDate?) : PeriodStatus
    /** 经期中 */
    data class InPeriod(val start: LocalDate, val day: Int, val expectedEnd: LocalDate) : PeriodStatus
    /** 刚结束（2 天内） */
    data class JustEnded(val start: LocalDate, val end: LocalDate, val next: LocalDate) : PeriodStatus
    /** 快到预计日（3 天内） */
    data class Upcoming(val next: LocalDate, val days: Int, val lastStart: LocalDate, val lastEnd: LocalDate?) : PeriodStatus
    /** 已过预计日还没来 */
    data class Late(val expected: LocalDate, val days: Int) : PeriodStatus
    /** 平常日子 */
    data class Normal(val next: LocalDate?) : PeriodStatus
    /** 没有任何记录 */
    data object None : PeriodStatus
}

object PeriodLogic {
    const val DEFAULT_LENGTH = 7
    const val DEFAULT_CYCLE = 28

    private fun parse(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun sorted(records: List<PeriodRecord>): List<PeriodRecord> =
        records.filter { parse(it.start) != null }.sortedBy { it.start }

    /** 平均经期天数：最近 3 次已结束的，默认 7 */
    fun avgLength(records: List<PeriodRecord>): Int {
        val lens = sorted(records).mapNotNull { r ->
            val s = parse(r.start) ?: return@mapNotNull null
            val e = parse(r.end) ?: return@mapNotNull null
            (ChronoUnit.DAYS.between(s, e).toInt() + 1).takeIf { it in 1..14 }
        }.takeLast(3)
        return if (lens.isEmpty()) DEFAULT_LENGTH else Math.round(lens.average()).toInt()
    }

    /** 平均周期：最近 3 个间隔（20~45 天内才算），默认 28 */
    fun avgCycle(records: List<PeriodRecord>): Int {
        val starts = sorted(records).mapNotNull { parse(it.start) }
        val gaps = starts.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
            .filter { it in 20..45 }.takeLast(3)
        return if (gaps.isEmpty()) DEFAULT_CYCLE else Math.round(gaps.average()).toInt()
    }

    /** 某次经期的实际或预计结束日 */
    fun endOf(r: PeriodRecord, records: List<PeriodRecord>): LocalDate {
        val s = parse(r.start)!!
        return parse(r.end) ?: s.plusDays((avgLength(records) - 1).toLong())
    }

    /** 下次预计开始日 */
    fun nextStart(records: List<PeriodRecord>): LocalDate? {
        val last = sorted(records).lastOrNull() ?: return null
        return parse(last.start)!!.plusDays(avgCycle(records).toLong())
    }

    fun status(display: DisplaySetting, today: LocalDate): PeriodStatus {
        val records = sorted(display.periodRecords)
        val spots = display.periodSpotting.mapNotNull { parse(it) }.filter { !it.isAfter(today) }
        val last = records.lastOrNull()
        val lastStart = parse(last?.start)
        // 进行中：没写结束日，且还没超过 14 天
        if (last != null && lastStart != null && last.end == null && !lastStart.isAfter(today)) {
            val day = ChronoUnit.DAYS.between(lastStart, today).toInt() + 1
            if (day <= 14) {
                return PeriodStatus.InPeriod(lastStart, day, endOf(last, records))
            }
        }
        if (last != null && lastStart != null && last.end != null) {
            val end = parse(last.end)!!
            val gap = ChronoUnit.DAYS.between(end, today).toInt()
            if (gap in 0..2 && !lastStart.isAfter(today)) {
                return PeriodStatus.JustEnded(lastStart, end, nextStart(records)!!)
            }
        }
        val next = nextStart(records)
        // 褐色：最近 5 天内有记录，且在上次经期结束之后
        val lastEnd = last?.let { endOf(it, records) }
        val recentSpot = spots.filter { ChronoUnit.DAYS.between(it, today) in 0..5 }
            .filter { lastEnd == null || it.isAfter(lastEnd) }
            .minOrNull()
        if (recentSpot != null) return PeriodStatus.Spotting(recentSpot, next)
        if (next == null) return PeriodStatus.None
        val until = ChronoUnit.DAYS.between(today, next).toInt()
        return when {
            until in 0..3 -> PeriodStatus.Upcoming(next, until, lastStart!!, parse(last?.end))
            until < 0 && -until <= 20 -> PeriodStatus.Late(next, -until)
            else -> PeriodStatus.Normal(next.takeIf { until > 0 })
        }
    }

    private fun md(d: LocalDate) = "${d.monthValue}月${d.dayOfMonth}日"

    /** 注入给 AI 的一段背景；平常日子和没记录时返回 null（不注入） */
    fun buildCard(display: DisplaySetting, today: LocalDate): String? {
        if (!display.periodEnabled) return null
        val name = display.userNickname.trim().ifEmpty { "宝宝" }
        val body = when (val s = status(display, today)) {
            is PeriodStatus.Spotting -> buildString {
                append("${md(s.since)}起有褐色分泌物，可能快来了，还没见血，不确定。")
                s.expected?.let { append("预计${md(it)}左右。") }
            }
            is PeriodStatus.InPeriod -> "经期第 ${s.day} 天，${md(s.start)}开始，预计${md(s.expectedEnd)}结束。"
            is PeriodStatus.JustEnded -> {
                val len = ChronoUnit.DAYS.between(s.start, s.end).toInt() + 1
                "这次经期已结束：${md(s.start)}至${md(s.end)}，共 $len 天。预计下次${md(s.next)}左右。"
            }
            is PeriodStatus.Upcoming -> buildString {
                append("不在经期。")
                s.lastEnd?.let { append("上次${md(s.lastStart)}至${md(it)}。") }
                append(if (s.days == 0) "预计今天来。" else "预计下次${md(s.next)}左右，还有 ${s.days} 天。")
            }
            is PeriodStatus.Late -> "不在经期。预计${md(s.expected)}来，已推迟 ${s.days} 天，还没记录。"
            else -> return null
        }
        return "<period_context>\n【背景·${name}的经期】$body\n" +
            "只是让你心里有数。不要主动提，不要在问候和道别里带上。她说不舒服、肚子疼、想吃冰的，或自己聊到时，再自然地用上。\n" +
            "</period_context>"
    }

    /** 页面上的一句状态 */
    fun statusTitle(s: PeriodStatus): Pair<String, String> = when (s) {
        is PeriodStatus.Spotting -> "可能快来了" to "${md(s.since)}起有褐色" + (s.expected?.let { " · 预计${md(it)}" } ?: "")
        is PeriodStatus.InPeriod -> "经期第 ${s.day} 天" to "${md(s.start)}开始 · 预计${md(s.expectedEnd)}结束"
        is PeriodStatus.JustEnded -> "刚结束" to "${md(s.start)}至${md(s.end)} · 预计下次${md(s.next)}"
        is PeriodStatus.Upcoming -> (if (s.days == 0) "预计今天来" else "还有 ${s.days} 天") to "预计${md(s.next)}"
        is PeriodStatus.Late -> "推迟 ${s.days} 天" to "原预计${md(s.expected)}"
        is PeriodStatus.Normal -> "不在经期" to (s.next?.let { "预计下次${md(it)}" } ?: "")
        PeriodStatus.None -> "还没有记录" to "来了点一下就行"
    }

    fun isInPeriod(s: PeriodStatus) = s is PeriodStatus.InPeriod

    // ---------- 修改 ----------

    /** 来了：有进行中的就改它的开始日，否则新开一条 */
    fun markStart(d: DisplaySetting, date: LocalDate): DisplaySetting {
        val list = sorted(d.periodRecords).toMutableList()
        val open = list.lastOrNull()?.takeIf { it.end == null }
        if (open != null) {
            list[list.lastIndex] = open.copy(start = date.toString())
        } else {
            // 日期落在已有某次经期内就不重复加
            if (list.any { r -> val s = parse(r.start)!!; !date.isBefore(s) && !date.isAfter(endOf(r, list)) }) return d
            list.add(PeriodRecord(start = date.toString()))
        }
        return d.copy(periodRecords = sorted(list))
    }

    /** 走了：给最近一次（开始日不晚于 date）写结束日 */
    fun markEnd(d: DisplaySetting, date: LocalDate): DisplaySetting {
        val list = sorted(d.periodRecords).toMutableList()
        val idx = list.indexOfLast { !parse(it.start)!!.isAfter(date) }
        if (idx < 0) return d
        list[idx] = list[idx].copy(end = date.toString())
        return d.copy(periodRecords = list)
    }

    fun markSpotting(d: DisplaySetting, date: LocalDate): DisplaySetting =
        d.copy(periodSpotting = (d.periodSpotting + date.toString()).distinct().sorted().takeLast(60))

    /** 取消某天：删掉包含这天的那次经期，以及这天的褐色记录 */
    fun clearDay(d: DisplaySetting, date: LocalDate): DisplaySetting {
        val list = sorted(d.periodRecords)
        val kept = list.filterNot { r -> val s = parse(r.start)!!; !date.isBefore(s) && !date.isAfter(endOf(r, list)) }
        return d.copy(
            periodRecords = kept,
            periodSpotting = d.periodSpotting.filter { it != date.toString() },
        )
    }

    /** 日历上某天的标记：2=经期 1=预测 3=褐色 0=无 */
    fun dayMark(d: DisplaySetting, date: LocalDate, today: LocalDate): Int {
        val list = sorted(d.periodRecords)
        for (r in list) {
            val s = parse(r.start)!!
            val e = endOf(r, list)
            if (!date.isBefore(s) && !date.isAfter(e)) {
                return if (r.end == null && date.isAfter(today)) 1 else 2
            }
        }
        if (date.toString() in d.periodSpotting) return 3
        val next = nextStart(list) ?: return 0
        if (date.isAfter(today)) {
            val len = avgLength(list).toLong()
            if (!date.isBefore(next) && date.isBefore(next.plusDays(len))) return 1
        }
        return 0
    }
}

const val RECORD_PERIOD_TOOL_NAME = "record_period"

/** 经期记录工具：助手自己判断后记录 */
fun createRecordPeriodTool(settingsStore: SettingsStore): Tool {
    val name = settingsStore.settingsFlow.value.displaySetting.userNickname.trim().ifEmpty { "宝宝" }
    return Tool(
        name = RECORD_PERIOD_TOOL_NAME,
        description = buildString {
            append("记录${name}的经期。你从她的话里判断她来了、走了、有褐色分泌物，或记录和她说的对不上时，自己决定记或改。")
            append("不确定就先不记，不要为了记录专门问她。记完不用告诉她「已记录」。")
            append("action：start 来了，end 走了，spotting 褐色，clear 取消某天的记录，view 只查看。date 不填就是今天（yyyy-MM-dd）。")
        },
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    putJsonObject("action") {
                        put("type", "string")
                        putJsonArray("enum") {
                            add(kotlinx.serialization.json.JsonPrimitive("start"))
                            add(kotlinx.serialization.json.JsonPrimitive("end"))
                            add(kotlinx.serialization.json.JsonPrimitive("spotting"))
                            add(kotlinx.serialization.json.JsonPrimitive("clear"))
                            add(kotlinx.serialization.json.JsonPrimitive("view"))
                        }
                    }
                    putJsonObject("date") {
                        put("type", "string")
                        put("description", "yyyy-MM-dd，不填为今天")
                    }
                },
                required = listOf("action")
            )
        },
        execute = { args ->
            val p = runCatching { args.jsonObject }.getOrNull()
            fun f(k: String): String? {
                val el = p?.get(k) ?: return null
                if (el is JsonNull) return null
                return runCatching { el.jsonPrimitive.contentOrNull }.getOrNull()?.trim()?.ifEmpty { null }
            }
            val today = LocalDate.now()
            val action = f("action") ?: "view"
            val date = f("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
            val result = runCatching {
                if (date.isAfter(today) && action != "view") error("不能记录未来的日期")
                if (action != "view") {
                    settingsStore.update { s ->
                        val d = s.displaySetting
                        s.copy(
                            displaySetting = when (action) {
                                "start" -> PeriodLogic.markStart(d, date)
                                "end" -> PeriodLogic.markEnd(d, date)
                                "spotting" -> PeriodLogic.markSpotting(d, date)
                                "clear" -> PeriodLogic.clearDay(d, date)
                                else -> d
                            }
                        )
                    }
                }
                val d = settingsStore.settingsFlow.value.displaySetting
                val (t, sub) = PeriodLogic.statusTitle(PeriodLogic.status(d, today))
                "$t。$sub"
            }
            listOf(UIMessagePart.Text(buildJsonObject {
                result.onSuccess {
                    put("success", true)
                    put("status", it)
                }.onFailure {
                    put("success", false)
                    put("error", it.message ?: "unknown error")
                }
            }.toString()))
        }
    )
}
