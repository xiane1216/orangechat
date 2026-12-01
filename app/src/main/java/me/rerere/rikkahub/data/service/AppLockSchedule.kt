/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import me.rerere.rikkahub.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID
import java.util.Calendar

/**
 * 应用锁 AI 定时: AI 可设置未来某个时间点自动锁定/解锁指定应用.
 *
 * - 每类 (定时上锁 / 定时解锁) 同时只保留一个任务, 新设置覆盖旧设置
 * - AlarmManager 精确闹钟触发, 进程被杀不影响; 设备重启后由 BootReceiver 重新注册
 * - 到点执行后发一条通知告知用户, 任务自动清除
 */
enum class AppLockScheduleKind {
    LOCK,
    UNLOCK,
}

data class ScheduledAppLock(
    val kind: AppLockScheduleKind,
    val packageName: String,
    val atEpochMs: Long,
    val message: String? = null,
    val requirePin: Boolean = true,
)

object AppLockScheduleStore {
    private const val PREFS_NAME = "app_lock_store"
    private const val PREFIX_LOCK = "schedule_lock_"
    private const val PREFIX_UNLOCK = "schedule_unlock_"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun prefix(kind: AppLockScheduleKind) =
        if (kind == AppLockScheduleKind.LOCK) PREFIX_LOCK else PREFIX_UNLOCK

    fun get(context: Context, kind: AppLockScheduleKind): ScheduledAppLock? {
        val p = prefs(context)
        val pkg = p.getString(prefix(kind) + "pkg", null) ?: return null
        val at = p.getLong(prefix(kind) + "at", 0L)
        if (at <= 0L) return null
        return ScheduledAppLock(
            kind = kind,
            packageName = pkg,
            atEpochMs = at,
            message = p.getString(prefix(kind) + "message", null),
            requirePin = p.getBoolean(prefix(kind) + "require_pin", true),
        )
    }

    fun set(context: Context, sched: ScheduledAppLock) {
        prefs(context).edit()
            .putString(prefix(sched.kind) + "pkg", sched.packageName)
            .putLong(prefix(sched.kind) + "at", sched.atEpochMs)
            .putString(prefix(sched.kind) + "message", sched.message)
            .putBoolean(prefix(sched.kind) + "require_pin", sched.requirePin)
            .apply()
    }

    fun clear(context: Context, kind: AppLockScheduleKind) {
        prefs(context).edit()
            .remove(prefix(kind) + "pkg")
            .remove(prefix(kind) + "at")
            .remove(prefix(kind) + "message")
            .remove(prefix(kind) + "require_pin")
            .apply()
    }
}

object AppLockScheduler {
    private const val TAG = "AppLockSchedule"
    private const val ACTION = "me.rerere.rikkahub.APP_LOCK_SCHEDULE"
    private const val REQUEST_CODE_LOCK = 41001
    private const val REQUEST_CODE_UNLOCK = 41002

    /** 设置/覆盖一个定时任务并注册闹钟 */
    fun schedule(context: Context, sched: ScheduledAppLock) {
        AppLockScheduleStore.set(context, sched)
        setAlarm(context, sched.kind, sched.atEpochMs)
        Log.i(TAG, "scheduled ${sched.kind} pkg=${sched.packageName} at=${sched.atEpochMs}")
    }

    /** 取消一类定时任务 */
    fun cancel(context: Context, kind: AppLockScheduleKind) {
        AppLockScheduleStore.clear(context, kind)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context, kind))
        Log.i(TAG, "cancelled $kind")
    }

    /** 设备重启 / 应用启动后重新注册所有未到期任务 */
    fun reRegisterAll(context: Context) {
        val now = System.currentTimeMillis()
        AppLockScheduleKind.entries.forEach { kind ->
            val sched = AppLockScheduleStore.get(context, kind)
            if (sched != null) {
                if (sched.atEpochMs <= now) {
                    // 重启期间错过的任务: 直接补执行
                    execute(context, sched)
                } else {
                    setAlarm(context, kind, sched.atEpochMs)
                }
            }
        }
    }

    private fun setAlarm(context: Context, kind: AppLockScheduleKind, triggerAt: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context, kind)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            // 用户未授予精确闹钟权限时降级为非精确, 仍会在目标时间附近触发
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    private fun pendingIntent(context: Context, kind: AppLockScheduleKind): PendingIntent {
        val intent = Intent(context, AppLockScheduleReceiver::class.java).apply {
            action = ACTION
            putExtra("kind", kind.name)
        }
        val requestCode = if (kind == AppLockScheduleKind.LOCK) REQUEST_CODE_LOCK else REQUEST_CODE_UNLOCK
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 到点执行: 应用/解除应用锁并发通知. 供 Receiver 与启动补执行共用 */
    fun execute(context: Context, sched: ScheduledAppLock) {
        val appName = try {
            val info = context.packageManager.getApplicationInfo(sched.packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            sched.packageName
        }
        try {
            when (sched.kind) {
                AppLockScheduleKind.LOCK -> {
                    AppLockStore.lockApp(context, sched.packageName)
                    sched.message?.takeIf { it.isNotBlank() }?.let {
                        AppLockStore.setLockMessage(context, sched.packageName, it)
                    }
                    AppLockStore.setRequirePin(context, sched.packageName, sched.requirePin)
                    AppLockGuard.reArmLock(sched.packageName)
                    AppLockGuard.refresh()
                    notifyDone(context, "已按定时锁上「$appName」", sched.message)
                }

                AppLockScheduleKind.UNLOCK -> {
                    AppLockStore.unlockApp(context, sched.packageName)
                    AppLockGuard.refresh()
                    notifyDone(context, "已按定时解锁「$appName」", null)
                }
            }
            Log.i(TAG, "executed ${sched.kind} pkg=${sched.packageName}")
        } finally {
            AppLockScheduleStore.clear(context, sched.kind)
        }
    }

    private fun notifyDone(context: Context, title: String, message: String?) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val contentIntent = if (launch != null) {
            PendingIntent.getActivity(
                context,
                title.hashCode(),
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else null
        val notification = NotificationCompat.Builder(context, CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(message ?: "应用锁定时任务已执行")
            .setStyle(
                if (message.isNullOrBlank()) null
                else NotificationCompat.BigTextStyle().bigText("${message}\n\n$title")
            )
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(title.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "post notification denied", e)
        }
    }
}

/** 闹钟到点广播: 执行定时锁/解锁 */
class AppLockScheduleReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "AppLockSchedule"
    }

    override fun onReceive(context: Context, intent: Intent) {
        // 设备重启: alarm 全部丢失, 重新注册未到期任务 (错过的直接补执行)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AppLockScheduler.reRegisterAll(context)
            return
        }
        val kindName = intent.getStringExtra("kind") ?: return
        val kind = try {
            AppLockScheduleKind.valueOf(kindName)
        } catch (_: IllegalArgumentException) {
            return
        }
        val sched = AppLockScheduleStore.get(context, kind)
        if (sched == null) {
            Log.w(TAG, "alarm fired but no stored schedule for $kind")
            return
        }
        try {
            AppLockScheduler.execute(context, sched)
        } catch (e: Exception) {
            Log.e(TAG, "execute schedule failed", e)
        }
    }
}
