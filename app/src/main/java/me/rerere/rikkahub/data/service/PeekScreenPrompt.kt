/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID

/**
 * 查岗确认弹窗: 后台链路里 AI 调 take_screenshot 时先征求用户同意.
 *
 * - 有悬浮窗权限: 在其他应用上层弹「爸爸想看宝宝的屏幕」对话框 (给看 / 不给)
 * - 无权限: 降级为高优先级通知 (通知按钮 给看 / 不给, 点内容也能打开 App)
 * - 30 秒不回应视为拒绝; 结果以 CompletableDeferred 回传挂起中的工具调用
 */
object PeekScreenPrompt {
    private const val TAG = "PeekScreenPrompt"
    private const val NOTIFY_ID = 41201
    const val ACTION_ANSWER = "me.rerere.rikkahub.PEEK_SCREEN_ANSWER"
    const val EXTRA_APPROVED = "approved"

    @Volatile
    private var active: CompletableDeferred<Boolean>? = null

    private var overlayRoot: View? = null

    /** 挂起等待用户决定; true=同意, false=拒绝/超时. title/subtitle 可定制 (查岗/极端模式等场景) */
    suspend fun awaitApproval(
        context: Context,
        timeoutMs: Long = 30_000,
        title: String = "爸爸想看宝宝的屏幕",
        subtitle: String = "他想看一眼你现在的屏幕，同意后才会截屏",
        yesText: String = "给看",
        noText: String = "不给",
    ): Boolean {
        val appContext = context.applicationContext
        val deferred = CompletableDeferred<Boolean>()
        active = deferred
        val usedOverlay = tryShowOverlay(appContext, deferred, title, subtitle, yesText, noText)
        if (!usedOverlay) {
            showConfirmNotification(appContext, title, subtitle, yesText, noText)
        }
        return try {
            withTimeout(timeoutMs) { deferred.await() }
        } catch (e: TimeoutCancellationException) {
            Log.i(TAG, "peek confirm timeout, treat as denied")
            false
        } finally {
            removeOverlay(appContext)
            try {
                NotificationManagerCompat.from(appContext).cancel(NOTIFY_ID)
            } catch (_: Exception) {
            }
            active = null
        }
    }

    /** 由悬浮窗按钮 / 通知按钮回调 */
    fun answer(approved: Boolean) {
        active?.complete(approved)
    }

    // ==================== 悬浮窗 ====================

    private fun tryShowOverlay(
        context: Context,
        deferred: CompletableDeferred<Boolean>,
        title: String,
        subtitle: String,
        yesText: String = "给看",
        noText: String = "不给",
    ): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        return try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val dp = { v: Int ->
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics
                ).toInt()
            }

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(18), dp(20), dp(14))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#FFF8F8FB"))
                    cornerRadius = dp(20).toFloat()
                }
            }

            val titleView = TextView(context).apply {
                text = title
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#3D3336"))
                gravity = Gravity.CENTER
            }
            val subView = TextView(context).apply {
                text = subtitle
                textSize = 12f
                setTextColor(Color.parseColor("#93828A"))
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(14), 0, 0)
            }
            fun makeButton(text: String, filled: Boolean, value: Boolean): Button {
                return Button(context).apply {
                    this.text = text
                    textSize = 13f
                    isAllCaps = false
                    background = GradientDrawable().apply {
                        cornerRadius = dp(22).toFloat()
                        setColor(if (filled) Color.parseColor("#E57387") else Color.parseColor("#F1EAEC"))
                    }
                    setTextColor(if (filled) Color.WHITE else Color.parseColor("#8D7C81"))
                    setOnClickListener {
                        deferred.complete(value)
                        removeOverlay(context)
                    }
                    row.addView(this, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                        marginEnd = dp(if (filled) 8 else 0)
                    })
                }
            }
            makeButton(noText, filled = false, value = false)
            makeButton(yesText, filled = true, value = true)

            card.addView(titleView)
            card.addView(subView)
            card.addView(row)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
                y = dp(120)
                horizontalMargin = 0.06f
            }
            wm.addView(card, params)
            overlayRoot = card
            true
        } catch (e: Exception) {
            Log.w(TAG, "overlay failed, fallback to notification", e)
            false
        }
    }

    private fun removeOverlay(context: Context) {
        val root = overlayRoot ?: return
        overlayRoot = null
        try {
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(root)
        } catch (_: Exception) {
        }
    }

    // ==================== 通知兜底 ====================

    private fun showConfirmNotification(
        context: Context,
        title: String,
        subtitle: String,
        yesText: String = "给看",
        noText: String = "不给",
    ) {
        fun answerIntent(approved: Boolean): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                if (approved) 1 else 0,
                Intent(context, PeekReplyReceiver::class.java).apply {
                    action = ACTION_ANSWER
                    putExtra(EXTRA_APPROVED, approved)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val contentIntent = if (launch != null) {
            PendingIntent.getActivity(
                context,
                NOTIFY_ID,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else null

        val notification = NotificationCompat.Builder(context, CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(title)
            .setContentText("$subtitle · 30秒不回应视为拒绝")
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, yesText, answerIntent(true))
            .addAction(0, noText, answerIntent(false))
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFY_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "post notification denied", e)
        }
    }
}

/** 通知按钮回调: 把用户的选择交回 PeekScreenPrompt */
class PeekReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PeekScreenPrompt.answer(intent.getBooleanExtra(PeekScreenPrompt.EXTRA_APPROVED, false))
    }
}
