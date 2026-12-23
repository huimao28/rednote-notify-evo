package com.huimaotech.rednotenotifyevo

enum class AppDestination { SETTINGS, ABOUT, DIAGNOSTICS }

/** Compatibility policy retained for existing state restoration tests and old saved values. */
object AppNavigationPolicy {
    fun restore(value: String?): AppDestination =
        AppDestination.entries.firstOrNull { it.name == value } ?: AppDestination.SETTINGS

    fun backTarget(destination: AppDestination): AppDestination? = when (destination) {
        AppDestination.SETTINGS -> null
        AppDestination.ABOUT, AppDestination.DIAGNOSTICS -> AppDestination.SETTINGS
    }
}

enum class SettingsCategory(val title: String) {
    PERMISSIONS("权限状态"),
    CORE("通知功能"),
    PRIVACY("隐私与本地记录"),
    AI("AI Provider"),
    BACKGROUND("后台可靠性"),
    BUBBLES("气泡聊天与学习"),
    APPEARANCE("外观"),
    DIAGNOSTICS("诊断与监听"),
}

sealed interface AppRoute
data object HomeRoute : AppRoute
data object HistoryRoute : AppRoute
data object AiRoute : AppRoute
data object SettingsRouteKey : AppRoute
data class SettingsCategoryRoute(val category: SettingsCategory) : AppRoute
data object AboutRoute : AppRoute
data object DiagnosticsRouteKey : AppRoute
data class HistoryDetailRoute(val stableId: String) : AppRoute
data object ProviderListRoute : AppRoute
data object AddProviderChooseRoute : AppRoute
data class ProviderEditorRoute(val id: String? = null, val preset: String? = null) : AppRoute
data class ProviderModelsRoute(val providerId: String) : AppRoute
data class ProviderQuickTestRoute(val providerId: String? = null, val modelEntryId: String? = null) : AppRoute

enum class TopLevelTab(val route: AppRoute, val label: String) {
    HOME(HomeRoute, "首页"),
    AI(AiRoute, "AI助手"),
    SETTINGS(SettingsRouteKey, "设置"),
}

object AppRouteSavePolicy {
    fun encode(route: AppRoute): String = when (route) {
        HomeRoute -> "home"; HistoryRoute -> "history"; AiRoute -> "ai"
        SettingsRouteKey -> "settings"; AboutRoute -> "about"; DiagnosticsRouteKey -> "diagnostics"
        is SettingsCategoryRoute -> "settings-category:${route.category.name}"
        is HistoryDetailRoute -> "history-detail:${route.stableId}"
        ProviderListRoute -> "providers"; AddProviderChooseRoute -> "provider-add"
        is ProviderEditorRoute -> "provider-edit:${route.id.orEmpty()}:${route.preset.orEmpty()}"
        is ProviderModelsRoute -> "provider-models:${route.providerId}"
        is ProviderQuickTestRoute -> "provider-test:${route.providerId.orEmpty()}:${route.modelEntryId.orEmpty()}"
    }
    fun decode(value: String): AppRoute? = when {
        value == "home" -> HomeRoute; value == "history" -> HistoryRoute; value == "ai" -> AiRoute
        value == "settings" -> SettingsRouteKey; value == "about" -> AboutRoute; value == "diagnostics" -> DiagnosticsRouteKey
        value.startsWith("settings-category:") -> runCatching {
            SettingsCategory.valueOf(value.substringAfter("settings-category:"))
        }.getOrNull()?.let(::SettingsCategoryRoute)
        value.startsWith("history-detail:") -> HistoryDetailRoute(value.substringAfter("history-detail:"))
        value == "providers" -> ProviderListRoute; value == "provider-add" -> AddProviderChooseRoute
        value.startsWith("provider-edit:") -> value.removePrefix("provider-edit:").split(":", limit=2).let { ProviderEditorRoute(it[0].ifBlank { null }, it.getOrNull(1)?.ifBlank { null }) }
        value.startsWith("provider-models:") -> ProviderModelsRoute(value.substringAfter("provider-models:"))
        value.startsWith("provider-test:") -> value.removePrefix("provider-test:").split(":", limit=2).let { ProviderQuickTestRoute(it[0].ifBlank { null }, it.getOrNull(1)?.ifBlank { null }) }
        else -> null
    }
}

object TopLevelNavigationPolicy {
    fun isTopLevel(route: AppRoute): Boolean =
        route == HomeRoute || route == AiRoute || route == SettingsRouteKey

    fun tabFor(route: AppRoute): TopLevelTab = when (route) {
        HomeRoute, HistoryRoute, is HistoryDetailRoute -> TopLevelTab.HOME
        AiRoute -> TopLevelTab.AI
        SettingsRouteKey, is SettingsCategoryRoute, AboutRoute, DiagnosticsRouteKey, ProviderListRoute, AddProviderChooseRoute, is ProviderEditorRoute, is ProviderModelsRoute, is ProviderQuickTestRoute -> TopLevelTab.SETTINGS
    }

    /** Selecting a tab replaces the visible stack, so repeated taps never accumulate destinations. */
    fun switchStack(current: List<AppRoute>, tab: TopLevelTab): List<AppRoute> =
        if (current.size == 1 && current.firstOrNull() == tab.route) current else listOf(tab.route)

    fun openDetail(current: List<AppRoute>, detail: AppRoute): List<AppRoute> {
        val base = current.ifEmpty { listOf(HomeRoute) }.filterNot { existing ->
            when (detail) {
                is HistoryDetailRoute -> existing is HistoryDetailRoute
                HistoryRoute -> existing == HistoryRoute || existing is HistoryDetailRoute
                AboutRoute -> existing == AboutRoute
                DiagnosticsRouteKey -> existing == DiagnosticsRouteKey
                else -> existing == detail
            }
        }
        return (base + detail).ifEmpty { listOf(HomeRoute) }
    }

    fun navigateBack(current: List<AppRoute>): List<AppRoute> =
        if (current.size > 1) current.dropLast(1) else current.ifEmpty { listOf(HomeRoute) }
}
