/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.extensions

import android.app.Application
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.ExternalMemory
import me.rerere.rikkahub.data.repository.BackfillMessage
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.service.ExternalMemoryMessage
import me.rerere.rikkahub.data.service.ExternalMemoryMessageInsert
import me.rerere.rikkahub.data.service.ExternalMemoryService
import kotlin.uuid.Uuid

enum class ExternalMemoryOpType {
    TestWrite,
    Backfill,
    Reconcile,
}

/**
 * 进阶记忆操作（测试写入/补传/对账）的状态。
 * running = true 时 UI 显示进度；message 非空且 !running 时弹出结果。
 */
data class ExternalMemoryOpState(
    val memoryId: Uuid,
    val type: ExternalMemoryOpType,
    val running: Boolean,
    val message: String? = null,
)

/**
 * 对账报告：按会话聚合的"拟删除"分组 + 待补传清单。
 * 只有报告里的行会被删除，且执行前先整体备份。
 */
data class ReconcileGroup(
    val conversationId: String,
    val title: String,
    val localExists: Boolean,
    val rows: List<ExternalMemoryMessage>,
)

data class ReconcileReport(
    val memoryId: Uuid,
    val cutoff: String,
    val remoteScanned: Int,
    val kept: Int,
    val skippedDrift: Int,
    val groups: List<ReconcileGroup>,
    val missing: List<BackfillMessage>,
) {
    val deletableTotal: Int get() = groups.sumOf { it.rows.size }
}

class ExternalMemoriesVM(
    private val app: Application,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
) : ViewModel() {
    val settings = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, Settings.dummy())

    private val _opState = MutableStateFlow<ExternalMemoryOpState?>(null)
    val opState = _opState.asStateFlow()

    private val _reconcileReport = MutableStateFlow<ReconcileReport?>(null)
    val reconcileReport = _reconcileReport.asStateFlow()

    fun clearOp() {
        _opState.value = null
    }

    fun clearReconcileReport() {
        _reconcileReport.value = null
    }

    /**
     * 一键测试写入：向 Supabase 消息表写入一条测试数据并读回验证
     */
    fun testWrite(memory: ExternalMemory) {
        if (_opState.value?.running == true) return
        _opState.value = ExternalMemoryOpState(memory.id, ExternalMemoryOpType.TestWrite, running = true)
        viewModelScope.launch {
            val message = try {
                val result = ExternalMemoryService(memory).testWrite()
                if (result.isSuccess) {
                    "测试成功：写入和读取均正常（表 ${memory.tableName}）"
                } else {
                    "测试失败：${result.exceptionOrNull()?.message ?: "未知错误"}"
                }
            } catch (e: Exception) {
                "测试失败：${e.message ?: "未知错误"}"
            }
            _opState.value = ExternalMemoryOpState(
                memory.id, ExternalMemoryOpType.TestWrite, running = false, message = message
            )
        }
    }

    /**
     * 补传历史消息：把所选日期范围内、关联此记忆库的助手的本地聊天记录补传到 Supabase。
     *
     * - 保留消息原始时间戳（created_at），远端时间顺序与本地一致
     * - 按（助手+会话+角色+内容）与远端已有记录去重，重复补传/已同步过的不会重复插入
     * - 分批插入，每批之间短暂停顿，避免压垮网络
     */
    fun backfillHistory(memory: ExternalMemory, startDate: String, endDate: String) {
        if (_opState.value?.running == true) return
        _opState.value = ExternalMemoryOpState(
            memory.id, ExternalMemoryOpType.Backfill, running = true,
            message = "正在读取本地聊天记录…",
        )
        viewModelScope.launch {
            try {
                val settings = settingsStore.settingsFlow.first()
                val assistantIds = settings.assistants
                    .filter { memory.id in it.externalMemoryIds }
                    .map { it.id.toString() }
                    .toSet()
                if (assistantIds.isEmpty()) {
                    finishOp(memory.id, message = "该记忆库未关联任何助手，请先在助手设置中关联后再补传")
                    return@launch
                }

                val messages = conversationRepo.getBackfillMessages(startDate, endDate)
                    .filter { it.assistantId in assistantIds }
                if (messages.isEmpty()) {
                    finishOp(memory.id, message = "所选日期范围内没有找到关联助手的聊天记录")
                    return@launch
                }

                _opState.value = ExternalMemoryOpState(
                    memory.id, ExternalMemoryOpType.Backfill, running = true,
                    message = "正在查询远端已有记录…",
                )
                val service = ExternalMemoryService(memory)

                // 远端已存在的记录（查询窗口前后各扩 1 天：旧记录的 created_at 是"保存时刻"，
                // 与消息原始时间可能相差几秒~几分钟，扩窗避免去重漏配）
                val existing = mutableSetOf<String>()
                val padStart = shiftDate(startDate, -1)
                val padEnd = shiftDate(endDate, 1)
                var offset = 0
                while (true) {
                    val page = service.queryMessagesInRange(
                        "$padStart 00:00:00",
                        "$padEnd 23:59:59",
                        offset = offset,
                        limit = PAGE_SIZE,
                    ).getOrElse { e ->
                        finishOp(memory.id, message = "补传失败：查询远端记录时出错 — ${e.message ?: "未知错误"}")
                        return@launch
                    }
                    page.forEach {
                        existing.add("${it.assistantId}|${it.conversationId}|${it.role}|${it.content}")
                    }
                    if (page.size < PAGE_SIZE || offset >= MAX_QUERY_ROWS) break
                    offset += PAGE_SIZE
                }

                val missing = messages.filter {
                    "${it.assistantId}|${it.conversationId}|${it.role}|${it.content}" !in existing
                }
                val skipped = messages.size - missing.size
                if (missing.isEmpty()) {
                    finishOp(
                        memory.id,
                        message = "补传完成：范围内共 ${messages.size} 条记录，远端均已存在，无需补传"
                    )
                    return@launch
                }

                // 按原始时间升序分批插入
                var inserted = 0
                val batches = missing.chunked(BATCH_SIZE)
                for ((index, batch) in batches.withIndex()) {
                    _opState.value = ExternalMemoryOpState(
                        memory.id, ExternalMemoryOpType.Backfill, running = true,
                        message = "正在补传 ${inserted + 1}~${inserted + batch.size} / ${missing.size} 条…",
                    )
                    val batchResult = service.saveMessageBatch(
                        batch.map {
                            ExternalMemoryMessageInsert(
                                assistantId = it.assistantId,
                                conversationId = it.conversationId,
                                role = it.role,
                                content = it.content,
                                createdAt = it.createdAt,
                            )
                        }
                    )
                    if (batchResult.isFailure) {
                        val err = batchResult.exceptionOrNull()?.message ?: "未知错误"
                        finishOp(
                            memory.id,
                            message = "补传中断：已补传 $inserted/${missing.size} 条，错误：$err\n" +
                                "可直接重新补传，已传过的部分会自动跳过。"
                        )
                        return@launch
                    }
                    inserted += batch.size
                    if (index < batches.lastIndex) delay(300)
                }
                finishOp(memory.id, message = "补传完成：新增 $inserted 条，跳过 $skipped 条（远端已存在）")
            } catch (e: Exception) {
                finishOp(memory.id, message = "补传失败：${e.message ?: "未知错误"}")
            }
        }
    }

    /**
     * 对账同步第一步：扫描（只读，不删除任何东西）。
     *
     * 规则（宁漏勿误）：
     * - 只看 created_at >= 保留线 的远端行，保留线之前的记录完全不碰
     * - 只看关联此记忆库助手的行（or 过滤）
     * - 会话在本地已不存在 → 该会话保留线后的行列入拟删（高置信：整个会话被删过）
     * - 会话还在：
     *   · 五元组(助手+会话+角色+内容+原始时间)精确对上 → 保留
     *   · 精确对不上但同会话+同角色+同内容存在（时间漂移，如旧版本把"写入时刻"当 created_at）→ 跳过保留
     *   · 都对不上（丢弃的重新生成分支/已删除的单条消息）→ 列入拟删
     * - 本地有而远端没有（精确+模糊都查不到）→ 列入待补传
     */
    fun reconcileScan(memory: ExternalMemory, cutoffDate: String) {
        if (_opState.value?.running == true) return
        _opState.value = ExternalMemoryOpState(
            memory.id, ExternalMemoryOpType.Reconcile, running = true,
            message = "正在读取本地聊天记录…",
        )
        viewModelScope.launch {
            try {
                val assistantIds = linkedAssistantIds(memory)
                if (assistantIds.isEmpty()) {
                    finishOp(memory.id, ExternalMemoryOpType.Reconcile, "该记忆库未关联任何助手，请先在助手设置中关联")
                    return@launch
                }

                val snapshot = conversationRepo.getLocalChatSnapshot()
                val localMessages = snapshot.messages.filter { it.assistantId in assistantIds }
                val localExact = HashMap<ReconcileKey, Int>()
                val localFuzzy = HashSet<String>()
                localMessages.forEach { m ->
                    val k = ReconcileKey(m.assistantId, m.conversationId, m.role, m.content, m.createdAt)
                    localExact[k] = (localExact[k] ?: 0) + 1
                    // 模糊键不含 assistantId 与时间：会话换绑助手/时间漂移的行宁可保留也不误删
                    localFuzzy.add("${m.conversationId}|${m.role}|${m.content}")
                }

                val cutoffStart = "$cutoffDate 00:00:00"
                _opState.value = ExternalMemoryOpState(
                    memory.id, ExternalMemoryOpType.Reconcile, running = true,
                    message = "正在拉取远端记录（保留线 ${cutoffDate} 之后）…",
                )
                val service = ExternalMemoryService(memory)
                val remoteRows = mutableListOf<ExternalMemoryMessage>()
                var offset = 0
                var capped = false
                while (true) {
                    val page = service.queryMessagesSince(cutoffStart, assistantIds, offset, PAGE_SIZE)
                        .getOrElse { e ->
                            finishOp(memory.id, ExternalMemoryOpType.Reconcile, "扫描失败：查询远端记录时出错 — ${e.message ?: "未知错误"}")
                            return@launch
                        }
                    remoteRows.addAll(page)
                    if (page.size < PAGE_SIZE) break
                    offset += PAGE_SIZE
                    if (remoteRows.size >= MAX_RECONCILE_ROWS) { capped = true; break }
                }
                if (capped) {
                    finishOp(
                        memory.id, ExternalMemoryOpType.Reconcile,
                        "扫描中止：保留线之后的远端记录超过 ${MAX_RECONCILE_ROWS} 条，" +
                            "请把保留线往后调，分批对账。本次未删除任何内容。"
                    )
                    return@launch
                }

                _opState.value = ExternalMemoryOpState(
                    memory.id, ExternalMemoryOpType.Reconcile, running = true,
                    message = "正在比对（远端 ${remoteRows.size} 条 / 本地 ${localMessages.size} 条）…",
                )

                val deletable = mutableListOf<ExternalMemoryMessage>()
                var kept = 0
                var skippedDrift = 0
                for (row in remoteRows) {
                    // 没有主键或没有会话 id 的行无法可靠比对, 一律保留不动
                    if (row.id.isBlank() || row.conversationId.isBlank()) { kept++; continue }
                    if (row.content.isBlank()) { kept++; continue }
                    val convExists = snapshot.conversationAssistants.containsKey(row.conversationId)
                    if (!convExists) {
                        // 整个会话在本地已不存在 → 保留线后的行是残留
                        deletable.add(row)
                        continue
                    }
                    val k = ReconcileKey(row.assistantId, row.conversationId, row.role, row.content, row.createdAt)
                    val remaining = localExact[k] ?: 0
                    if (remaining > 0) {
                        localExact[k] = remaining - 1
                        kept++
                        continue
                    }
                    if (localFuzzy.contains("${row.conversationId}|${row.role}|${row.content}")) {
                        skippedDrift++
                        continue
                    }
                    deletable.add(row)
                }

                // 待补传: 保留线之后的本地消息, 远端精确+模糊都查不到的
                val remoteExact = HashMap<ReconcileKey, Int>()
                val remoteFuzzy = HashSet<String>()
                remoteRows.forEach { r ->
                    val k = ReconcileKey(r.assistantId, r.conversationId, r.role, r.content, r.createdAt)
                    remoteExact[k] = (remoteExact[k] ?: 0) + 1
                    remoteFuzzy.add("${r.conversationId}|${r.role}|${r.content}")
                }
                // 只补传当前选中的那条；未选中的重新生成变体只用来判定"保留"，不往上传
                val missing = localMessages.filter { m ->
                    m.selected &&
                        m.createdAt >= cutoffStart &&
                        (remoteExact[ReconcileKey(m.assistantId, m.conversationId, m.role, m.content, m.createdAt)] ?: 0) == 0 &&
                        !remoteFuzzy.contains("${m.conversationId}|${m.role}|${m.content}")
                }

                val groups = deletable
                    .groupBy { it.conversationId }
                    .map { (convId, rows) ->
                        ReconcileGroup(
                            conversationId = convId,
                            title = snapshot.conversationTitles[convId]?.takeIf { it.isNotBlank() }
                                ?: convId.take(8),
                            localExists = snapshot.conversationAssistants.containsKey(convId),
                            rows = rows.sortedBy { it.createdAt },
                        )
                    }
                    .sortedByDescending { it.rows.size }

                val report = ReconcileReport(
                    memoryId = memory.id,
                    cutoff = cutoffDate,
                    remoteScanned = remoteRows.size,
                    kept = kept,
                    skippedDrift = skippedDrift,
                    groups = groups,
                    missing = missing,
                )
                if (report.deletableTotal == 0 && report.missing.isEmpty()) {
                    finishOp(
                        memory.id, ExternalMemoryOpType.Reconcile,
                        "扫描完成：远端与本地一致，无需清理。" +
                            "共扫描 ${remoteRows.size} 条（保留 $kept，时间漂移跳过 $skippedDrift）"
                    )
                    return@launch
                }
                _reconcileReport.value = report
                _opState.value = null
            } catch (e: Exception) {
                Log.e("ExternalMemoriesVM", "reconcileScan failed", e)
                finishOp(memory.id, ExternalMemoryOpType.Reconcile, "扫描失败：${e.message ?: "未知错误"}")
            }
        }
    }

    /**
     * 对账同步第二步：执行（备份 → 删除 → 补传缺失）。
     * 任何一步失败都会停止，已删除部分有备份文件可恢复。
     */
    fun reconcileExecute(memory: ExternalMemory, report: ReconcileReport) {
        if (_opState.value?.running == true) return
        val toDelete = report.groups.flatMap { it.rows }.sortedBy { it.id }
        _opState.value = ExternalMemoryOpState(
            memory.id, ExternalMemoryOpType.Reconcile, running = true,
            message = "正在备份待删除记录（${toDelete.size} 条）…",
        )
        viewModelScope.launch {
            try {
                val service = ExternalMemoryService(memory)

                // 1. 备份先于任何删除
                val backupPath = if (toDelete.isNotEmpty()) {
                    exportBackup(memory, report, toDelete).getOrElse { e ->
                        finishOp(memory.id, ExternalMemoryOpType.Reconcile, "对账中止：备份导出失败（${e.message ?: "未知错误"}），未删除任何内容")
                        return@launch
                    }
                } else null

                // 2. 先补传缺失（补传失败就不删，避免"删了旧的、新的没上去"）
                var inserted = 0
                report.missing.chunked(BATCH_SIZE).forEachIndexed { index, batch ->
                    _opState.value = ExternalMemoryOpState(
                        memory.id, ExternalMemoryOpType.Reconcile, running = true,
                        message = "正在补传缺失消息 ${inserted + 1}~${inserted + batch.size} / ${report.missing.size} 条…",
                    )
                    service.saveMessageBatch(
                        batch.map {
                            ExternalMemoryMessageInsert(
                                assistantId = it.assistantId,
                                conversationId = it.conversationId,
                                role = it.role,
                                content = it.content,
                                createdAt = it.createdAt,
                            )
                        }
                    ).getOrElse { e ->
                        finishOp(
                            memory.id, ExternalMemoryOpType.Reconcile,
                            "对账中止：补传中断（已补传 $inserted 条），未删除任何内容。错误：${e.message ?: "未知错误"}"
                        )
                        return@launch
                    }
                    inserted += batch.size
                    delay(200)
                }

                // 3. 补传成功后再按 id 批量删除
                var deleted = 0
                toDelete.map { it.id }.chunked(DELETE_BATCH).forEachIndexed { index, ids ->
                    _opState.value = ExternalMemoryOpState(
                        memory.id, ExternalMemoryOpType.Reconcile, running = true,
                        message = "正在删除 ${deleted + 1}~${deleted + ids.size} / ${toDelete.size} 条…",
                    )
                    service.deleteMessagesByIds(ids).getOrElse { e ->
                        finishOp(
                            memory.id, ExternalMemoryOpType.Reconcile,
                            "清理中断：已删 $deleted/${toDelete.size} 条，已删除部分见备份文件：$backupPath\n" +
                                "错误：${e.message ?: "未知错误"}"
                        )
                        return@launch
                    }
                    deleted += ids.size
                    if (index < toDelete.size / DELETE_BATCH) delay(200)
                }

                _reconcileReport.value = null
                finishOp(
                    memory.id, ExternalMemoryOpType.Reconcile,
                    buildString {
                        append("对账完成：已删除 $deleted 条")
                        if (backupPath != null) append("\n删除内容已备份到：$backupPath")
                        if (inserted > 0) append("\n补传新增 $inserted 条")
                        if (report.skippedDrift > 0) append("\n时间漂移跳过 ${report.skippedDrift} 条（保留未动）")
                        append("\n保留线（${report.cutoff}）之前的记录未做任何改动。")
                    }
                )
            } catch (e: Exception) {
                Log.e("ExternalMemoriesVM", "reconcileExecute failed", e)
                finishOp(memory.id, ExternalMemoryOpType.Reconcile, "对账失败：${e.message ?: "未知错误"}")
            }
        }
    }

    /**
     * 把待删除的行完整导出为 JSON 备份文件。
     * API 29+ 写入公共下载目录 orangechat_memory_backup/；否则写应用专属外部目录。
     */
    private fun exportBackup(
        memory: ExternalMemory,
        report: ReconcileReport,
        rows: List<ExternalMemoryMessage>,
    ): Result<String> = runCatching {
        val fileName = "memory_backup_" +
            java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault())
                .format(java.util.Date()) + ".json"

        val rowsArray = org.json.JSONArray()
        rows.forEach { r ->
            rowsArray.put(org.json.JSONObject().apply {
                put("id", r.id)
                put("assistant_id", r.assistantId)
                put("conversation_id", r.conversationId)
                put("role", r.role)
                put("content", r.content)
                put("created_at", r.createdAt)
            })
        }
        val root = org.json.JSONObject().apply {
            put("note", "对账同步删除前的完整备份，可按 rows 原样恢复到表 ${memory.tableName}")
            put("memory_name", memory.name)
            put("table", memory.tableName)
            put("cutoff", report.cutoff)
            put("count", rows.size)
            put("rows", rowsArray)
        }
        val jsonText = root.toString(2)

        runCatching {
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
                throw IllegalStateException("legacy path")
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/json")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/orangechat_memory_backup")
            }
            val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert failed")
            app.contentResolver.openOutputStream(uri)!!.use { out ->
                out.write(jsonText.toByteArray())
            }
            "下载/orangechat_memory_backup/$fileName"
        }.getOrElse {
            val dir = java.io.File(app.getExternalFilesDir(null), "memory_backup").apply { mkdirs() }
            val file = java.io.File(dir, fileName)
            file.writeText(jsonText)
            file.absolutePath
        }
    }

    private suspend fun linkedAssistantIds(memory: ExternalMemory): Set<String> =
        settingsStore.settingsFlow.first().assistants
            .filter { memory.id in it.externalMemoryIds }
            .map { it.id.toString() }
            .toSet()

    private fun finishOp(
        memoryId: Uuid,
        type: ExternalMemoryOpType = ExternalMemoryOpType.Backfill,
        message: String,
    ) {
        _opState.value = ExternalMemoryOpState(
            memoryId, type,
            running = false, message = message,
        )
    }

    private fun shiftDate(date: String, days: Long): String = try {
        java.time.LocalDate.parse(date).plusDays(days).toString()
    } catch (e: Exception) {
        date
    }

    companion object {
        private const val PAGE_SIZE = 1000
        private const val MAX_QUERY_ROWS = 20_000
        private const val MAX_RECONCILE_ROWS = 100_000
        private const val BATCH_SIZE = 50
        private const val DELETE_BATCH = 100
    }

    /**
     * 对账匹配键: 五元组(助手+会话+角色+内容+原始时间)
     */
    private data class ReconcileKey(
        val assistantId: String,
        val conversationId: String,
        val role: String,
        val content: String,
        val createdAt: String,
    )

    fun addExternalMemory(
        name: String,
        supabaseUrl: String,
        supabaseKey: String,
        tableName: String,
        summariesTableName: String,
        autoSaveMessages: Boolean,
        autoSaveDiarySummary: Boolean,
        recallCount: Int,
        embeddingModelId: Uuid?,
    ) {
        updateExternalMemories(
            settings.value.externalMemories + ExternalMemory(
                name = name,
                supabaseUrl = supabaseUrl,
                supabaseKey = supabaseKey,
                tableName = tableName.ifBlank { "chat_messages" },
                summariesTableName = summariesTableName.ifBlank { "memory_summaries" },
                autoSaveMessages = autoSaveMessages,
                autoSaveDiarySummary = autoSaveDiarySummary,
                recallCount = recallCount,
                embeddingModelId = embeddingModelId,
            )
        )
    }

    fun updateExternalMemory(updated: ExternalMemory) {
        updateExternalMemories(
            settings.value.externalMemories.map { memory ->
                if (memory.id == updated.id) updated else memory
            }
        )
    }

    fun deleteExternalMemory(id: Uuid) {
        updateExternalMemories(
            settings.value.externalMemories.filterNot { memory ->
                memory.id == id
            }
        )
    }

    private fun updateExternalMemories(externalMemories: List<ExternalMemory>) {
        val validIds = externalMemories.map { it.id }.toSet()
        viewModelScope.launch {
            settingsStore.update { settings ->
                settings.copy(
                    externalMemories = externalMemories,
                    assistants = settings.assistants.map { assistant ->
                        assistant.copy(
                            externalMemoryIds = assistant.externalMemoryIds.filter { it in validIds }.toSet()
                        )
                    }
                )
            }
        }
    }
}
