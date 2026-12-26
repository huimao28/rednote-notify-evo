package com.huimaotech.rednotenotifyevo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutTargetCoreTest {
    private val usable = ShortcutTargetCore.LauncherAccess(
        exported = true,
        activityEnabled = true,
        applicationEnabled = true,
        permission = null,
    )

    private val unexported = usable.copy(exported = false)
    private val permissionGated = usable.copy(permission = "com.xingin.xhs.PRIVATE")

    @Test
    fun selectResolvedActivityPrefersDedicatedDeepLinkHandlerOverLauncher() {
        val pkg = RedNoteSourceApp.PACKAGE_NAME
        val launcher = RedNoteSourceApp.DEFAULT_LAUNCHER_CLASS
        val deepLink = "com.xingin.xhs.deeplink.RouterActivity"

        val selected = ShortcutTargetCore.selectResolvedActivity(
            candidates = listOf(
                ShortcutTargetCore.ResolvedActivityCandidate(pkg, launcher, usable),
                ShortcutTargetCore.ResolvedActivityCandidate(pkg, "com.xingin.xhs.PrivateRouter", unexported),
                ShortcutTargetCore.ResolvedActivityCandidate(pkg, deepLink, usable),
            ),
            expectedPackage = pkg,
            launcherClassName = launcher,
        )

        assertNotNull(selected)
        assertEquals(deepLink, selected?.className)
    }

    @Test
    fun selectResolvedActivityRejectsForeignAndUnusableActivities() {
        val pkg = RedNoteSourceApp.PACKAGE_NAME
        val selected = ShortcutTargetCore.selectResolvedActivity(
            candidates = listOf(
                ShortcutTargetCore.ResolvedActivityCandidate("com.other.app", "com.other.DeepLink", usable),
                ShortcutTargetCore.ResolvedActivityCandidate(pkg, "com.xingin.xhs.Private", unexported),
                ShortcutTargetCore.ResolvedActivityCandidate(pkg, "com.xingin.xhs.Perm", permissionGated),
            ),
            expectedPackage = pkg,
            launcherClassName = RedNoteSourceApp.DEFAULT_LAUNCHER_CLASS,
        )
        assertNull(selected)
    }

    @Test
    fun extractRouteCanonicalizesDeepLinkRouteKeyWhileKeepingFullDataUri() {
        val uriA = "xhsdiscover://im/chat?conversation_id=grp_123&msg_id=10001&ts=1700001"
        val uriB = "xhsdiscover://im/chat?conversation_id=grp_123&msg_id=10002&ts=1700002"

        val routeA = ShortcutTargetCore.extractRoute(
            rawExtras = mapOf("msg_id" to 10001L),
            targetClass = "com.xingin.xhs.deeplink.RouterActivity",
            action = "android.intent.action.VIEW",
            dataUri = uriA,
        )
        val routeB = ShortcutTargetCore.extractRoute(
            rawExtras = mapOf("msg_id" to 10002L),
            targetClass = "com.xingin.xhs.deeplink.RouterActivity",
            action = "android.intent.action.VIEW",
            dataUri = uriB,
        )

        assertNotNull(routeA)
        assertNotNull(routeB)
        assertEquals(routeA?.routeKey, routeB?.routeKey)
        assertEquals("xhsdiscover://im/chat?conversation_id=grp_123", routeA?.routeKey)
        assertEquals(uriA, routeA?.dataUri)
        assertEquals(uriB, routeB?.dataUri)
    }

    @Test
    fun restorableRouteRejectsLegacyV1AndAcceptsV2() {
        val legacy = ShortcutTargetCore.OwnShortcut(
            id = "conv_abc",
            componentPackage = RedNoteSourceApp.PACKAGE_NAME,
            componentClass = RedNoteSourceApp.DEFAULT_LAUNCHER_CLASS,
            action = "android.intent.action.VIEW",
            dataUri = "xhsdiscover://im/chat?conversation_id=grp_123",
            extras = mapOf(ShortcutTargetCore.EXTRA_ROUTE_VERSION to 1),
        )
        assertNull(ShortcutTargetCore.restorableRoute("conv_abc", listOf(legacy)))

        val upgraded = legacy.copy(
            componentClass = "com.xingin.xhs.deeplink.RouterActivity",
            extras = mapOf(ShortcutTargetCore.EXTRA_ROUTE_VERSION to ShortcutTargetCore.ROUTE_VERSION),
        )
        val restored = ShortcutTargetCore.restorableRoute("conv_abc", listOf(upgraded))
        assertNotNull(restored)
        assertEquals("com.xingin.xhs.deeplink.RouterActivity", restored?.targetClass)
    }
}
