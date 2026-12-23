package com.example

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppTab
import com.example.domain.ai.configureAppCheck
import com.example.ui.components.HudToastPill
import com.example.ui.components.LocalOrbQuality
import com.example.ui.screens.AgentScreen
import com.example.ui.screens.ConnectorsScreen
import com.example.ui.screens.KnowledgeScreen
import com.example.ui.screens.LiveModeOverlay
import com.example.ui.screens.SecurityScreen
import com.example.service.FloatingBubbleService
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import com.example.viewmodel.AegisViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private var isInPipMode by mutableStateOf(false)
    private var isLiveModeActiveForPip: Boolean = false
    private var pendingWidgetAction by mutableStateOf<Pair<Long, String>?>(null)
    private var pendingSharedImageUri by mutableStateOf<Pair<Long, Uri>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)
        captureWidgetIntent(intent)
        captureSharedImageIntent(intent)

        // STEP 2: Full-bleed AMOLED J.A.R.V.I.S. Turquesa edge-to-edge chrome
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(VoidBlack.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ObsidianSurface.toArgb())
        )

        setContent {
            AegisTheme {
                AegisCoreApp(
                    isInPipMode = isInPipMode,
                    pendingWidgetAction = pendingWidgetAction,
                    onConsumeWidgetAction = { pendingWidgetAction = null },
                    pendingSharedImageUri = pendingSharedImageUri,
                    onConsumeSharedImageUri = { pendingSharedImageUri = null },
                    onLiveModeChanged = { active ->
                        isLiveModeActiveForPip = active
                        syncAutoPipParams(active)
                    },
                    onEnterPipRequested = {
                        enterLivePipMode()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureWidgetIntent(intent)
        captureSharedImageIntent(intent)
    }

    private fun captureWidgetIntent(intent: Intent?) {
        // La actividad es exportada: un extra con tipo inesperado de otra
        // app no debe tumbar el arranque.
        val action = runCatching { intent?.getStringExtra(EXTRA_WIDGET_ACTION) }
            .getOrNull() ?: return
        pendingWidgetAction = System.currentTimeMillis() to action
        intent?.removeExtra(EXTRA_WIDGET_ACTION)
    }

    private fun captureSharedImageIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val mime = intent.type.orEmpty()
        if (!mime.startsWith("image/", ignoreCase = true)) return
        val uri: Uri? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }
        }.getOrNull()
        if (uri != null) {
            pendingSharedImageUri = System.currentTimeMillis() to uri
            intent.removeExtra(Intent.EXTRA_STREAM)
        }
    }

    companion object {
        const val EXTRA_WIDGET_ACTION = "extra_widget_action"
        const val WIDGET_ACTION_ASK = "ASK"
        const val WIDGET_ACTION_LIVE = "LIVE"
        const val WIDGET_ACTION_EVOLVE = "EVOLVE"
        const val WIDGET_ACTION_VOICE = "VOICE"
    }

    private fun isPipSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildLivePipParams(autoEnter: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(1, 1))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun syncAutoPipParams(liveActive: Boolean) {
        if (!isPipSupported()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                setPictureInPictureParams(buildLivePipParams(autoEnter = liveActive))
            } catch (_: Exception) {
                // Ignored on devices/emulators that block PiP parameter updates before layout
            }
        }
    }

    /**
     * Enters Picture-in-Picture mode with a 1:1 orb aspect ratio.
     * Returns true if PiP started successfully, false otherwise.
     */
    fun enterLivePipMode(): Boolean {
        if (!isPipSupported()) return false
        if (!isLiveModeActiveForPip) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                enterPictureInPictureMode(buildLivePipParams(autoEnter = true))
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 8.0–11 fallback (Android 12+ handles auto-enter via setAutoEnterEnabled(true))
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            isLiveModeActiveForPip &&
            !isInPipMode
        ) {
            enterLivePipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AegisCoreApp(
    isInPipMode: Boolean,
    pendingWidgetAction: Pair<Long, String>?,
    onConsumeWidgetAction: () -> Unit,
    pendingSharedImageUri: Pair<Long, Uri>?,
    onConsumeSharedImageUri: () -> Unit,
    onLiveModeChanged: (Boolean) -> Unit,
    onEnterPipRequested: () -> Boolean,
    viewModel: AegisViewModel = viewModel()
) {
    val context = LocalContext.current
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val isBusy by viewModel.isAgentBusy.collectAsStateWithLifecycle()
    val orbState by viewModel.orbState.collectAsStateWithLifecycle()
    val isLiveModeOpen by viewModel.isLiveModeOpen.collectAsStateWithLifecycle()
    val liveUserSubtitle by viewModel.liveUserSubtitle.collectAsStateWithLifecycle()
    val liveAgentSubtitle by viewModel.liveAgentSubtitle.collectAsStateWithLifecycle()
    val spokenSequence by viewModel.liveSpokenSequence.collectAsStateWithLifecycle()
    val isCameraHudActive by viewModel.isCameraHudActive.collectAsStateWithLifecycle()
    val isScreenHudActive by viewModel.isScreenHudActive.collectAsStateWithLifecycle()
    val airGapped by viewModel.airGappedMode.collectAsStateWithLifecycle()
    val executionMode by viewModel.executionMode.collectAsStateWithLifecycle()
    val isNetworkConnected by viewModel.isNetworkConnected.collectAsStateWithLifecycle()
    val strictShield by viewModel.strictPromptShield.collectAsStateWithLifecycle()
    val piiRedaction by viewModel.piiRedactionEnabled.collectAsStateWithLifecycle()
    val autoCacheOnline by viewModel.autoCacheOnlineAnswers.collectAsStateWithLifecycle()
    val devicePermissions by viewModel.devicePermissions.collectAsStateWithLifecycle()
    val knowledgeStats by viewModel.knowledgeStats.collectAsStateWithLifecycle()
    val articles by viewModel.filteredArticles.collectAsStateWithLifecycle()
    val customTools by viewModel.customTools.collectAsStateWithLifecycle()
    val episodicMemories by viewModel.episodicMemories.collectAsStateWithLifecycle()
    val pendingSyncTasks by viewModel.pendingSyncTasks.collectAsStateWithLifecycle()
    val macros by viewModel.macros.collectAsStateWithLifecycle()
    val isDeltaSyncing by viewModel.isDeltaSyncing.collectAsStateWithLifecycle()
    val deltaBannerDismissed by viewModel.deltaBannerDismissed.collectAsStateWithLifecycle()
    val highlightCustomTools by viewModel.highlightCustomTools.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedSourceFilter by viewModel.selectedSourceFilter.collectAsStateWithLifecycle()
    val learnState by viewModel.learnState.collectAsStateWithLifecycle()
    val connectors by viewModel.connectors.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val lastSafetyTest by viewModel.lastSafetyTest.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val savedResourceConfig by viewModel.savedResourceConfig.collectAsStateWithLifecycle()
    val effectiveResourceConfig by viewModel.effectiveResourceConfig.collectAsStateWithLifecycle()
    val resourceTelemetry by viewModel.resourceTelemetry.collectAsStateWithLifecycle()
    val queryEngineMode by viewModel.queryEngineMode.collectAsStateWithLifecycle()
    val evolutionState by viewModel.evolutionState.collectAsStateWithLifecycle()
    val userTwin by viewModel.userTwin.collectAsStateWithLifecycle()
    val constitutionRules by viewModel.constitutionRules.collectAsStateWithLifecycle()
    val knowledgeSynapses by viewModel.knowledgeSynapses.collectAsStateWithLifecycle()
    val evolutionProposals by viewModel.evolutionProposals.collectAsStateWithLifecycle()
    val lastReflectionReport by viewModel.lastReflectionReport.collectAsStateWithLifecycle()
    val isConsolidating by viewModel.isConsolidating.collectAsStateWithLifecycle()
    val backgroundLearningConfig by viewModel.backgroundLearningConfig.collectAsStateWithLifecycle()
    val isBgEvolving by viewModel.isBackgroundEvolutionRunning.collectAsStateWithLifecycle()
    val isFgEvolving by viewModel.isForegroundEvolving.collectAsStateWithLifecycle()
    val isEvolutionRunning = isBgEvolving || isFgEvolving
    val isBubbleRunning by FloatingBubbleService.isRunning.collectAsStateWithLifecycle()

    LaunchedEffect(pendingWidgetAction) {
        val action = pendingWidgetAction?.second ?: return@LaunchedEffect
        when (action) {
            MainActivity.WIDGET_ACTION_ASK -> {
                viewModel.selectTab(AppTab.AGENT)
            }
            MainActivity.WIDGET_ACTION_LIVE,
            MainActivity.WIDGET_ACTION_VOICE -> {
                // No abrir el modo de voz solo por un extra de intent: esta
                // actividad es exportada y otra app podría dispararlo. El
                // usuario confirma tocando el micrófono en la pantalla.
                viewModel.selectTab(AppTab.AGENT)
                viewModel.showNotice("Toca el micrófono para hablar con Aegis.")
            }
            MainActivity.WIDGET_ACTION_EVOLVE -> {
                // Tampoco autoenviar «evoluciona»: podría disparar búsquedas
                // en línea sin que el usuario lo pida en ese momento.
                viewModel.selectTab(AppTab.AGENT)
                viewModel.showNotice("Escribe «evoluciona» en el chat si quieres que me revise y aprenda.")
            }
        }
        onConsumeWidgetAction()
    }

    LaunchedEffect(pendingSharedImageUri) {
        if (pendingSharedImageUri != null) {
            viewModel.selectTab(AppTab.AGENT)
        }
    }

    LaunchedEffect(isLiveModeOpen) {
        onLiveModeChanged(isLiveModeOpen)
    }

    // Atrás desde Cerebro/Conectores/Seguridad vuelve a Agente antes de salir
    // de la app. En Modo Live manda el BackHandler propio del overlay.
    BackHandler(enabled = !isLiveModeOpen && !isInPipMode && selectedTab != AppTab.AGENT) {
        viewModel.selectTab(AppTab.AGENT)
    }

    LaunchedEffect(isInPipMode) {
        viewModel.setInPipOrBackground(isInPipMode)
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            viewModel.onCameraBitmapCaptured(bitmap.width, bitmap.height)
        } else {
            viewModel.stopCameraHud()
        }
    }


    val triggerCameraSafe = {
        viewModel.toggleCameraHud {
            // TakePicturePreview delega en la app de cámara del sistema:
            // no necesita permiso CAMERA propio.
            try {
                cameraPreviewLauncher.launch(null)
            } catch (_: Exception) {
                viewModel.stopCameraHud()
                viewModel.showNotice("Cámara no disponible en este dispositivo.")
            }
        }
    }

    LaunchedEffect(statusToast) {
        if (!statusToast.isNullOrBlank()) {
            delay(2500L)
            viewModel.clearToast()
        }
    }

    val isImeVisible = WindowInsets.isImeVisible

    CompositionLocalProvider(LocalOrbQuality provides effectiveResourceConfig.orbQuality) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Hide Scaffold (chat, input, bottom nav) completely while in minimalist PiP Live HUD
            if (!isInPipMode) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = VoidBlack,
                    contentWindowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    ),
                    bottomBar = {
                        // Hide bottom navigation bar when soft keyboard is open so bottom insets never stack
                        if (!isImeVisible) {
                            NavigationBar(
                                containerColor = ObsidianSurface,
                                tonalElevation = 4.dp,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val selected = tab == selectedTab
                                    val icon = when (tab) {
                                        AppTab.AGENT -> if (selected) Icons.Rounded.SmartToy else Icons.Outlined.SmartToy
                                        AppTab.KNOWLEDGE -> if (selected) Icons.Rounded.MenuBook else Icons.Outlined.MenuBook
                                        AppTab.CONNECTORS -> if (selected) Icons.Rounded.Hub else Icons.Outlined.Hub
                                        AppTab.SECURITY -> if (selected) Icons.Rounded.Security else Icons.Outlined.Security
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(tab) },
                                        modifier = Modifier.testTag("nav_tab_${tab.route}"),
                                        icon = {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = tab.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = AegisCyan,
                                            selectedTextColor = AegisCyan,
                                            indicatorColor = AegisCyan.copy(alpha = 0.16f),
                                            unselectedIconColor = TextSecondary,
                                            unselectedTextColor = TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            // Single authoritative IME inset across the entire app
                            .imePadding()
                    ) {
                        Crossfade(targetState = selectedTab, label = "tab_crossfade") { tab ->
                            when (tab) {
                                AppTab.AGENT -> AgentScreen(
                                    messages = messages,
                                    isBusy = isBusy,
                                    orbState = orbState,
                                    executionMode = executionMode,
                                    queryEngineMode = queryEngineMode,
                                    activeProfile = effectiveResourceConfig.profile,
                                    maxHistoryMessages = effectiveResourceConfig.maxHistoryMessages,
                                    onSelectQueryEngineMode = viewModel::setQueryEngineMode,
                                    isCameraHudActive = isCameraHudActive,
                                    isScreenHudActive = isScreenHudActive,
                                    pendingSyncCount = pendingSyncTasks.count { it.status == "PENDING" },
                                    isDeltaSyncing = isDeltaSyncing,
                                    deltaBannerDismissed = deltaBannerDismissed,
                                    macros = macros,
                                onProcessDeltaSync = viewModel::processPendingSyncQueue,
                                onDismissDeltaBanner = viewModel::dismissDeltaBanner,
                                onExecuteMacro = viewModel::executeMacro,
                                onSaveMacro = viewModel::saveMacro,
                                onDeleteMacro = viewModel::deleteMacro,
                                onActivateAirGapTotal = viewModel::activateAirGapTotal,
                                onStopSensors = {
                                    viewModel.stopCameraHud()
                                    if (isScreenHudActive) viewModel.toggleScreenReadHud()
                                },
                                onOpenLiveMode = viewModel::openLiveMode,
                                onToggleOnline = viewModel::setPreferOnline,
                                onAttachFile = viewModel::attachOfflineFile,
                                onSendMessage = { viewModel.sendMessage(it, speakInLive = false) },
                                onResolveHitl = viewModel::resolveHitl,
                                onResolvePermissionChange = viewModel::resolvePermissionChange,
                                onResolveToolProposal = viewModel::resolveToolProposal,
                                onResolveEvolutionSearch = viewModel::resolveEvolutionSearch,
                                onResolvePhoneAction = viewModel::resolvePhoneAction,
                                onInlineAction = viewModel::handleInlineAction,
                                onNavigateTab = viewModel::selectTab,
                                onNotify = viewModel::showNotice,
                                evolutionLevel = evolutionState.level,
                                isBubbleActive = isBubbleRunning,
                                onMessageFeedback = viewModel::submitMessageFeedback,
                                sharedImageUri = pendingSharedImageUri,
                                onConsumeSharedImage = onConsumeSharedImageUri
                            )
                            AppTab.KNOWLEDGE -> KnowledgeScreen(
                                stats = knowledgeStats,
                                articles = articles,
                                customTools = customTools,
                                episodicMemories = episodicMemories,
                                pendingSyncTasks = pendingSyncTasks,
                                macros = macros,
                                isDeltaSyncing = isDeltaSyncing,
                                highlightCustomTools = highlightCustomTools,
                                onConsumeHighlightCustomTools = viewModel::consumeHighlightCustomTools,
                                searchQuery = searchQuery,
                                selectedCategory = selectedCategory,
                                selectedSourceFilter = selectedSourceFilter,
                                learnState = learnState,
                                airGappedMode = airGapped,
                                isNetworkConnected = isNetworkConnected,
                                autoCacheOnline = autoCacheOnline,
                                onToggleAutoCache = viewModel::setAutoCacheOnline,
                                onSearchChange = viewModel::updateSearchQuery,
                                onCategoryChange = viewModel::selectCategory,
                                onSourceFilterChange = viewModel::selectSourceFilter,
                                onLearnFromSource = viewModel::learnFromSource,
                                onResetLearnState = viewModel::resetLearnState,
                                onDeleteArticle = viewModel::deleteArticle,
                                onDeleteCustomTool = viewModel::deleteCustomTool,
                                onRecordCustomToolUsage = viewModel::recordCustomToolUsage,
                                onAddEpisodicMemory = viewModel::addEpisodicMemory,
                                onUpdateEpisodicMemory = viewModel::updateEpisodicMemory,
                                onDeleteEpisodicMemory = viewModel::deleteEpisodicMemory,
                                onProcessDeltaSync = viewModel::processPendingSyncQueue,
                                onDeleteSyncTask = viewModel::deleteSyncTask,
                                onExecuteMacro = viewModel::executeMacro,
                                onSaveMacro = viewModel::saveMacro,
                                onDeleteMacro = viewModel::deleteMacro,
                                onExportJson = viewModel::exportMemoryJson,
                                onImportJson = viewModel::importMemoryJson,
                                onNotify = viewModel::showNotice,
                                evolutionState = evolutionState,
                                userTwin = userTwin,
                                synapses = knowledgeSynapses,
                                proposals = evolutionProposals,
                                lastReflectionReport = lastReflectionReport,
                                isConsolidating = isConsolidating,
                                onConsolidateMind = viewModel::consolidateMind,
                                onApproveProposal = viewModel::approveProposal,
                                onRejectProposal = viewModel::rejectProposal,
                                onRollbackProposal = viewModel::rollbackProposal,
                                onSaveUserTwin = viewModel::saveUserTwin,
                                onResetUserTwin = viewModel::resetUserTwin,
                                backgroundLearningConfig = backgroundLearningConfig,
                                isEcoMode = effectiveResourceConfig.profile == com.example.data.model.ResourceProfile.ECO,
                                isBackgroundEvolutionRunning = isEvolutionRunning,
                                onToggleBgLearning = viewModel::setBackgroundLearningEnabled,
                                onToggleSelfLearning = viewModel::setSelfLearningEnabled,
                                onToggleBgOnlyWifi = viewModel::setBackgroundOnlyOnWifi,
                                onToggleBgPauseLowBattery = viewModel::setBackgroundPauseOnLowBattery,
                                onToggleBgNotifications = viewModel::setBackgroundNotificationsEnabled,
                                onSelectBgIntervalHours = viewModel::setBackgroundIntervalHours,
                                onAddBgFocusTopic = viewModel::addBackgroundFocusTopic,
                                onRemoveBgFocusTopic = viewModel::removeBackgroundFocusTopic,
                                onRunBgEvolutionNow = viewModel::triggerAutonomousEvolutionNow
                            )
                            AppTab.CONNECTORS -> ConnectorsScreen(
                                connectors = connectors,
                                auditLogs = auditLogs,
                                onToggleConnected = viewModel::setConnectorConnected,
                                onChangePermission = viewModel::setConnectorPermission,
                                onTestRead = viewModel::testConnectorRead,
                                onTestWrite = viewModel::testConnectorWriteBlockedOrHitl
                            )
                            AppTab.SECURITY -> SecurityScreen(
                                airGappedMode = airGapped,
                                strictPromptShield = strictShield,
                                piiRedactionEnabled = piiRedaction,
                                autoCacheOnline = autoCacheOnline,
                                devicePermissions = devicePermissions,
                                episodicCount = episodicMemories.size,
                                lastSafetyTest = lastSafetyTest,
                                diagnostics = viewModel.deviceDiagnostics,
                                savedResourceConfig = savedResourceConfig,
                                resourceTelemetry = resourceTelemetry,
                                onSelectResourceProfile = viewModel::setResourceProfile,
                                onUpdateCustomResource = viewModel::updateCustomResourceConfig,
                                onRefreshTelemetry = viewModel::refreshResourceTelemetry,
                                onActivateAirGapTotal = viewModel::activateAirGapTotal,
                                onOpenBrainTab = { viewModel.selectTab(AppTab.KNOWLEDGE) },
                                onToggleAirGapped = viewModel::setAirGapped,
                                onToggleStrictShield = viewModel::setStrictShield,
                                onTogglePiiRedaction = viewModel::setPiiRedaction,
                                onToggleAutoCache = viewModel::setAutoCacheOnline,
                                onToggleCameraPerm = viewModel::setCameraPermission,
                                onToggleScreenPerm = viewModel::setScreenReadPermission,
                                onToggleAccessibilityPerm = viewModel::setAccessibilityPermission,
                                onToggleWakeWordPerm = viewModel::setBackgroundWakeWordPermission,
                                onToggleToolForgePerm = viewModel::setToolForgePermission,
                                onTogglePhoneActionsPerm = viewModel::setPhoneActionsPermission,
                                onUpdateWakeWord = viewModel::setWakeWord,
                                onRunSafetyTest = viewModel::runSafetyTest,
                                onExportJson = viewModel::exportMemoryJson,
                                onImportJson = viewModel::importMemoryJson,
                                onWipeMemory = viewModel::wipeMemory,
                                onNotify = viewModel::showNotice,
                                constitutionRules = constitutionRules,
                                onAddConstitutionRule = viewModel::addConstitutionRule,
                                onToggleConstitutionRule = viewModel::toggleConstitutionRule,
                                onDeleteCustomConstitutionRule = viewModel::deleteCustomConstitutionRule,
                                backgroundLearningConfig = backgroundLearningConfig,
                                isBackgroundEvolutionRunning = isEvolutionRunning,
                                onToggleBgLearning = viewModel::setBackgroundLearningEnabled,
                                onToggleSelfLearning = viewModel::setSelfLearningEnabled,
                                onToggleBgOnlyWifi = viewModel::setBackgroundOnlyOnWifi,
                                onToggleBgPauseLowBattery = viewModel::setBackgroundPauseOnLowBattery,
                                onToggleBgNotifications = viewModel::setBackgroundNotificationsEnabled,
                                onSelectBgIntervalHours = viewModel::setBackgroundIntervalHours,
                                onAddBgFocusTopic = viewModel::addBackgroundFocusTopic,
                                onRemoveBgFocusTopic = viewModel::removeBackgroundFocusTopic,
                                onRunBgEvolutionNow = viewModel::triggerAutonomousEvolutionNow
                            )
                        }
                    }
                }
            }
        }

        // Full-screen J.A.R.V.I.S. Turquesa Live Mode HUD Overlay (or minimalist PiP HUD when in PiP)
        AnimatedVisibility(
            visible = isLiveModeOpen || isInPipMode,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            LiveModeOverlay(
                orbState = orbState,
                executionMode = executionMode,
                permissions = devicePermissions,
                userSubtitle = liveUserSubtitle,
                agentSubtitle = liveAgentSubtitle,
                spokenSequence = spokenSequence,
                isCameraHudActive = isCameraHudActive,
                isScreenHudActive = isScreenHudActive,
                isInPipMode = isInPipMode,
                onEnterPip = {
                    val ok = onEnterPipRequested()
                    if (!ok) {
                        viewModel.showNotice("La ventana flotante no está disponible en este dispositivo.")
                    }
                },
                onSetOrbState = viewModel::setOrbState,
                onSubmitVoiceOrder = { viewModel.sendMessage(it, speakInLive = true) },
                onToggleCamera = triggerCameraSafe,
                onToggleScreenRead = viewModel::toggleScreenReadHud,
                onActivateAirGapTotal = viewModel::activateAirGapTotal,
                onClose = viewModel::closeLiveMode,
                onNotify = viewModel::showNotice
            )
        }

        // Top-center translucent turquoise HUD toast pill (hidden inside PiP window)
        if (!isInPipMode) {
            HudToastPill(
                message = statusToast,
                onDismiss = viewModel::clearToast,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 66.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
    }
}
