package com.huimaotech.rednotenotifyevo

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class AiUiState(
    val config: AiConfig = AiConfig(),
    val providers: List<AiProvider> = emptyList(),
    val selectedProviderId: String? = null,
    val phase: AiPhase = AiPhase.Idle,
    val range: AiRange = AiRange.TODAY,
    val customDateRange: AiCustomDateRange? = null,
    val historyEnabled: Boolean = false,
    val conversations: List<ConversationHistorySummary> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val customSelection: Boolean = false,
    val prepared: AiPreparedPayload = AiPreparedPayload(emptyList(), "", 0, 0),
    val chatTurns: List<AiChatTurn> = emptyList(),
    val streamingText: String = "",
    val sending: Boolean = false,
    val loading: Boolean = false,
    val testStatus: String? = null,
    val providerOperationRunning: Boolean = false,
    val providerOperationMessage: String? = null,
    val providerOperationError: Boolean = false,
) {
    val selectedConversationCount: Int
        get() = conversations.count { it.stableId in selectedIds }

    val selectedMessageCount: Int
        get() = conversations.filter { it.stableId in selectedIds }.sumOf { it.messageCount }

    val rangeLabel: String
        get() = AiRangePolicy.label(range, customDateRange)
}

class AiViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application.applicationContext
    private val repository = AndroidHistoryRepository.get(app)
    private val secrets: AiSecretStore = AndroidAiSecretStore(app)
    private val client: AiCompletionClient = OkHttpAiCompletionClient()
    private val mutableState = MutableStateFlow(AiUiState())
    val state = mutableState.asStateFlow()
    private var requestJob: Job? = null

    init {
        reloadConfig()
        loadConversations()
        viewModelScope.launch { HistoryEvents.changes.collectLatest { loadConversations() } }
    }

    fun reloadConfig() = providerRead { AiProviderStore.load(app, secrets) }

    fun saveProvider(entity: AiProviderEntity, apiKey: CharArray, makeDefault: Boolean) {
        val ownedKey = apiKey.copyOf()
        apiKey.fill('\u0000')
        providerWriteSuspendMessage {
            try { saveAndFetchModels(entity, ownedKey, makeDefault) }
            finally { ownedKey.fill('\u0000') }
        }
    }

    /** Saving here only chooses the default Provider; the model is picked on the AI main screen. */
    fun saveAiInterface(entity: AiProviderEntity, apiKey: CharArray) {
        val ownedKey = apiKey.copyOf()
        apiKey.fill('\u0000')
        providerWriteSuspendMessage {
            try { saveAndFetchModels(entity, ownedKey, makeDefault = true) }
            finally { ownedKey.fill('\u0000') }
        }
    }

    private suspend fun saveAndFetchModels(entity: AiProviderEntity, key: CharArray, makeDefault: Boolean): Pair<AiProviderConfig, String> {
        val saved = AiProviderStore.save(app, entity, key.takeIf { it.isNotEmpty() }, makeDefault = makeDefault, s = secrets).getOrThrow()
        if (entity.kind == AiProviderKind.OFFICIAL) {
            return saved to "已设为默认 Provider，去 AI 助手主界面选择模型"
        }
        return runCatching { AiProviderStore.refreshModels(app, entity.id, secrets) }
            .fold(
                onSuccess = { config ->
                    val count = config.providers.firstOrNull { it.id == entity.id }?.models?.size ?: 0
                    config to "Provider 已保存，已自动获取 $count 个可用模型，去 AI 助手主界面选择模型"
                },
                onFailure = { saved to "Provider 已保存，但自动获取模型失败，请检查 Key / 网络后在模型页重试" },
            )
    }

    fun deleteProvider(id: String) = providerWrite("Provider 已删除") { AiProviderStore.delete(app, id, secrets) }
    fun setDefaultProvider(id: String) = providerWrite("默认 Provider 已更新") { AiProviderStore.setDefault(app, id, secrets) }
    fun setProviderEnabled(id: String, enabled: Boolean) = providerWrite(if (enabled) "Provider 已启用" else "Provider 已停用") { AiProviderStore.setEnabled(app, id, enabled, secrets) }
    fun clearProviderKey(id: String) = providerWrite("API Key 已清除") {
        val provider = AiProviderStore.load(app, secrets).providers.firstOrNull { it.id == id } ?: error("Provider 不存在")
        AiProviderStore.save(app, provider.entity, null, clearKey = true, s = secrets).getOrThrow()
    }

    fun addProviderModel(providerId: String, modelId: String, alias: String?) = providerWrite("模型已添加") { AiProviderStore.addModel(app, providerId, modelId, alias, s = secrets) }
    fun deleteProviderModel(id: String) = providerWrite("模型已删除") { AiProviderStore.deleteModel(app, id, secrets) }
    fun refreshProviderModels(providerId: String) = providerWriteSuspend("模型列表已刷新") { AiProviderStore.refreshModels(app, providerId, secrets) }

    private fun providerWriteSuspend(success: String, block: suspend () -> AiProviderConfig) =
        providerWriteSuspendMessage { block() to success }

    private fun providerWriteSuspendMessage(block: suspend () -> Pair<AiProviderConfig, String>) {
        if (mutableState.value.providerOperationRunning) return
        viewModelScope.launch {
            mutableState.update { it.copy(providerOperationRunning = true, providerOperationMessage = null, providerOperationError = false) }
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess { (config, message) -> applyProviderConfig(config, message) }
                .onFailure { error -> mutableState.update { it.copy(providerOperationRunning = false, providerOperationMessage = ProviderOperationPolicy.safeFailureMessage(error), providerOperationError = true) } }
        }
    }

    private fun providerRead(block: () -> AiProviderConfig) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess(::applyProviderConfig)
                .onFailure { mutableState.update { it.copy(providerOperationMessage = "无法读取 Provider 配置", providerOperationError = true) } }
        }
    }

    private fun providerWrite(success: String, block: () -> AiProviderConfig) {
        if (mutableState.value.providerOperationRunning) return
        viewModelScope.launch {
            mutableState.update { it.copy(providerOperationRunning = true, providerOperationMessage = null, providerOperationError = false) }
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess { config -> applyProviderConfig(config, success) }
                .onFailure { error -> mutableState.update { it.copy(providerOperationRunning = false, providerOperationMessage = ProviderOperationPolicy.safeFailureMessage(error), providerOperationError = true) } }
        }
    }

    private fun applyProviderConfig(providerConfig: AiProviderConfig, message: String? = null) {
        mutableState.update { ProviderUiReducer.loaded(it, providerConfig, message) }
    }

    fun saveConfig(endpoint: String, model: String, apiKey: CharArray) {
        val ownedKey = apiKey.copyOf(); apiKey.fill('\u0000')
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { AiConfigStore.save(app, endpoint, model, ownedKey.takeIf { it.isNotEmpty() }, secrets) }
                result.onSuccess { config -> mutableState.update { it.copy(config = config, phase = if (it.selectedIds.isEmpty()) AiPhase.Selecting else it.phase, testStatus = "配置已保存") } }
                    .onFailure { mutableState.update { it.copy(testStatus = "配置无效") } }
            } finally { ownedKey.fill('\u0000') }
        }
    }

    fun selectProvider(id: String) = selectProviderAndModel(id, null)

    fun selectProviderAndModel(providerId: String, modelEntryId: String?) {
        viewModelScope.launch {
            val provider = withContext(Dispatchers.IO) { AiProviderStore.load(app, secrets).selected(providerId) } ?: return@launch
            val chosenModel = modelEntryId?.let { id -> provider.models.firstOrNull { it.id == id && it.enabled } } ?: provider.defaultModel
            val config = AiConfig(provider).let { base ->
                if (chosenModel != null) base.copy(model = chosenModel.modelId, modelEntryId = chosenModel.id) else base
            }
            mutableState.update {
                it.copy(
                    config = config,
                    selectedProviderId = provider.id,
                    phase = if (!config.configured) AiPhase.ConfigMissing else AiPhase.Selecting,
                )
            }
        }
    }

    fun setRange(range: AiRange) {
        if (mutableState.value.range == range && range != AiRange.CUSTOM) return
        mutableState.update {
            it.copy(
                range = range,
                customSelection = false,
                prepared = AiPreparedPayload(emptyList(), "", 0, 0),
            )
        }
        loadConversations()
    }

    fun setCustomDateRange(startDate: LocalDate, endDate: LocalDate) {
        val normalized = AiCustomDateRange(startDate, endDate).normalized()
        mutableState.update {
            it.copy(
                range = AiRange.CUSTOM,
                customDateRange = normalized,
                customSelection = false,
                prepared = AiPreparedPayload(emptyList(), "", 0, 0),
            )
        }
        loadConversations()
    }

    fun toggleConversation(id: String) = mutableState.update { state ->
        val selected = state.selectedIds.toMutableSet().apply { if (!add(id)) remove(id) }.toSet()
        state.copy(
            selectedIds = selected,
            customSelection = true,
            prepared = AiPreparedPayload(emptyList(), "", 0, 0),
        )
    }

    fun selectAllConversations() = mutableState.update { state ->
        state.copy(
            selectedIds = state.conversations.mapTo(linkedSetOf()) { it.stableId },
            customSelection = false,
            prepared = AiPreparedPayload(emptyList(), "", 0, 0),
        )
    }

    fun selectOnlyConversations(ids: Set<String>) = mutableState.update { state ->
        val availableIds = state.conversations.mapTo(hashSetOf()) { it.stableId }
        val filtered = ids.filterTo(linkedSetOf()) { it in availableIds }
        state.copy(
            selectedIds = filtered,
            customSelection = filtered.size != availableIds.size,
            prepared = AiPreparedPayload(emptyList(), "", 0, 0),
        )
    }

    fun clearConversationSelection() = mutableState.update { state ->
        state.copy(
            selectedIds = emptySet(),
            customSelection = true,
            prepared = AiPreparedPayload(emptyList(), "", 0, 0),
        )
    }

    fun loadConversations() {
        viewModelScope.launch {
            mutableState.update { it.copy(loading = true) }
            val currentState = mutableState.value
            val window = timeWindow(currentState)
            runCatching {
                val settings = HistoryPreferences.snapshot(app)
                val list = if (!settings.enabled) {
                    emptyList()
                } else {
                    repository.conversationPageInRange(window.startMillis, window.endExclusiveMillis, 200)
                        .filterNot { it.stableId in settings.excludedStableConversationIds }
                }
                settings.enabled to list
            }.onSuccess { (enabled, list) ->
                mutableState.update { state ->
                    val availableIds = list.mapTo(linkedSetOf()) { it.stableId }
                    val nextSelected = if (state.customSelection) {
                        state.selectedIds.intersect(availableIds)
                    } else {
                        availableIds
                    }
                    state.copy(
                        historyEnabled = enabled,
                        conversations = list,
                        selectedIds = nextSelected,
                        loading = false,
                    )
                }
            }.onFailure {
                mutableState.update { it.copy(loading = false, phase = AiPhase.Error("无法读取本地记录")) }
            }
        }
    }

    fun preview() {
        val state = mutableState.value
        if (state.selectedIds.isEmpty()) {
            mutableState.update { it.copy(prepared = AiPreparedPayload(emptyList(), "", 0, 0)) }
            return
        }
        viewModelScope.launch {
            mutableState.update { it.copy(loading = true) }
            val window = timeWindow(state)
            runCatching {
                val all = state.selectedIds.flatMap { id ->
                    repository.conversationMessagesInRange(id, window.startMillis, window.endExclusiveMillis, AI_MAX_MESSAGES)
                }
                AiPromptBuilder.prepare(all, state.selectedIds)
            }.onSuccess { payload ->
                mutableState.update { it.copy(prepared = payload, loading = false) }
            }.onFailure {
                mutableState.update { it.copy(loading = false, phase = AiPhase.Error("解密失败，密钥可能已失效")) }
            }
        }
    }

    fun sendQuestion(rawQuestion: String) {
        val question = rawQuestion.trim()
        val state = mutableState.value
        if (question.isEmpty() || state.sending) return
        if (!state.config.configured) {
            mutableState.update { it.copy(phase = AiPhase.ConfigMissing) }
            return
        }
        AppTelemetry.trackFeatureUsed(getApplication(), "ai_chat")

        val priorTurns = state.chatTurns.filterNot { it.isError }
        val userTurn = AiChatTurn(role = AiChatRole.USER, text = question)
        mutableState.update {
            it.copy(
                chatTurns = priorTurns + userTurn,
                streamingText = "",
                sending = true,
                phase = AiPhase.Running,
            )
        }

        requestJob?.cancel()
        requestJob = viewModelScope.launch {
            var key: CharArray? = null
            try {
                val window = timeWindow(state)
                val (loadedKey, payload) = withContext(Dispatchers.IO) {
                    val secret = secrets.get(state.config.providerId)
                        ?: if (!state.config.requiresApiKey) CharArray(0)
                        else throw AiClientException("API Key 未配置，请先在设置中配置")
                    val prepared = if (state.selectedIds.isEmpty()) {
                        AiPreparedPayload(emptyList(), "", 0, 0)
                    } else {
                        val all = state.selectedIds.flatMap { id ->
                            repository.conversationMessagesInRange(id, window.startMillis, window.endExclusiveMillis, AI_MAX_MESSAGES)
                        }
                        AiPromptBuilder.prepare(all, state.selectedIds)
                    }
                    secret to prepared
                }
                key = loadedKey
                mutableState.update { it.copy(prepared = payload) }

                val outgoing = AiChatPromptPolicy.buildTurns(
                    contextPrompt = payload.prompt,
                    history = priorTurns,
                    userQuestion = question,
                )
                val reply = client.chat(
                    config = state.config,
                    apiKey = loadedKey,
                    systemPrompt = AiChatPromptPolicy.CHAT_SYSTEM,
                    messages = outgoing,
                    onDelta = { delta ->
                        mutableState.update { current ->
                            current.copy(streamingText = current.streamingText + delta)
                        }
                    },
                )
                mutableState.update { current ->
                    current.copy(
                        chatTurns = current.chatTurns + AiChatTurn(role = AiChatRole.ASSISTANT, text = reply),
                        streamingText = "",
                        sending = false,
                        phase = AiPhase.Success(reply),
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                mutableState.update { current ->
                    val partial = current.streamingText.trim()
                    val turns = if (partial.isNotEmpty()) {
                        current.chatTurns + AiChatTurn(role = AiChatRole.ASSISTANT, text = "$partial\n\n（已停止生成）")
                    } else current.chatTurns
                    current.copy(
                        chatTurns = turns,
                        streamingText = "",
                        sending = false,
                        phase = AiPhase.Selecting,
                    )
                }
                throw cancelled
            } catch (error: Throwable) {
                val safe = (error as? AiClientException)?.safeMessage ?: "请求失败，请稍后重试"
                mutableState.update { current ->
                    current.copy(
                        chatTurns = current.chatTurns + AiChatTurn(role = AiChatRole.ASSISTANT, text = safe, isError = true),
                        streamingText = "",
                        sending = false,
                        phase = AiPhase.Error(safe),
                    )
                }
            } finally {
                key?.fill('\u0000')
            }
        }
    }

    fun retryLastQuestion() {
        val state = mutableState.value
        if (state.sending) return
        val lastUserIndex = state.chatTurns.indexOfLast { it.role == AiChatRole.USER }
        if (lastUserIndex < 0) return
        val question = state.chatTurns[lastUserIndex].text
        mutableState.update { it.copy(chatTurns = state.chatTurns.take(lastUserIndex)) }
        sendQuestion(question)
    }

    fun newChat() {
        cancel()
        mutableState.update {
            it.copy(
                chatTurns = emptyList(),
                streamingText = "",
                sending = false,
                phase = if (it.config.configured) AiPhase.Selecting else AiPhase.ConfigMissing,
            )
        }
    }

    fun quickTest(providerId: String?, modelEntryId: String?, draft: AiProviderEntity?, temporaryKey: CharArray) {
        if (requestJob?.isActive == true) { temporaryKey.fill('\u0000'); return }
        val ownedKey = temporaryKey.copyOf(); temporaryKey.fill('\u0000')
        requestJob = viewModelScope.launch {
            mutableState.update { it.copy(testStatus = "测试中…") }
            var key: CharArray? = null
            try {
                val config = withContext(Dispatchers.IO) {
                    if (draft != null) {
                        key = ownedKey
                        AiConfig(endpoint = AiEndpointResolver.resolve(draft.baseUrl, draft.appendV1, draft.apiMode), model = draft.modelId, hasApiKey = true, providerName = draft.displayName, apiMode = draft.apiMode)
                    } else {
                        val p = AiProviderStore.load(app, secrets).providers.firstOrNull { it.id == providerId } ?: error("Provider 不存在")
                        val model = p.models.firstOrNull { it.id == modelEntryId } ?: p.defaultModel ?: error("模型未配置")
                        key = secrets.get(p.id) ?: if (!p.requiresApiKey) CharArray(0) else error("API Key 未配置")
                        AiConfig(p).copy(model = model.modelId, modelEntryId = model.id)
                    }
                }
                client.complete(config, requireNotNull(key), ProviderQuickTestPolicy.PROMPT)
                mutableState.update { it.copy(testStatus = "连接成功（响应正文未保存）") }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                mutableState.update { it.copy(testStatus = "测试已取消") }; throw cancelled
            } catch (error: Throwable) {
                val safe = (error as? AiClientException)?.safeMessage ?: when { error.message?.contains("Key") == true -> "凭据未配置"; else -> "配置或网络错误" }
                mutableState.update { it.copy(testStatus = "连接失败：$safe") }
            } finally { key?.fill('\u0000'); ownedKey.fill('\u0000') }
        }
    }

    fun testConnection() {
        val state = mutableState.value
        if (!state.config.configured) return
        requestJob?.cancel()
        requestJob = viewModelScope.launch {
            mutableState.update { it.copy(testStatus = "测试中…") }
            val key = withContext(Dispatchers.IO) { secrets.get(state.config.providerId) }
                ?: if (!state.config.requiresApiKey) CharArray(0)
                else run { mutableState.update { it.copy(testStatus = "连接失败：未配置 Key") }; return@launch }
            try {
                client.complete(state.config, key, "这是连接测试，不含聊天内容。请只回复 OK。")
                mutableState.update { it.copy(testStatus = "连接成功（响应正文未保存）") }
            } catch (_: Throwable) { mutableState.update { it.copy(testStatus = "连接失败") } }
            finally { key.fill('\u0000') }
        }
    }

    fun cancel() { requestJob?.cancel(); requestJob = null }
    private fun timeWindow(state: AiUiState): AiTimeWindow =
        AiRangePolicy.window(state.range, state.customDateRange, System.currentTimeMillis())
    override fun onCleared() { cancel(); super.onCleared() }
}
