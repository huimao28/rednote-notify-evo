package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigationPolicyTest {
    @Test fun `only home ai and settings are top level tabs`() {
        assertEquals(listOf(TopLevelTab.HOME, TopLevelTab.AI, TopLevelTab.SETTINGS), TopLevelTab.entries)
        assertTrue(TopLevelNavigationPolicy.isTopLevel(HomeRoute))
        assertTrue(TopLevelNavigationPolicy.isTopLevel(AiRoute))
        assertTrue(TopLevelNavigationPolicy.isTopLevel(SettingsRouteKey))
        assertFalse(TopLevelNavigationPolicy.isTopLevel(HistoryRoute))
        assertFalse(TopLevelNavigationPolicy.isTopLevel(HistoryDetailRoute("a")))
        assertFalse(TopLevelNavigationPolicy.isTopLevel(AboutRoute))
    }

    @Test fun `switching tab replaces stack and cannot grow forever`() {
        val detail = listOf<AppRoute>(HomeRoute, HistoryRoute, HistoryDetailRoute("a"))
        assertEquals(listOf<AppRoute>(SettingsRouteKey), TopLevelNavigationPolicy.switchStack(detail, TopLevelTab.SETTINGS))
        assertEquals(listOf<AppRoute>(SettingsRouteKey), TopLevelNavigationPolicy.switchStack(listOf(SettingsRouteKey), TopLevelTab.SETTINGS))
    }

    @Test fun `history belongs to home and about belongs to settings`() {
        assertEquals(TopLevelTab.HOME, TopLevelNavigationPolicy.tabFor(HistoryRoute))
        assertEquals(TopLevelTab.HOME, TopLevelNavigationPolicy.tabFor(HistoryDetailRoute("id")))
        assertEquals(TopLevelTab.SETTINGS, TopLevelNavigationPolicy.tabFor(AboutRoute))
    }

    @Test fun `opening standalone pages stacks cleanly and replaces duplicate details`() {
        val fromHome = TopLevelNavigationPolicy.openDetail(listOf(HomeRoute), HistoryRoute)
        assertEquals(listOf<AppRoute>(HomeRoute, HistoryRoute), fromHome)

        val detail = TopLevelNavigationPolicy.openDetail(fromHome, HistoryDetailRoute("old"))
        assertEquals(listOf<AppRoute>(HomeRoute, HistoryRoute, HistoryDetailRoute("old")), detail)

        val replaced = TopLevelNavigationPolicy.openDetail(detail, HistoryDetailRoute("new"))
        assertEquals(listOf<AppRoute>(HomeRoute, HistoryRoute, HistoryDetailRoute("new")), replaced)

        val about = TopLevelNavigationPolicy.openDetail(listOf(SettingsRouteKey), AboutRoute)
        assertEquals(listOf<AppRoute>(SettingsRouteKey, AboutRoute), about)
        assertEquals(listOf<AppRoute>(SettingsRouteKey), TopLevelNavigationPolicy.navigateBack(about))
    }

    @Test fun `settings categories use unified back stack and round-trip persistence`() {
        for (category in SettingsCategory.entries) {
            val route = SettingsCategoryRoute(category)
            assertFalse(TopLevelNavigationPolicy.isTopLevel(route))
            assertEquals(TopLevelTab.SETTINGS, TopLevelNavigationPolicy.tabFor(route))
            assertEquals(route, AppRouteSavePolicy.decode(AppRouteSavePolicy.encode(route)))
        }
        val opened = TopLevelNavigationPolicy.openDetail(listOf(SettingsRouteKey), SettingsCategoryRoute(SettingsCategory.AI))
        val providers = TopLevelNavigationPolicy.openDetail(opened, ProviderListRoute)
        assertEquals(
            listOf<AppRoute>(SettingsRouteKey, SettingsCategoryRoute(SettingsCategory.AI), ProviderListRoute),
            providers,
        )
        assertEquals(opened, TopLevelNavigationPolicy.navigateBack(providers))
        assertEquals(listOf<AppRoute>(SettingsRouteKey), TopLevelNavigationPolicy.navigateBack(opened))
    }
}
