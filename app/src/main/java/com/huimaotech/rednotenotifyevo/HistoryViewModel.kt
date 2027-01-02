package com.huimaotech.rednotenotifyevo

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application.applicationContext
    private val repository = AndroidHistoryRepository.get(app)
    private val mutableState = MutableStateFlow(HistoryUiState())
    private var searchJob: Job? = null
    val state = mutableState.asStateFlow()

    init {
        refresh()
        viewModelScope.launch { HistoryEvents.changes.collectLatest { refresh() } }
    }

    fun onResume() = refresh()

    fun setRange(range: HistoryRange) {
        if (mutableState.value.range == range && range != HistoryRange.CUSTOM) return
        mutableState.update { it.copy(range = range) }
        refresh()
        rerunSearch()
    }

    fun setSearchQuery(query: String) {
        mutableState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            mutableState.update { it.copy(searchResults = emptyList(), searching = false, searchScanned = 0, searchTruncated = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            runSearch(query)
        }
    }

    private fun rerunSearch() {
        val query = mutableState.value.searchQuery
        if (query.isBlank()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { runSearch(query) }
    }

    private suspend fun runSearch(query: String) {
        if (!mutableState.value.settings.enabled) return
        mutableState.update { it.copy(searching = true, error = null) }
        val window = timeWindow(mutableState.value)
        runCatching { repository.searchMessages(query, window.startMillis, window.endExclusiveMillis) }
            .onSuccess { result ->
                if (mutableState.value.searchQuery != query) return@onSuccess
                mutableState.update {
                    it.copy(
                        searchResults = result.messages,
                        searchScanned = result.scanned,
                        searchTruncated = result.truncated,
                        searching = false,
                    )
                }
            }
            .onFailure { error ->
                mutableState.update { it.copy(searching = false) }
                showError(error)
            }
    }

    fun setCustomDateRange(startDate: LocalDate, endDate: LocalDate) {
        val normalized = AiCustomDateRange(startDate, endDate).normalized()
        mutableState.update { it.copy(range = HistoryRange.CUSTOM, customDateRange = normalized) }
        refresh()
        rerunSearch()
    }

    fun refresh() = viewModelScope.launch {
        mutableState.update { it.copy(loading = true, error = null) }
        val currentState = mutableState.value
        val window = timeWindow(currentState)
        runCatching {
            val settings = HistoryPreferences.snapshot(app)
            val stats = repository.stats()
            val page = if (settings.enabled) {
                repository.conversationPageInRange(window.startMillis, window.endExclusiveMillis, HISTORY_CONVERSATION_PAGE_SIZE)
            } else emptyList()
            val today = if (settings.enabled) {
                repository.conversationPage(cutoff(HistoryRange.TODAY), 50)
            } else emptyList()
            listOf(settings, stats, page, today)
        }.onSuccess { result ->
            @Suppress("UNCHECKED_CAST")
            val settings = result[0] as HistorySettingsSnapshot
            val stats = result[1] as HistoryStats
            @Suppress("UNCHECKED_CAST")
            val page = result[2] as List<ConversationHistorySummary>
            @Suppress("UNCHECKED_CAST")
            val today = result[3] as List<ConversationHistorySummary>
            mutableState.update {
                it.copy(
                    settings = settings,
                    stats = stats,
                    conversations = page,
                    todayConversations = today,
                    hasMoreConversations = page.size == HISTORY_CONVERSATION_PAGE_SIZE,
                    loading = false,
                    error = null,
                )
            }
        }.onFailure(::showError)
    }

    fun loadMoreConversations() = viewModelScope.launch {
        val current = mutableState.value
        if (current.loading || !current.hasMoreConversations) return@launch
        val window = timeWindow(current)
        mutableState.update { it.copy(loading = true) }
        runCatching {
            repository.conversationPageInRange(
                window.startMillis,
                window.endExclusiveMillis,
                HISTORY_CONVERSATION_PAGE_SIZE,
                current.conversations.size,
            )
        }
            .onSuccess { page ->
                mutableState.update {
                    it.copy(
                        conversations = it.conversations + page,
                        hasMoreConversations = page.size == HISTORY_CONVERSATION_PAGE_SIZE,
                        loading = false,
                    )
                }
            }
            .onFailure(::showError)
    }

    fun openConversation(stableId: String) {
        mutableState.update { it.copy(detailStableId = stableId, detailMessages = emptyList(), hasMoreMessages = true) }
        loadMoreMessages()
    }

    fun closeConversation() = mutableState.update { it.copy(detailStableId = null, detailMessages = emptyList(), hasMoreMessages = false) }

    fun loadMoreMessages() = viewModelScope.launch {
        val current = mutableState.value
        val id = current.detailStableId ?: return@launch
        if (current.loading || !current.hasMoreMessages) return@launch
        val window = timeWindow(current)
        mutableState.update { it.copy(loading = true, error = null) }
        runCatching {
            repository.conversationMessagesInRange(
                id,
                window.startMillis,
                window.endExclusiveMillis,
                HISTORY_PAGE_SIZE,
                current.detailMessages.size,
            )
        }
            .onSuccess { page -> mutableState.update { it.copy(detailMessages = it.detailMessages + page, hasMoreMessages = page.size == HISTORY_PAGE_SIZE, loading = false) } }
            .onFailure(::showError)
    }

    fun setRecordingEnabled(enabled: Boolean) = mutate {
        HistoryPreferences.setEnabled(app, enabled)
    }

    fun setRetention(retention: Retention) = mutate {
        HistoryPreferences.setRetention(app, retention)
        HistoryPolicy.cutoff(System.currentTimeMillis(), retention)?.let { repository.trimBefore(it) }
    }

    fun setMaxRows(maxRows: Int?) = mutate {
        val normalized = HistoryPolicy.normalizeMaxRows(maxRows)
        HistoryPreferences.setMaxRows(app, normalized)
        if (normalized != null) repository.trimToMaxRows(normalized)
    }

    fun saveExcluded(ids: Set<String>, deleteExisting: Boolean) = mutate {
        HistoryPreferences.setExcluded(app, ids)
        if (deleteExisting) ids.forEach { repository.deleteConversation(it) }
    }

    fun deleteConversation(stableId: String) = mutate {
        repository.deleteConversation(stableId)
        if (mutableState.value.detailStableId == stableId) closeConversation()
    }

    fun clearAll() = mutate {
        repository.clear()
        closeConversation()
    }

    private fun mutate(block: suspend () -> Unit) = viewModelScope.launch {
        runCatching { block() }
            .onSuccess { HistoryEvents.notifyChanged(); refresh() }
            .onFailure(::showError)
    }

    private fun cutoff(range: HistoryRange) = HistoryRangePolicy.cutoff(range, System.currentTimeMillis())
    private fun timeWindow(state: HistoryUiState): AiTimeWindow =
        HistoryRangePolicy.window(state.range, state.customDateRange, System.currentTimeMillis())
    private fun showError(error: Throwable) = mutableState.update { it.copy(loading = false, error = HistoryUiStatePolicy.mapError(error)) }
}
