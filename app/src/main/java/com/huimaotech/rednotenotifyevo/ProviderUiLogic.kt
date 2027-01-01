package com.huimaotech.rednotenotifyevo

/** Pure Provider UI policies kept outside Compose/ViewModel for deterministic tests. */
object ProviderQuickTestPolicy {
    const val PROMPT = "ping"
}

object ProviderUiReducer {
    fun loaded(old: AiUiState, providerConfig: AiProviderConfig, message: String? = null): AiUiState {
        val selected = providerConfig.defaultProvider ?: providerConfig.selected(old.selectedProviderId)
        val baseConfig = selected?.let(::AiConfig) ?: AiConfig()
        val keptModel = selected?.models?.firstOrNull {
            it.id == old.config.modelEntryId && it.enabled && old.config.providerId == selected.id
        }
        val config = if (keptModel != null) baseConfig.copy(model = keptModel.modelId, modelEntryId = keptModel.id) else baseConfig
        return old.copy(
            config = config,
            providers = providerConfig.providers,
            selectedProviderId = selected?.id,
            providerOperationRunning = false,
            providerOperationMessage = message,
            providerOperationError = false,
            phase = when {
                !config.configured -> AiPhase.ConfigMissing
                old.selectedIds.isEmpty() -> AiPhase.Selecting
                else -> old.phase
            },
        )
    }
}

object ProviderFallbackPolicy {
    fun providerAfterRemoval(providers: List<AiProviderEntity>, removedId: String): String? =
        providers.firstOrNull { it.id != removedId && it.enabled }?.id

    fun modelAfterRemoval(models: List<AiProviderModelEntry>, removedId: String): String? =
        models.firstOrNull { it.id != removedId && it.enabled }?.id
}
