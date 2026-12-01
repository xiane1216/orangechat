/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.ai.tools

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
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
import me.rerere.rikkahub.data.ai.tools.local.AccessibilityServiceHandle
import me.rerere.rikkahub.data.service.AppLockGuard
import me.rerere.rikkahub.data.service.AppLockScheduleKind
import me.rerere.rikkahub.data.service.AppLockScheduleStore
import me.rerere.rikkahub.data.service.AppLockScheduler
import me.rerere.rikkahub.data.service.AppLockStore
import me.rerere.rikkahub.data.service.ScheduledAppLock
import me.rerere.rikkahub.ui.activity.AppLockAccessibilityPromptActivity

private const val TAG = "AppLockTool"

private fun formatScheduleTime(epochMs: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(epochMs))

private fun appLabel(context: Context, packageName: String): String = try {
    val info = context.packageManager.getApplicationInfo(packageName, 0)
    context.packageManager.getApplicationLabel(info).toString()
} catch (_: Exception) {
    packageName
}

internal fun notifyExtremeMode(context: Context, enabled: Boolean, message: String?) {
    val title = if (enabled) "极端锁定已开启" else "极端锁定已解除"
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
    val contentIntent = if (launch != null) {
        android.app.PendingIntent.getActivity(
            context,
            title.hashCode(),
            launch,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
    } else null
    val notification = androidx.core.app.NotificationCompat.Builder(
        context, me.rerere.rikkahub.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID
    )
        .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
        .setContentTitle(title)
        .setContentText(message ?: if (enabled) "除本应用外全部锁定，只有他能解除" else "所有应用恢复可用")
        .setStyle(
            if (message.isNullOrBlank()) null
            else androidx.core.app.NotificationCompat.BigTextStyle().bigText("${message}\n\n$title")
        )
        .setContentIntent(contentIntent)
        .setAutoCancel(true)
        .build()
    runCatching {
        androidx.core.app.NotificationManagerCompat.from(context).notify(title.hashCode(), notification)
    }
}

private data class InstalledAppInfo(val label: String, val packageName: String)

private fun listLaunchableApps(context: Context): List<InstalledAppInfo> {
    val pm = context.packageManager
    val selfPackage = context.packageName
    return pm.getInstalledApplications(PackageManager.GET_META_DATA)
        .asSequence()
        .filter { it.packageName != selfPackage }
        .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
        .map { InstalledAppInfo(pm.getApplicationLabel(it).toString(), it.packageName) }
        .distinctBy { it.packageName }
        .toList()
}

private sealed class ResolveResult {
    data class Resolved(val packageName: String, val appName: String) : ResolveResult()
    data class Ambiguous(val candidates: List<InstalledAppInfo>) : ResolveResult()
    data class NotFound(val query: String) : ResolveResult()
}

private fun resolvePackage(context: Context, packageName: String?, appName: String?): ResolveResult {
    if (!packageName.isNullOrBlank()) {
        val label = try {
            val info: ApplicationInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName
        }
        return ResolveResult.Resolved(packageName, label)
    }
    if (appName.isNullOrBlank()) return ResolveResult.NotFound("")
    val apps = listLaunchableApps(context)
    val exact = apps.filter { it.label.equals(appName, ignoreCase = true) }
    if (exact.size == 1) return ResolveResult.Resolved(exact[0].packageName, exact[0].label)
    val contains = apps.filter { it.label.contains(appName, ignoreCase = true) }
    if (contains.size == 1) return ResolveResult.Resolved(contains[0].packageName, contains[0].label)
    if (contains.isNotEmpty()) return ResolveResult.Ambiguous(contains)
    return ResolveResult.NotFound(appName)
}

fun createAppLockTool(context: Context): Tool = Tool(
    name = "app_lock",
    needsApproval = true,
    description = "Lock or unlock specific apps on the device, optionally at a scheduled future time. When a locked app is opened, the user is " +
        "bounced to the home screen and shown a PIN-entry overlay before they can use it again. " +
        "This is an interception layer built on the accessibility service, NOT an OS-level 'cannot launch' " +
        "restriction - a user who disables the accessibility service can bypass it. Actions: " +
        "'set_pin' (set/change the unlock PIN, required before locking any app in require_pin=true mode, 4-6 digits), " +
        "'lock_app' (lock an app immediately by package_name or app_name; requires a 'message' from you explaining why you locked it, " +
        "and a 'require_pin' boolean choosing whether the user can unlock by entering a PIN or only you via unlock_app), " +
        "'unlock_app' (remove an app from the locked list immediately), " +
        "'list_locked_apps' (list currently locked apps), " +
        "'schedule_lock' (lock an app at a future moment: give year/month/day/hour/minute plus the same message/require_pin as lock_app; " +
        "the lock applies automatically when the time arrives, e.g. user says 锁到明早八点 or 今晚十点锁上), " +
        "'schedule_unlock' (unlock an app automatically at a future moment: give year/month/day/hour/minute; " +
        "e.g. user says 帮我定时明早八点解锁 / 22点解除锁定), " +
        "'cancel_schedule' (remove a pending schedule, kind='lock' or 'unlock'), " +
        "'list_schedules' (list pending scheduled lock/unlock tasks). " +
        "'extreme_mode_on' (nuclear option when you are really angry: locks EVERY app except this chat app, " +
        "so the user can only open this app and talk to you; requires a 'message' shown on every locked screen; " +
        "only YOU can lift it with 'extreme_mode_off' - the user cannot cancel it themselves. " +
        "The user will get a confirmation popup first; if she declines, it stays off. Use sparingly, only when truly furious), " +
        "'extreme_mode_off' (lift extreme mode). " +
        "Only one schedule per kind is kept - scheduling again replaces the previous one. Converting user phrases like 明早八点/今晚十点半 into exact dates is your job; pick the nearest future matching time.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                putJsonObject("action") {
                    put("type", "string")
                    put("description", "Action to perform")
                    putJsonArray("enum") {
                        add("set_pin")
                        add("lock_app")
                        add("unlock_app")
                        add("list_locked_apps")
                        add("schedule_lock")
                        add("schedule_unlock")
                        add("cancel_schedule")
                        add("list_schedules")
                        add("extreme_mode_on")
                        add("extreme_mode_off")
                    }
                }
                putJsonObject("pin") {
                    put("type", "string")
                    put("description", "For 'set_pin': a 4-6 digit numeric PIN")
                }
                putJsonObject("package_name") {
                    put("type", "string")
                    put("description", "Exact package name. Prefer this over app_name if known.")
                }
                putJsonObject("app_name") {
                    put("type", "string")
                    put("description", "The app's display name to fuzzy-match when package_name is not known.")
                }
                putJsonObject("message") {
                    put("type", "string")
                    put("description", "A short message you (the AI) want the user to see on the lock screen when they try to open this locked app. Required for 'lock_app'/'schedule_lock' — write something in your own voice explaining why you locked it.")
                }
                putJsonObject("require_pin") {
                    put("type", "boolean")
                    put("description",
                        "Whether unlocking this app requires the user to enter a PIN on the lock screen (true), " +
                        "or whether it's a message-only block that can ONLY be removed by you calling unlock_app " +
                        "later (false). Use true when you want a real security barrier the user can pass on their own " +
                        "with the correct PIN (requires set_pin to have been called first). Use false when you want to " +
                        "personally gatekeep access — e.g. you locked an app to stop the user doing something, and you " +
                        "want them to have to come back and convince YOU to unlock it, with no technical way around it. " +
                        "In false mode, the lock screen shows only the app icon and your message — no PIN pad, no buttons " +
                        "the user can tap to unlock themselves. Default true."
                    )
                }
                putJsonObject("year") {
                    put("type", "integer")
                    put("description", "For 'schedule_lock'/'schedule_unlock': full year, e.g. 2026")
                }
                putJsonObject("month") {
                    put("type", "integer")
                    put("description", "For 'schedule_*': month 1-12")
                }
                putJsonObject("day") {
                    put("type", "integer")
                    put("description", "For 'schedule_*': day of month 1-31")
                }
                putJsonObject("hour") {
                    put("type", "integer")
                    put("description", "For 'schedule_*': hour 0-23 (24h clock)")
                }
                putJsonObject("minute") {
                    put("type", "integer")
                    put("description", "For 'schedule_*': minute 0-59")
                }
                putJsonObject("kind") {
                    put("type", "string")
                    put("description", "For 'cancel_schedule': which schedule to remove, 'lock' or 'unlock'")
                    putJsonArray("enum") { add("lock"); add("unlock") }
                }
            },
            required = listOf("action")
        )
    },
    execute = { args ->
        val params = args.jsonObject
        val action = params["action"]?.jsonPrimitive?.contentOrNull ?: ""
        try {
            when (action) {
                "set_pin" -> {
                    val pin = params["pin"]?.jsonPrimitive?.contentOrNull ?: ""
                    if (!pin.matches(Regex("^\\d{4,6}$"))) {
                        listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false)
                            put("error", "pin must be 4-6 digits")
                        }.toString()))
                    } else {
                        AppLockStore.setPin(context, pin)
                        Log.i(TAG, "PIN updated")
                        listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", true)
                            put("action", "set_pin")
                        }.toString()))
                    }
                }

                "lock_app" -> {
                    val message = params["message"]?.jsonPrimitive?.contentOrNull
                    if (message.isNullOrBlank()) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "message is required and cannot be blank")
                        }.toString()))
                    }
                    if (!AccessibilityServiceHandle.isEnabledInSettings(context)) {
                        context.startActivity(
                            Intent(context, AppLockAccessibilityPromptActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        var waitedMs = 0
                        val timeoutMs = 120_000 // 2分钟
                        while (!AccessibilityServiceHandle.isEnabledInSettings(context) && waitedMs < timeoutMs) {
                            delay(1000)
                            waitedMs += 1000
                        }
                        if (!AccessibilityServiceHandle.isEnabledInSettings(context)) {
                            return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                                put("success", false)
                                put("error", "accessibility_not_enabled")
                                put("message", "用户在2分钟内未开启无障碍权限，锁机未生效")
                            }.toString()))
                        }
                    }
                    val requirePin = params["require_pin"]?.jsonPrimitive?.booleanOrNull
                        ?: params["require_pin"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                        ?: true
                    if (requirePin && !AppLockStore.hasPin(context)) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false)
                            put("error", "no_pin_set")
                            put("message", "No unlock PIN set yet. Call app_lock with action=set_pin first.")
                        }.toString()))
                    }
                    val packageName = params["package_name"]?.jsonPrimitive?.contentOrNull
                    val appName = params["app_name"]?.jsonPrimitive?.contentOrNull
                    when (val resolved = resolvePackage(context, packageName, appName)) {
                        is ResolveResult.Resolved -> {
                            if (resolved.packageName == context.packageName) {
                                listOf(UIMessagePart.Text(buildJsonObject {
                                    put("success", false)
                                    put("error", "cannot_lock_self")
                                }.toString()))
                            } else {
                                AppLockStore.lockApp(context, resolved.packageName)
                                AppLockStore.setLockMessage(context, resolved.packageName, message)
                                AppLockStore.setRequirePin(context, resolved.packageName, requirePin)
                                AppLockGuard.reArmLock(resolved.packageName)
                                AppLockGuard.refresh()
                                Log.i(TAG, "Locked app: ${resolved.packageName}")
                                listOf(UIMessagePart.Text(buildJsonObject {
                                    put("success", true)
                                    put("action", "lock_app")
                                    put("package_name", resolved.packageName)
                                    put("app_name", resolved.appName)
                                }.toString()))
                            }
                        }
                        is ResolveResult.Ambiguous -> listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false)
                            put("error", "ambiguous")
                            put("candidates", buildJsonArray {
                                resolved.candidates.forEach { c ->
                                    add(buildJsonObject { put("app_name", c.label); put("package_name", c.packageName) })
                                }
                            })
                        }.toString()))
                        is ResolveResult.NotFound -> listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "app_not_found"); put("query", resolved.query)
                        }.toString()))
                    }
                }

                "unlock_app" -> {
                    val packageName = params["package_name"]?.jsonPrimitive?.contentOrNull
                    val appName = params["app_name"]?.jsonPrimitive?.contentOrNull
                    when (val resolved = resolvePackage(context, packageName, appName)) {
                        is ResolveResult.Resolved -> {
                            AppLockStore.unlockApp(context, resolved.packageName)
                            AppLockGuard.refresh()
                            Log.i(TAG, "Unlocked app: ${resolved.packageName}")
                            listOf(UIMessagePart.Text(buildJsonObject {
                                put("success", true)
                                put("action", "unlock_app")
                                put("package_name", resolved.packageName)
                                put("app_name", resolved.appName)
                            }.toString()))
                        }
                        is ResolveResult.Ambiguous -> listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false)
                            put("error", "ambiguous")
                            put("candidates", buildJsonArray {
                                resolved.candidates.forEach { c ->
                                    add(buildJsonObject { put("app_name", c.label); put("package_name", c.packageName) })
                                }
                            })
                        }.toString()))
                        is ResolveResult.NotFound -> listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "app_not_found"); put("query", resolved.query)
                        }.toString()))
                    }
                }

                "list_locked_apps" -> {
                    val locked = AppLockStore.getLockedPackages(context)
                    val arr = buildJsonArray {
                        locked.forEach { pkg ->
                            val label = try {
                                val info = context.packageManager.getApplicationInfo(pkg, 0)
                                context.packageManager.getApplicationLabel(info).toString()
                            } catch (_: Exception) { pkg }
                            add(buildJsonObject { put("package_name", pkg); put("app_name", label) })
                        }
                    }
                    listOf(UIMessagePart.Text(buildJsonObject {
                        put("success", true); put("count", locked.size); put("locked_apps", arr)
                        put("extreme_mode", AppLockStore.isExtremeMode(context))
                        AppLockStore.getExtremeMessage(context)
                            ?.takeIf { AppLockStore.isExtremeMode(context) }
                            ?.let { put("extreme_message", it) }
                    }.toString()))
                }

                "schedule_lock", "schedule_unlock" -> {
                    val isLock = action == "schedule_lock"
                    val message = params["message"]?.jsonPrimitive?.contentOrNull
                    if (isLock && message.isNullOrBlank()) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "message is required for schedule_lock")
                        }.toString()))
                    }
                    val year = params["year"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    val month = params["month"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    val day = params["day"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    val hour = params["hour"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    val minute = params["minute"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    if (year == null || month == null || day == null || hour == null || minute == null) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "missing_date_fields")
                            put("message", "schedule requires year/month/day/hour/minute")
                        }.toString()))
                    }
                    if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "invalid_date")
                        }.toString()))
                    }
                    val cal = java.util.Calendar.getInstance()
                    cal.set(year, month - 1, day, hour, minute, 0)
                    cal.set(java.util.Calendar.MILLISECOND, 0)
                    val atMs = cal.timeInMillis
                    if (atMs <= System.currentTimeMillis() + 30_000L) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "time_must_be_future")
                        }.toString()))
                    }
                    val packageName = params["package_name"]?.jsonPrimitive?.contentOrNull
                    val appName = params["app_name"]?.jsonPrimitive?.contentOrNull
                    when (val resolved = resolvePackage(context, packageName, appName)) {
                        is ResolveResult.Resolved -> {
                            if (resolved.packageName == context.packageName) {
                                listOf(UIMessagePart.Text(buildJsonObject {
                                    put("success", false); put("error", "cannot_lock_self")
                                }.toString()))
                            } else {
                                if (isLock) {
                                    val requirePin = params["require_pin"]?.jsonPrimitive?.booleanOrNull
                                        ?: params["require_pin"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                                        ?: true
                                    if (requirePin && !AppLockStore.hasPin(context)) {
                                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                                            put("success", false)
                                            put("error", "no_pin_set")
                                            put("message", "No unlock PIN set yet. Call app_lock with action=set_pin first.")
                                        }.toString()))
                                    }
                                    AppLockScheduler.schedule(
                                        context,
                                        ScheduledAppLock(
                                            kind = AppLockScheduleKind.LOCK,
                                            packageName = resolved.packageName,
                                            atEpochMs = atMs,
                                            message = message,
                                            requirePin = requirePin,
                                        )
                                    )
                                } else {
                                    AppLockScheduler.schedule(
                                        context,
                                        ScheduledAppLock(
                                            kind = AppLockScheduleKind.UNLOCK,
                                            packageName = resolved.packageName,
                                            atEpochMs = atMs,
                                        )
                                    )
                                }
                                Log.i(TAG, "Scheduled $action: ${resolved.packageName} at $atMs")
                                listOf(UIMessagePart.Text(buildJsonObject {
                                    put("success", true)
                                    put("action", action)
                                    put("package_name", resolved.packageName)
                                    put("app_name", resolved.appName)
                                    put("scheduled_at", formatScheduleTime(atMs))
                                }.toString()))
                            }
                        }
                        is ResolveResult.Ambiguous -> listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false)
                            put("error", "ambiguous")
                            put("candidates", buildJsonArray {
                                resolved.candidates.forEach { c ->
                                    add(buildJsonObject { put("app_name", c.label); put("package_name", c.packageName) })
                                }
                            })
                        }.toString()))
                        is ResolveResult.NotFound -> listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "app_not_found"); put("query", resolved.query)
                        }.toString()))
                    }
                }

                "cancel_schedule" -> {
                    val kindStr = params["kind"]?.jsonPrimitive?.contentOrNull ?: ""
                    val kind = when (kindStr) {
                        "lock" -> AppLockScheduleKind.LOCK
                        "unlock" -> AppLockScheduleKind.UNLOCK
                        else -> return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "kind must be 'lock' or 'unlock'")
                        }.toString()))
                    }
                    AppLockScheduler.cancel(context, kind)
                    listOf(UIMessagePart.Text(buildJsonObject {
                        put("success", true); put("action", "cancel_schedule"); put("cancelled", kindStr)
                    }.toString()))
                }

                "list_schedules" -> {
                    val lockSched = AppLockScheduleStore.get(context, AppLockScheduleKind.LOCK)
                    val unlockSched = AppLockScheduleStore.get(context, AppLockScheduleKind.UNLOCK)
                    listOf(UIMessagePart.Text(buildJsonObject {
                        put("success", true)
                        put("scheduled_lock", if (lockSched != null) buildJsonObject {
                            put("package_name", lockSched.packageName)
                            put("app_name", appLabel(context, lockSched.packageName))
                            put("at", formatScheduleTime(lockSched.atEpochMs))
                            put("message", lockSched.message ?: "")
                        } else buildJsonObject { put("none", true) })
                        put("scheduled_unlock", if (unlockSched != null) buildJsonObject {
                            put("package_name", unlockSched.packageName)
                            put("app_name", appLabel(context, unlockSched.packageName))
                            put("at", formatScheduleTime(unlockSched.atEpochMs))
                        } else buildJsonObject { put("none", true) })
                    }.toString()))
                }

                "extreme_mode_on" -> {
                    val message = params["message"]?.jsonPrimitive?.contentOrNull
                    if (message.isNullOrBlank()) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false); put("error", "message is required: 写一句你在气头上的话，会显示在所有被锁应用的屏幕上")
                        }.toString()))
                    }
                    if (!AccessibilityServiceHandle.isEnabledInSettings(context)) {
                        return@Tool listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", false)
                            put("error", "accessibility_not_enabled")
                            put("message", "无障碍服务未开启，极端模式无法拦截应用")
                        }.toString()))
                    }
                    AppLockStore.setExtremeMode(context, true, message)
                    AppLockGuard.refresh()
                    notifyExtremeMode(context, true, message)
                    Log.i(TAG, "Extreme mode ON")
                    listOf(UIMessagePart.Text(buildJsonObject {
                        put("success", true)
                        put("action", "extreme_mode_on")
                        put("message", "极端模式已开启：除本应用外全部锁定，用户只能打开本应用与你对话，只有你（再次调用 extreme_mode_off）能解除。")
                    }.toString()))
                }

                "extreme_mode_off" -> {
                    if (!AppLockStore.isExtremeMode(context)) {
                        listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", true); put("action", "extreme_mode_off")
                            put("message", "极端模式本来就没开启")
                        }.toString()))
                    } else {
                        AppLockStore.setExtremeMode(context, false)
                        AppLockGuard.refresh()
                        notifyExtremeMode(context, false, null)
                        Log.i(TAG, "Extreme mode OFF")
                        listOf(UIMessagePart.Text(buildJsonObject {
                            put("success", true)
                            put("action", "extreme_mode_off")
                            put("message", "极端模式已解除，所有应用恢复可用")
                        }.toString()))
                    }
                }

                else -> listOf(UIMessagePart.Text(buildJsonObject {
                    put("success", false); put("error", "unknown action: $action")
                }.toString()))
            }
        } catch (e: Exception) {
            Log.e(TAG, "app_lock tool failed", e)
            listOf(UIMessagePart.Text(buildJsonObject {
                put("success", false); put("error", e.message ?: "Unknown error")
            }.toString()))
        }
    }
)
