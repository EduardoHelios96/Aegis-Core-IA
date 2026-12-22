package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AppTab
import com.example.domain.ai.configureAppCheck
import com.example.ui.screens.AgentScreen
import com.example.ui.screens.ConnectorsScreen
import com.example.ui.screens.KnowledgeScreen
import com.example.ui.screens.LiveModeOverlay
import com.example.ui.screens.SecurityScreen
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.AegisTheme
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import com.example.viewmodel.AegisViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        // STEP 2: Full-bleed AMOLED J.A.R.V.I.S. Turquesa edge-to-edge chrome
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(VoidBlack.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(ObsidianSurface.toArgb())
        )

        setContent {
            AegisTheme {
                AegisCoreApp()
            }
        }
    }
}

@Composable
private fun AegisCoreApp(viewModel: AegisViewModel = viewModel()) {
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
    val highlightCustomTools by viewModel.highlightCustomTools.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val learnState by viewModel.learnState.collectAsStateWithLifecycle()
    val connectors by viewModel.connectors.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val lastSafetyTest by viewModel.lastSafetyTest.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            viewModel.onCameraBitmapCaptured(bitmap.width, bitmap.height)
        } else {
            viewModel.stopCameraHud()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            try {
                cameraPreviewLauncher.launch(null)
            } catch (_: Exception) {
                viewModel.stopCameraHud()
                viewModel.showNotice("Cámara no disponible en este emulador.")
            }
        } else {
            viewModel.stopCameraHud()
            viewModel.showNotice("Permiso de cámara del sistema denegado.")
        }
    }

    val triggerCameraSafe = {
        viewModel.toggleCameraHud {
            val hasSysPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (hasSysPerm) {
                try {
                    cameraPreviewLauncher.launch(null)
                } catch (_: Exception) {
                    viewModel.stopCameraHud()
                    viewModel.showNotice("Cámara no disponible en este emulador.")
                }
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusToast) {
        statusToast?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = VoidBlack,
            contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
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
                                    maxLines = 1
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
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                Crossfade(targetState = selectedTab, label = "tab_crossfade") { tab ->
                    when (tab) {
                        AppTab.AGENT -> AgentScreen(
                            messages = messages,
                            isBusy = isBusy,
                            orbState = orbState,
                            executionMode = executionMode,
                            isCameraHudActive = isCameraHudActive,
                            isScreenHudActive = isScreenHudActive,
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
                            onInlineAction = viewModel::handleInlineAction,
                            onNavigateTab = viewModel::selectTab,
                            onNotify = viewModel::showNotice
                        )
                        AppTab.KNOWLEDGE -> KnowledgeScreen(
                            stats = knowledgeStats,
                            articles = articles,
                            customTools = customTools,
                            highlightCustomTools = highlightCustomTools,
                            onConsumeHighlightCustomTools = viewModel::consumeHighlightCustomTools,
                            searchQuery = searchQuery,
                            selectedCategory = selectedCategory,
                            learnState = learnState,
                            airGappedMode = airGapped,
                            isNetworkConnected = isNetworkConnected,
                            autoCacheOnline = autoCacheOnline,
                            onToggleAutoCache = viewModel::setAutoCacheOnline,
                            onSearchChange = viewModel::updateSearchQuery,
                            onCategoryChange = viewModel::selectCategory,
                            onLearnFromSource = viewModel::learnFromSource,
                            onResetLearnState = viewModel::resetLearnState,
                            onDeleteArticle = viewModel::deleteArticle,
                            onDeleteCustomTool = viewModel::deleteCustomTool,
                            onRecordCustomToolUsage = viewModel::recordCustomToolUsage,
                            onExportJson = viewModel::exportMemoryJson,
                            onImportJson = viewModel::importMemoryJson,
                            onNotify = viewModel::showNotice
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
                            lastSafetyTest = lastSafetyTest,
                            diagnostics = viewModel.deviceDiagnostics,
                            onToggleAirGapped = viewModel::setAirGapped,
                            onToggleStrictShield = viewModel::setStrictShield,
                            onTogglePiiRedaction = viewModel::setPiiRedaction,
                            onToggleAutoCache = viewModel::setAutoCacheOnline,
                            onToggleCameraPerm = viewModel::setCameraPermission,
                            onToggleScreenPerm = viewModel::setScreenReadPermission,
                            onToggleAccessibilityPerm = viewModel::setAccessibilityPermission,
                            onToggleWakeWordPerm = viewModel::setBackgroundWakeWordPermission,
                            onToggleToolForgePerm = viewModel::setToolForgePermission,
                            onUpdateWakeWord = viewModel::setWakeWord,
                            onRunSafetyTest = viewModel::runSafetyTest,
                            onExportJson = viewModel::exportMemoryJson,
                            onImportJson = viewModel::importMemoryJson,
                            onWipeMemory = viewModel::wipeMemory,
                            onNotify = viewModel::showNotice
                        )
                    }
                }
            }
        }

        // Full-screen J.A.R.V.I.S. Turquesa Live Mode HUD Overlay
        AnimatedVisibility(
            visible = isLiveModeOpen,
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
                onSetOrbState = viewModel::setOrbState,
                onSubmitVoiceOrder = { viewModel.sendMessage(it, speakInLive = true) },
                onToggleCamera = triggerCameraSafe,
                onToggleScreenRead = viewModel::toggleScreenReadHud,
                onClose = viewModel::closeLiveMode,
                onNotify = viewModel::showNotice
            )
        }
    }
}
