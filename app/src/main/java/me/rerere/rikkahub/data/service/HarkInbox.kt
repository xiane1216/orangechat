package me.rerere.rikkahub.data.service

import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.datastore.getCurrentChatModel
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.service.ChatService
import org.json.JSONArray
import org.json.JSONObject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.uuid.Uuid

/**
 * Hark 信箱: Hark (宝宝用的另一个 AI) 经网关留话, 这里定时取走,
 * 以带前缀的 user 消息放进最近会话, 再走正常生成 (带人设和记忆) 让他回。
 * 前缀写清来源, 他和总结都能分清不是宝宝本人; 聊天里居中显示为「Hark 发来」。
 */
object HarkInbox : KoinComponent {
    private const val TAG = "HarkInbox"
    const val PREFIX = "【Hark 发来：Hark 是宝宝用的另一个 AI，不是宝宝本人】"
    private const val POLL_MS = 20_000L
    private const val REPLY_TIMEOUT_MS = 180_000L

    private val settingsStore: SettingsStore by inject()
    private val chatService: ChatService by inject()
    private val conversationRepository: ConversationRepository by inject()
    private val appScope: AppScope by inject()

    @Volatile
    private var started = false

    /** 是 Hark 发来的消息就返回去掉前缀的正文, 否则 null */
    fun displayText(msg: UIMessage): String? {
        if (msg.role != MessageRole.USER) return null
        val text = msg.toText().trimStart()
        if (!text.startsWith(PREFIX)) return null
        return text.removePrefix(PREFIX).trim()
    }

    fun start() {
        if (started) return
        started = true
        appScope.launch {
            while (true) {
                try {
                    pollOnce()
                } catch (e: Exception) {
                    Log.w(TAG, "poll failed: ${e.message}")
                }
                delay(POLL_MS)
            }
        }
    }

    private suspend fun gateway(): Pair<String, String>? {
        val settings = settingsStore.settingsFlow.first()
        val model = settings.getCurrentChatModel() ?: return null
        val provider = model.findProvider(settings.providers) as? ProviderSetting.OpenAI ?: return null
        val base = provider.baseUrl.trim().trimEnd('/').removeSuffix("/v1").trimEnd('/')
        val key = provider.apiKey.split(',', '\n', ' ').map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: ""
        if (base.isEmpty()) return null
        return base to key
    }

    private fun http(method: String, url: String, key: String, body: String? = null): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = method
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            if (key.isNotEmpty()) conn.setRequestProperty("Authorization", "Bearer $key")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun pollOnce() {
        val (base, key) = gateway() ?: return
        val raw = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            http("GET", "$base/hark/inbox", key)
        } ?: return
        val items = JSONObject(raw).optJSONArray("items") ?: return
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val id = item.optString("id")
            val text = item.optString("text").trim()
            if (id.isEmpty()) continue
            if (text.isNotEmpty()) deliver(text)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                http("POST", "$base/hark/inbox/ack", key, JSONObject().put("ids", JSONArray().put(id)).toString())
            }
        }
    }

    private suspend fun deliver(text: String) {
        val settings = settingsStore.settingsFlow.first()
        val assistant = settings.getCurrentAssistant()
        val conversationId = conversationRepository.getRecentConversations(assistant.id, limit = 1)
            .firstOrNull()?.id ?: Uuid.random()
        chatService.addConversationReference(conversationId)
        // 他正在回宝宝时先等一等, 不打断 (最多等 2 分钟)
        withTimeoutOrNull(120_000L) {
            chatService.getGenerationJobStateFlow(conversationId).first { it == null || !it.isActive }
        }
        chatService.sendMessage(
            conversationId = conversationId,
            content = listOf(UIMessagePart.Text("$PREFIX\n$text")),
            answer = true,
        )
        // 等他回完再处理下一条, 避免连发时互相打断
        withTimeoutOrNull(REPLY_TIMEOUT_MS) {
            chatService.generationDoneFlow.first { it == conversationId }
        }
    }
}
