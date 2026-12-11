/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.ui.pages.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.Folder
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.FolderRepository
import me.rerere.rikkahub.service.ChatService
import kotlin.uuid.Uuid

/**
 * 微信式主界面（聊天 / 联系人 / 发现 / 我）的 ViewModel。
 * 会话列表默认展示所有助手的对话（置顶优先，其余按更新时间倒序）；
 * 「文件夹」筛选沿用当前助手的文件夹（文件夹是助手内分组）。
 */
class MainVM(
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val folderRepo: FolderRepository,
    private val chatService: ChatService,
) : ViewModel() {

    val settings: StateFlow<Settings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsStore.settingsFlow.value)

    private val assistantIdFlow = settingsStore.settingsFlow
        .map { it.assistantId }
        .distinctUntilChanged()

    // false = 全部；true = 文件夹视图
    private val _folderMode = MutableStateFlow(false)
    val folderMode: StateFlow<Boolean> = _folderMode.asStateFlow()

    private val _selectedFolderId = MutableStateFlow<Uuid?>(null)
    val selectedFolderId: StateFlow<Uuid?> = _selectedFolderId.asStateFlow()

    val folders: StateFlow<List<Folder>> = assistantIdFlow
        .flatMapLatest { folderRepo.getFoldersOfAssistant(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conversations: Flow<PagingData<Conversation>> =
        combine(_folderMode, _selectedFolderId) { mode, folderId -> mode to folderId }
            .distinctUntilChanged()
            .flatMapLatest { (mode, folderId) ->
                if (mode && folderId != null) {
                    conversationRepo.getConversationsOfFolderPaging(folderId)
                } else {
                    // 空关键字 = 全部会话（LIKE '%%'），已按置顶、更新时间倒序
                    conversationRepo.searchConversationsPaging("")
                }
            }
            .cachedIn(viewModelScope)

    val conversationJobs = chatService.getConversationJobs()

    // 会话列表最后一条消息预览缓存：key = 会话 id，值 = (updateAt 毫秒, 预览)；只在主线程读写
    private val previewCache = HashMap<Uuid, Pair<Long, String>>()

    /** 已缓存的预览（同一 updateAt 才算命中；不同时返回旧值，避免滚动/刷新时闪空） */
    fun cachedPreview(conversationId: Uuid): String? = previewCache[conversationId]?.second

    /** 取最后一条消息预览：updateAt 没变直接用缓存，否则只查最后几个 node 的选中消息 */
    suspend fun lastMessagePreview(conversationId: Uuid, updateAtMillis: Long): String {
        previewCache[conversationId]?.let { (at, text) -> if (at == updateAtMillis) return text }
        val text = conversationRepo.getLastMessagePreview(conversationId)
        previewCache[conversationId] = updateAtMillis to text
        return text
    }

    init {
        viewModelScope.launch {
            assistantIdFlow.collect { _selectedFolderId.value = null }
        }
    }

    fun setFolderMode(enabled: Boolean) {
        _folderMode.value = enabled
    }

    fun selectFolder(folderId: Uuid?) {
        _selectedFolderId.value = folderId
    }

    fun createFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val folder = folderRepo.createFolder(assistantIdFlow.first(), trimmed)
            _selectedFolderId.value = folder.id
        }
    }

    fun deleteConversation(conversation: Conversation) {
        viewModelScope.launch {
            conversationRepo.deleteConversation(conversation)
        }
    }

    fun togglePin(conversation: Conversation) {
        viewModelScope.launch {
            conversationRepo.togglePinStatus(conversation.id)
        }
    }

    fun regenerateTitle(conversation: Conversation) {
        viewModelScope.launch {
            val full = conversationRepo.getConversationById(conversation.id) ?: return@launch
            chatService.generateTitle(conversation.id, full, true)
        }
    }

    fun moveConversationToFolder(conversation: Conversation, folderId: Uuid?) {
        viewModelScope.launch {
            chatService.moveConversationToFolder(conversation.id, folderId)
        }
    }

    fun moveConversationToAssistant(conversation: Conversation, targetAssistantId: Uuid) {
        viewModelScope.launch {
            val full = conversationRepo.getConversationById(conversation.id) ?: return@launch
            conversationRepo.updateConversation(
                full.copy(assistantId = targetAssistantId, folderId = null)
            )
        }
    }

    fun foldersOfAssistant(assistantId: Uuid): Flow<List<Folder>> =
        folderRepo.getFoldersOfAssistant(assistantId)

    fun updateSettings(newSettings: Settings) {
        viewModelScope.launch {
            settingsStore.update(newSettings)
        }
    }

    fun updateAssistant(assistantId: Uuid, transform: (Assistant) -> Assistant) {
        viewModelScope.launch {
            settingsStore.update { s ->
                s.copy(assistants = s.assistants.map { if (it.id == assistantId) transform(it) else it })
            }
        }
    }

    /**
     * 打开与某个助手的聊天：切换为当前助手，进入其最近一次对话；没有则新建。
     */
    fun openChatWithAssistant(assistantId: Uuid, onReady: (Uuid) -> Unit) {
        viewModelScope.launch {
            settingsStore.updateAssistant(assistantId)
            val latest = runCatching {
                conversationRepo.getConversationsOfAssistant(assistantId).first().firstOrNull()?.id
            }.getOrNull()
            onReady(latest ?: Uuid.random())
        }
    }

    /**
     * 与某个助手语音通话：切换为当前助手，用其最近一次对话（与「发消息」一致）；没有则新建一个会话。
     */
    fun openVoiceCallWithAssistant(assistantId: Uuid, onReady: (Uuid) -> Unit) {
        viewModelScope.launch {
            settingsStore.updateAssistant(assistantId)
            val latest = runCatching {
                conversationRepo.getConversationsOfAssistant(assistantId).first().firstOrNull()?.id
            }.getOrNull()
            val id = latest ?: Uuid.random().also { newId ->
                runCatching { chatService.initializeConversation(newId) }
            }
            onReady(id)
        }
    }

    /** 拉黑 / 移出黑名单 */
    fun setContactBlocked(assistantId: Uuid, blocked: Boolean) {
        chatService.setContactBlocked(assistantId, blocked)
    }

    /** 处理好友申请 */
    fun respondFriendRequest(assistantId: Uuid, requestId: String, accept: Boolean) {
        chatService.respondFriendRequest(assistantId, requestId, accept)
    }
}
