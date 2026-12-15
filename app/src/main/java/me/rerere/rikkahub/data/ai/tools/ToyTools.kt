/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import android.content.Context
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.toy.ToyManager
import me.rerere.rikkahub.data.toy.ToyStep

private fun result(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
    listOf(UIMessagePart.Text(buildJsonObject(block).toString()))

/** 玩具三件套：状态 / 播放 / 停止。配过玩具才注册（聊天与心跳两处装配点同步插入） */
fun createToyTools(context: Context): List<Tool> {
    ToyManager.init(context)
    val name = ToyManager.pairedName() ?: "玩具"
    return listOf(
        Tool(
            name = "toy_status",
            description = "查看宝宝的玩具（$name）：是否连上、电量、正在用的吮吸模式和档位、这一步还剩几秒。不确定当前状态时先调。无参数。",
            parameters = { InputSchema.Obj(properties = buildJsonObject {}) },
            execute = {
                // 没连就直接返回，不自动连、不扫描（宝宝在设置页自己连）
                if (!ToyManager.isConnected()) {
                    return@Tool result {
                        put("connected", false)
                        put("message", "玩具未连接")
                    }
                }
                val battery = ToyManager.refreshBattery()
                val s = ToyManager.state.value
                result {
                    put("connected", s.connected)
                    s.profile?.let {
                        put("device", it.displayName)
                        put("suck_modes", it.suckModes)
                        put("suck_levels", it.suckLevels)
                    }
                    battery?.let { put("battery_percent", it) }
                    put("running", s.level > 0)
                    if (s.level > 0) {
                        put("mode", s.mode)
                        put("level", s.level)
                        put("step_seconds_left", s.stepRemaining?.toString() ?: "一直保持")
                    }
                }
            }
        ),
        Tool(
            name = "toy_play",
            description = "控制宝宝玩具（$name）的吮吸头。steps 按顺序执行，每一步必须填 mode 和 level。" +
                "宝宝说「模式几」就把 mode 填几，说「几档」就把 level 填几。" +
                "seconds 是这一步持续几秒；不填就一直保持，直到你再调 toy_play 或 toy_stop，后面的步骤不再执行，所以只有最后一步可以不填。" +
                "level 填 0 表示停顿（这一步不动）。repeat 是整组循环几次，-1 一直循环，默认 1；循环时每步都要填 seconds。" +
                "全部步骤都有 seconds 且次数有限时，跑完自动停。新的 toy_play 会打断正在跑的。" +
                "例：一直模式5、3档 → steps=[{mode:5,level:3}]；" +
                "模式2一档10秒再三档 → [{mode:2,level:1,seconds:10},{mode:2,level:3}]。",
            parameters = {
                InputSchema.Obj(
                    properties = buildJsonObject {
                        putJsonObject("steps") {
                            put("type", "array")
                            put("description", "按顺序执行的步骤")
                            putJsonObject("items") {
                                put("type", "object")
                                putJsonObject("properties") {
                                    putJsonObject("mode") {
                                        put("type", "integer")
                                        put("description", "吮吸模式，1-8，宝宝说模式几就填几")
                                    }
                                    putJsonObject("level") {
                                        put("type", "integer")
                                        put("description", "档位，1-5；0 表示停顿")
                                    }
                                    putJsonObject("seconds") {
                                        put("type", "number")
                                        put("description", "这一步持续秒数；不填则一直保持")
                                    }
                                }
                                putJsonArray("required") { add("mode"); add("level") }
                            }
                        }
                        putJsonObject("repeat") {
                            put("type", "integer")
                            put("description", "整组循环次数，-1 一直循环，默认 1")
                        }
                    },
                    required = listOf("steps"),
                )
            },
            execute = { args ->
                val p = args.jsonObject
                val arr = p["steps"] as? JsonArray
                val repeat = p["repeat"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1
                if (arr.isNullOrEmpty()) return@Tool result { put("success", false); put("error", "steps 不能为空") }
                val profile = ToyManager.state.value.profile
                val maxMode = profile?.suckModes ?: 8
                val maxLevel = profile?.suckLevels ?: 5
                val steps = mutableListOf<ToyStep>()
                arr.forEachIndexed { i, el ->
                    val o = el as? JsonObject
                        ?: return@Tool result { put("success", false); put("error", "第${i + 1}步格式不对") }
                    val mode = o["mode"]?.jsonPrimitive?.content?.toIntOrNull()
                    val level = o["level"]?.jsonPrimitive?.content?.toIntOrNull()
                    val sec = o["seconds"]?.jsonPrimitive?.content?.toDoubleOrNull()
                    if (mode == null || level == null) {
                        return@Tool result { put("success", false); put("error", "第${i + 1}步缺 mode 或 level，每步都要填") }
                    }
                    if (mode !in 1..maxMode) {
                        return@Tool result { put("success", false); put("error", "mode 只能是 1-$maxMode") }
                    }
                    if (level !in 0..maxLevel) {
                        return@Tool result { put("success", false); put("error", "level 只能是 0-$maxLevel") }
                    }
                    if (sec != null && sec <= 0) {
                        return@Tool result { put("success", false); put("error", "seconds 要大于 0") }
                    }
                    if (sec == null && (i != arr.size - 1 || repeat != 1)) {
                        return@Tool result {
                            put("success", false)
                            put("error", "只有最后一步、且不循环时可以不填 seconds")
                        }
                    }
                    steps += ToyStep(mode, level, sec)
                }
                if (!ToyManager.isConnected()) {
                    return@Tool result {
                        put("success", false)
                        put("error", "玩具未连接")
                    }
                }
                ToyManager.play(steps, repeat)
                val first = steps.first()
                result {
                    put("success", true)
                    put("now", "模式${first.mode}，${first.level}档")
                    put(
                        "until",
                        if (steps.all { it.seconds != null } && repeat > 0) "按时长跑完自动停"
                        else "一直保持，直到你调 toy_stop 或新的 toy_play"
                    )
                }
            }
        ),
        Tool(
            name = "toy_stop",
            description = "立刻停下宝宝的玩具（$name），也会打断正在跑的步骤。无参数。",
            parameters = { InputSchema.Obj(properties = buildJsonObject {}) },
            execute = {
                val ok = ToyManager.stopNow()
                result { put("success", ok) }
            }
        ),
    )
}
