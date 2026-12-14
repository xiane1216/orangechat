/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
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
import me.rerere.rikkahub.data.study.StudyManager
import me.rerere.rikkahub.data.study.StudyTask

private fun studyResult(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
    listOf(UIMessagePart.Text(buildJsonObject(block).toString()))

private fun JsonElement?.str(): String? {
    if (this == null || this is JsonNull) return null
    return runCatching { jsonPrimitive.contentOrNull }.getOrNull()?.trim()?.ifEmpty { null }
}

/** 数组参数：有的模型会把数组写成字符串，这里兼容一下 */
private fun JsonElement?.asArray(): JsonArray? = when (this) {
    is JsonArray -> this
    is JsonPrimitive -> runCatching { Json.parseToJsonElement(content) as? JsonArray }.getOrNull()
    else -> null
}

/** 学习工具：定计划 / 看状态 / 划掉 / 更新进度。始终注册（聊天与心跳两处装配点同步插入） */
fun createStudyTools(): List<Tool> = listOf(
    Tool(
        name = "set_study_plan",
        description = "给宝宝定今天的学习计划，会覆盖今天原有的计划（今天的拍照打卡记录保留，勾选清零）。" +
            "note 是你对今天的一句交代，会显示在她的学习页上；tasks 是今天的任务，建议 2 到 4 条，" +
            "每条 subject 填科目（语文 / 数学 / 英语 / 职测），text 写具体做什么、做多少，例如「集合与函数例题 10 道」。" +
            "定完不用把任务原样复述给她。",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    putJsonObject("note") {
                        put("type", "string")
                        put("description", "对今天计划的一句交代")
                    }
                    putJsonObject("tasks") {
                        put("type", "array")
                        put("description", "今天的任务，2 到 4 条")
                        putJsonObject("items") {
                            put("type", "object")
                            putJsonObject("properties") {
                                putJsonObject("subject") {
                                    put("type", "string")
                                    put("description", "科目：语文 / 数学 / 英语 / 职测")
                                }
                                putJsonObject("text") {
                                    put("type", "string")
                                    put("description", "具体任务")
                                }
                            }
                            putJsonArray("required") { add("subject"); add("text") }
                        }
                    }
                },
                required = listOf("tasks"),
            )
        },
        execute = { args ->
            val p = runCatching { args.jsonObject }.getOrNull()
            val note = p?.get("note").str() ?: ""
            val arr = p?.get("tasks").asArray()
            if (arr.isNullOrEmpty()) {
                return@Tool studyResult { put("success", false); put("error", "tasks 不能为空") }
            }
            val tasks = arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val text = o["text"].str() ?: return@mapNotNull null
                StudyTask(subject = o["subject"].str() ?: "", text = text)
            }
            if (tasks.isEmpty()) {
                return@Tool studyResult { put("success", false); put("error", "每条任务都要有 subject 和 text") }
            }
            StudyManager.setPlan(note, tasks)
            studyResult {
                put("success", true)
                put("task_count", tasks.size)
            }
        }
    ),
    Tool(
        name = "study_status",
        description = "查看宝宝的学习情况：今天的计划和每条是否已勾选（index 从 1 开始）、今天是否已拍照打卡、" +
            "连续打卡天数、累计打卡天数、欠着的日期（以前有计划但没打卡的日子）、各科进度、距考试天数。" +
            "打卡的算法：当天拍过照打卡，或当天任务全部划掉。无参数。",
        parameters = { InputSchema.Obj(properties = buildJsonObject {}) },
        execute = {
            val d = StudyManager.data.value
            val today = StudyManager.today()
            val day = StudyManager.day(d, today)
            studyResult {
                put("today", today.toString())
                put("note", day.note)
                putJsonArray("tasks") {
                    day.tasks.forEachIndexed { i, t ->
                        addJsonObject {
                            put("index", i + 1)
                            put("subject", t.subject)
                            put("text", t.text)
                            put("done", t.done)
                        }
                    }
                }
                put("photo_checked_in_today", day.checkins.isNotEmpty())
                put("photo_count_today", day.checkins.size)
                put("today_done", StudyManager.isDone(day))
                put("streak_days", StudyManager.streak(d, today))
                put("total_days", StudyManager.totalDays(d))
                putJsonArray("owed_dates") {
                    StudyManager.owedDates(d, today).forEach { add(it.toString()) }
                }
                putJsonArray("progress") {
                    d.progress.forEach { pr ->
                        addJsonObject {
                            put("subject", pr.subject)
                            put("done", pr.done)
                            put("total", pr.total)
                            put("unit", pr.unit)
                        }
                    }
                }
                put("exam_date", StudyManager.examDate(d).toString())
                put("days_to_exam", StudyManager.daysToExam(d, today))
            }
        }
    ),
    Tool(
        name = "mark_study_done",
        description = "把宝宝今天计划里的任务划掉（标记完成）。indices 填任务序号，从 1 开始，和 study_status 里的 index 一致。" +
            "看到她的打卡照片或她说做完了，你确认后再划。",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    putJsonObject("indices") {
                        put("type", "array")
                        put("description", "要划掉的任务序号，从 1 开始")
                        putJsonObject("items") { put("type", "integer") }
                    }
                },
                required = listOf("indices"),
            )
        },
        execute = { args ->
            val p = runCatching { args.jsonObject }.getOrNull()
            val arr = p?.get("indices").asArray()
            val idx = arr?.mapNotNull { it.str()?.toDoubleOrNull()?.toInt() } ?: emptyList()
            if (idx.isEmpty()) {
                return@Tool studyResult { put("success", false); put("error", "indices 不能为空") }
            }
            val day = StudyManager.day(StudyManager.data.value, StudyManager.today())
            if (day.tasks.isEmpty()) {
                return@Tool studyResult { put("success", false); put("error", "今天还没有计划") }
            }
            val done = StudyManager.markDone(idx.map { it - 1 })
            val after = StudyManager.day(StudyManager.data.value, StudyManager.today())
            studyResult {
                put("success", done.isNotEmpty())
                if (done.isEmpty()) put("error", "序号不对，今天共 ${after.tasks.size} 条")
                putJsonArray("marked") { done.forEach { add(it + 1) } }
                put("done_count", after.tasks.count { it.done })
                put("task_count", after.tasks.size)
            }
        }
    ),
    Tool(
        name = "set_study_progress",
        description = "更新宝宝某一科的总进度条，例如数学 4 / 20 章、英语 60 / 600 词。" +
            "subject 科目，done 已完成数量，total 总量，unit 单位（章、词、套、页等）。同一科再调会覆盖。",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    putJsonObject("subject") {
                        put("type", "string")
                        put("description", "科目：语文 / 数学 / 英语 / 职测")
                    }
                    putJsonObject("done") {
                        put("type", "integer")
                        put("description", "已完成数量")
                    }
                    putJsonObject("total") {
                        put("type", "integer")
                        put("description", "总量")
                    }
                    putJsonObject("unit") {
                        put("type", "string")
                        put("description", "单位，例如 章、词、套")
                    }
                },
                required = listOf("subject", "done", "total"),
            )
        },
        execute = { args ->
            val p = runCatching { args.jsonObject }.getOrNull()
            val subject = p?.get("subject").str()
            val done = p?.get("done").str()?.toDoubleOrNull()?.toInt()
            val total = p?.get("total").str()?.toDoubleOrNull()?.toInt()
            val unit = p?.get("unit").str() ?: ""
            if (subject == null || done == null || total == null) {
                return@Tool studyResult { put("success", false); put("error", "subject、done、total 都要填") }
            }
            if (total <= 0) {
                return@Tool studyResult { put("success", false); put("error", "total 要大于 0") }
            }
            StudyManager.setProgress(subject, done.coerceAtMost(total), total, unit)
            studyResult {
                put("success", true)
                put("progress", "$subject ${done.coerceAtMost(total)} / $total $unit".trim())
            }
        }
    ),
)
