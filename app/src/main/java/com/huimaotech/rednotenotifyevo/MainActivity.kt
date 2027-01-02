@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.huimaotech.rednotenotifyevo

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NotificationFactory.ensureChannels(this)
        ConversationShortcuts.pruneOrphans(this)
        KeepAliveCoordinator.restoreIfEnabled(this)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        setContent { RedNoteNotifyEvoTheme { AppContent() } }
    }
}

@Composable
private fun AppContent(
    historyViewModel: HistoryViewModel = viewModel(),
    aiViewModel: AiViewModel = viewModel(),
    updateViewModel: AppUpdateViewModel = viewModel(),
) {
    val context = LocalContext.current
    val historyState by historyViewModel.state.collectAsStateWithLifecycle()
    val aiState by aiViewModel.state.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        AppTelemetry.trackAppOpen(context)
        updateViewModel.checkOnStartupIfAllowed()
    }
    // One snapshot write per navigation event: NavDisplay can never observe an empty stack.
    val backStackSaver = remember { listSaver<List<AppRoute>, String>(
        save = { stack -> stack.map(AppRouteSavePolicy::encode) },
        restore = { saved -> saved.mapNotNull(AppRouteSavePolicy::decode).ifEmpty { listOf(HomeRoute) } },
    ) }
    var backStack by rememberSaveable(stateSaver = backStackSaver) { mutableStateOf<List<AppRoute>>(listOf(HomeRoute)) }
    var lastNavigationWasPop by remember { mutableStateOf(false) }
    var lastNavigationWasTabSwitch by remember { mutableStateOf(false) }
    var aiFocusSignal by remember { mutableStateOf(0) }
    val current = backStack.lastOrNull() ?: HomeRoute
    val density = LocalDensity.current
    val defaultSuiteType = NavigationSuiteScaffoldDefaults.navigationSuiteType(currentWindowAdaptiveInfo())
    val aiImeVisible = WindowInsets.ime.getBottom(density) > 0
    val aiLayoutType = if (aiImeVisible) NavigationSuiteType.None else defaultSuiteType

    fun switchTab(tab: TopLevelTab) {
        lastNavigationWasPop = false
        lastNavigationWasTabSwitch = true
        backStack = TopLevelNavigationPolicy.switchStack(backStack, tab)
        historyViewModel.closeConversation()
    }
    fun openDetail(route: AppRoute) {
        when (route) {
            HistoryRoute -> AppTelemetry.trackFeatureUsed(context, "history")
            DiagnosticsRouteKey -> AppTelemetry.trackFeatureUsed(context, "diagnostics")
            else -> Unit
        }
        lastNavigationWasPop = false
        lastNavigationWasTabSwitch = false
        backStack = TopLevelNavigationPolicy.openDetail(backStack, route)
    }
    fun navigateBack() {
        if (backStack.size > 1) {
            lastNavigationWasPop = true
            lastNavigationWasTabSwitch = false
            if (backStack.last() is HistoryDetailRoute) historyViewModel.closeConversation()
            backStack = TopLevelNavigationPolicy.navigateBack(backStack)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        historyViewModel.onResume()
        aiViewModel.loadConversations()
    }

    NavDisplay(
        backStack = backStack,
        modifier = Modifier.fillMaxSize(),
        onBack = ::navigateBack,
        transitionSpec = {
            val isRootTabSwitch = initialState.previousEntries.isEmpty() && targetState.previousEntries.isEmpty()
            if (isRootTabSwitch) GoogleSettingsTransitions.tabSwitch() else GoogleSettingsTransitions.forward()
        },
        popTransitionSpec = { GoogleSettingsTransitions.backward() },
        predictivePopTransitionSpec = { swipeEdge -> GoogleSettingsTransitions.predictiveBack(swipeEdge) },
        entryProvider = entryProvider {
            screenEntry<HomeRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                TopLevelTabShell(
                    selectedTab = TopLevelTab.HOME,
                    layoutType = defaultSuiteType,
                    onSelectTab = ::switchTab,
                ) {
                    HomeScreen(
                        state = historyState,
                        onToggleRecording = historyViewModel::setRecordingEnabled,
                        onOpenHistory = { openDetail(HistoryRoute) },
                        onOpenConversation = { id ->
                            historyViewModel.openConversation(id)
                            openDetail(HistoryDetailRoute(id))
                        },
                        onOpenAi = {
                            aiFocusSignal++
                            switchTab(TopLevelTab.AI)
                        },
                        onAskPrompt = { prompt ->
                            switchTab(TopLevelTab.AI)
                            aiViewModel.sendQuestion(prompt)
                        },
                        onOpenSettings = { switchTab(TopLevelTab.SETTINGS) },
                    )
                }
            }
            screenEntry<HistoryRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                HistoryScreen(
                    state = historyState,
                    onBack = ::navigateBack,
                    onRange = historyViewModel::setRange,
                    onCustomDateRange = historyViewModel::setCustomDateRange,
                    onOpen = { id ->
                        historyViewModel.openConversation(id)
                        openDetail(HistoryDetailRoute(id))
                    },
                    onLoadMore = historyViewModel::loadMoreConversations,
                    onSearchQuery = historyViewModel::setSearchQuery,
                    onClear = historyViewModel::clearAll,
                )
            }
            screenEntry<HistoryDetailRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                HistoryDetailScreen(
                    state = historyState,
                    onBack = ::navigateBack,
                    onLoadMore = historyViewModel::loadMoreMessages,
                    onDelete = historyViewModel::deleteConversation,
                    onClear = historyViewModel::clearAll,
                )
            }
            screenEntry<AiRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                TopLevelTabShell(
                    selectedTab = TopLevelTab.AI,
                    layoutType = aiLayoutType,
                    onSelectTab = ::switchTab,
                ) {
                    AiSummaryScreen(
                        state = aiState,
                        actions = AiScreenActions(
                            setRange = aiViewModel::setRange,
                            setCustomDateRange = aiViewModel::setCustomDateRange,
                            selectProviderAndModel = aiViewModel::selectProviderAndModel,
                            toggleConversation = aiViewModel::toggleConversation,
                            selectAllConversations = aiViewModel::selectAllConversations,
                            selectOnlyConversations = aiViewModel::selectOnlyConversations,
                            clearConversationSelection = aiViewModel::clearConversationSelection,
                            preview = aiViewModel::preview,
                            sendQuestion = aiViewModel::sendQuestion,
                            stop = aiViewModel::cancel,
                            retryLast = aiViewModel::retryLastQuestion,
                            newChat = aiViewModel::newChat,
                            enableHistory = { historyViewModel.setRecordingEnabled(true) },
                            openProviders = { openDetail(ProviderListRoute) },
                        ),
                        focusSignal = aiFocusSignal,
                    )
                }
            }
            screenEntry<SettingsRouteKey>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                TopLevelTabShell(
                    selectedTab = TopLevelTab.SETTINGS,
                    layoutType = defaultSuiteType,
                    onSelectTab = ::switchTab,
                ) {
                    SettingsHomeRoute(
                        onOpenCategory = { category -> openDetail(SettingsCategoryRoute(category)) },
                        onOpenAbout = { openDetail(AboutRoute) },
                    )
                }
            }
            screenEntry<SettingsCategoryRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) { route ->
                SettingsCategoryScreen(
                    category = route.category,
                    onBack = ::navigateBack,
                    onOpenDiagnostics = { openDetail(DiagnosticsRouteKey) },
                    privacyContent = {
                        HistoryPrivacySettingsCard(
                            state = historyState,
                            onEnabled = historyViewModel::setRecordingEnabled,
                            onRetention = historyViewModel::setRetention,
                            onMaxRows = historyViewModel::setMaxRows,
                            onExcluded = historyViewModel::saveExcluded,
                            onClear = historyViewModel::clearAll,
                        )
                    },
                    aiContent = { ProviderSettingsSummary(aiState) { openDetail(ProviderListRoute) } },
                )
            }
            screenEntry<DiagnosticsRouteKey>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                DiagnosticsRoute(onBack = ::navigateBack)
            }
            screenEntry<ProviderListRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                ProviderListScreen(aiState, ::navigateBack, { openDetail(AddProviderChooseRoute) }, { openDetail(ProviderEditorRoute(it)) }, aiViewModel::setDefaultProvider)
            }
            screenEntry<AddProviderChooseRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                AddProviderScreen(aiState, ::navigateBack, AiInterfaceActions(aiViewModel::saveAiInterface, aiViewModel::setDefaultProvider))
            }
            screenEntry<ProviderEditorRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) { route ->
                ProviderEditorScreen(aiState, route.id, route.preset, ProviderEditorActions(aiViewModel::saveProvider, aiViewModel::deleteProvider, aiViewModel::clearProviderKey), ::navigateBack, { openDetail(ProviderModelsRoute(it)) }, { openDetail(ProviderQuickTestRoute(it)) })
            }
            screenEntry<ProviderModelsRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) { route ->
                ProviderModelsScreen(aiState, route.providerId, ::navigateBack, { modelId, alias -> aiViewModel.addProviderModel(route.providerId, modelId, alias) }, aiViewModel::deleteProviderModel, aiViewModel::refreshProviderModels)
            }
            screenEntry<ProviderQuickTestRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) { route ->
                ProviderQuickTestScreen(aiState, route.providerId, route.modelEntryId, ::navigateBack, aiViewModel::quickTest, aiViewModel::cancel)
            }
            screenEntry<AboutRoute>(
                isTop = { current == it },
                lastNavigationWasPop = { lastNavigationWasPop },
                lastNavigationWasTabSwitch = { lastNavigationWasTabSwitch },
            ) {
                AboutScreen(
                    onBack = ::navigateBack,
                    updateState = updateState,
                    onCheckUpdate = { updateViewModel.checkManually(context) },
                    onSelectChannel = updateViewModel::setChannel,
                    onSelectEndpoint = updateViewModel::setEndpoint,
                    onToggleAutoCheck = updateViewModel::setAutoCheckEnabled,
                )
            }
        },
    )

    updateState.availableUpdate?.let { info ->
        UpdateBottomSheet(
            currentVersion = updateState.currentVersion,
            updateInfo = info,
            channel = updateState.channel,
            downloadState = updateState.downloadState,
            onDismiss = updateViewModel::dismissUpdateSheet,
            onDownloadOrInstall = { updateViewModel.startDownloadAndInstall(context) },
            onCancelDownload = updateViewModel::cancelDownload,
            onOpenInBrowser = { context.openWebUrl(info.downloadUrl) },
        )
    }
}

@Composable
private fun TopLevelTabShell(
    selectedTab: TopLevelTab,
    layoutType: NavigationSuiteType,
    onSelectTab: (TopLevelTab) -> Unit,
    content: @Composable () -> Unit,
) {
    NavigationSuiteScaffold(
        layoutType = layoutType,
        navigationSuiteItems = {
            TopLevelTab.entries.forEach { tab ->
                item(
                    selected = selectedTab == tab,
                    onClick = { onSelectTab(tab) },
                    icon = { Icon(tab.icon(), contentDescription = tab.label) },
                    label = { Text(tab.label) },
                )
            }
        },
        content = content,
    )
}

private inline fun <reified R : AppRoute> EntryProviderScope<AppRoute>.screenEntry(
    crossinline isTop: (R) -> Boolean,
    crossinline lastNavigationWasPop: () -> Boolean,
    crossinline lastNavigationWasTabSwitch: () -> Boolean,
    crossinline content: @Composable (R) -> Unit,
) {
    entry<R> { route ->
        PredictiveBackSurface(
            isTopOfStack = isTop(route),
            lastNavigationWasPop = lastNavigationWasPop(),
            lastNavigationWasTabSwitch = lastNavigationWasTabSwitch(),
        ) {
            content(route)
        }
    }
}

private val PredictiveCornerEasing = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)

/**
 * Adds standard Android / Google Settings surface depth to NavDisplay scenes:
 * - Predictive-back exiting top screen smoothly rounds its corners (0 -> 28dp) and lifts with
 *   a shadow (0 -> 12dp) in lockstep with the seekable gesture progress.
 * - Underlying screens (entering during back or exiting during forward push) receive a subtle
 *   translucent scrim (0.14 <-> 0) so identical M3 surface tones separate cleanly.
 */
@Composable
private fun PredictiveBackSurface(
    isTopOfStack: Boolean,
    lastNavigationWasPop: Boolean,
    lastNavigationWasTabSwitch: Boolean,
    content: @Composable () -> Unit,
) {
    val transition = LocalNavAnimatedContentScope.current.transition
    var predictiveExiting by remember { mutableStateOf(false) }
    var underneathEntering by remember { mutableStateOf(false) }
    var underneathExiting by remember { mutableStateOf(false) }

    val currentState = transition.currentState
    val targetState = transition.targetState
    if (currentState == EnterExitState.Visible && targetState == EnterExitState.Visible) {
        predictiveExiting = false
        underneathEntering = false
        underneathExiting = false
    } else if (!lastNavigationWasTabSwitch) {
        if (currentState == EnterExitState.Visible && targetState == EnterExitState.PostExit) {
            if (isTopOfStack && !underneathExiting) {
                predictiveExiting = true
            } else if (!isTopOfStack && !lastNavigationWasPop && !predictiveExiting) {
                underneathExiting = true
            }
        } else if (currentState == EnterExitState.PreEnter && targetState == EnterExitState.Visible) {
            if (!isTopOfStack || lastNavigationWasPop) {
                underneathEntering = true
            }
        }
    }

    val cornerRadius by transition.animateDp(
        transitionSpec = {
            if (predictiveExiting) tween(durationMillis = GoogleSettingsTransitions.PREDICTIVE_BACK_MS, easing = PredictiveCornerEasing) else snap()
        },
        label = "PredictiveBackCorner",
    ) { state ->
        if (state == EnterExitState.PostExit && predictiveExiting) 28.dp else 0.dp
    }
    val elevation by transition.animateDp(
        transitionSpec = {
            if (predictiveExiting) tween(durationMillis = GoogleSettingsTransitions.PREDICTIVE_BACK_MS, easing = PredictiveCornerEasing) else snap()
        },
        label = "PredictiveBackElevation",
    ) { state ->
        if (state == EnterExitState.PostExit && predictiveExiting) 12.dp else 0.dp
    }
    val scrimAlpha by transition.animateFloat(
        transitionSpec = {
            if (underneathEntering || underneathExiting) {
                tween(durationMillis = GoogleSettingsTransitions.PREDICTIVE_BACK_MS, easing = LinearEasing)
            } else {
                snap()
            }
        },
        label = "SceneDepthScrim",
    ) { state ->
        when (state) {
            EnterExitState.PreEnter -> if (underneathEntering) 0.14f else 0f
            EnterExitState.PostExit -> if (underneathExiting) 0.14f else 0f
            EnterExitState.Visible -> 0f
        }
    }

    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val cornerPx = with(density) { cornerRadius.toPx() }
                if (cornerPx > 0.5f) {
                    shape = RoundedCornerShape(cornerPx)
                    clip = true
                    shadowElevation = with(density) { elevation.toPx() }
                }
            }
            .background(LocalAppGradient.current)
            .drawWithContent {
                drawContent()
                if (scrimAlpha > 0.001f) {
                    drawRect(Color.Black.copy(alpha = scrimAlpha))
                }
            },
    ) {
        content()
    }
}

private fun TopLevelTab.icon(): ImageVector = when (this) {
    TopLevelTab.HOME -> Icons.Default.Home
    TopLevelTab.AI -> Icons.Default.AutoAwesome
    TopLevelTab.SETTINGS -> Icons.Default.Settings
}
