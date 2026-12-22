package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.AppTab
import com.example.data.model.AttachedFileSummary
import com.example.data.model.ChatInlineAction
import com.example.data.model.ChatMessageUi
import com.example.data.model.ExecutionMode
import com.example.data.model.InlineActionType
import com.example.data.model.LearnedCardSummary
import com.example.data.model.MacroDefinitionUi
import com.example.data.model.MessageSender
import com.example.data.model.QueryEngineMode
import com.example.data.model.ResourceProfile
import com.example.domain.knowledge.CompressionUtil
import com.example.ui.components.CapabilitiesHudCard
import com.example.ui.components.DeltaSyncBanner
import com.example.ui.components.ExecutionPlanCard
import com.example.ui.components.HarvestProgressHudCard
import com.example.ui.components.HitlApprovalCard
import com.example.ui.components.JarvisCoreOrb
import com.example.ui.components.LocalUtilityHudCard
import com.example.ui.components.MacrosModalBottomSheet
import com.example.ui.components.OrbState
import com.example.ui.components.PermissionEscalationCard
import com.example.ui.components.RagCitationTelemetryBar
import com.example.ui.components.StatusPill
import com.example.ui.components.ToolProposalPreviewCard
import com.example.ui.components.hudCornerBrackets
import com.example.ui.components.parseBoldMarkdown
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.DriveBlue
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack
import java.util.Locale

private data class QuickChipItem(
    val label: String,
    val isAccent: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun AgentScreen(
    messages: List<ChatMessageUi>,
    isBusy: Boolean,
    orbState: OrbState,
    executionMode: ExecutionMode,
    queryEngineMode: QueryEngineMode = QueryEngineMode.AUTO,
    activeProfile: ResourceProfile = ResourceProfile.BALANCED,
    maxHistoryMessages: Int = 15,
    onSelectQueryEngineMode: (QueryEngineMode) -> Unit = {},
    isCameraHudActive: Boolean,
    isScreenHudActive: Boolean,
    pendingSyncCount: Int,
    isDeltaSyncing: Boolean,
    deltaBannerDismissed: Boolean,
    macros: List<MacroDefinitionUi>,
    onProcessDeltaSync: () -> Unit,
    onDismissDeltaBanner: () -> Unit,
    onExecuteMacro: (MacroDefinitionUi) -> Unit,
    onSaveMacro: (MacroDefinitionUi) -> Unit,
    onDeleteMacro: (String) -> Unit,
    onActivateAirGapTotal: () -> Unit,
    onStopSensors: () -> Unit,
    onOpenLiveMode: () -> Unit,
    onToggleOnline: (Boolean) -> Unit,
    onAttachFile: (Uri) -> Unit,
    onSendMessage: (String) -> Unit,
    onResolveHitl: (ChatMessageUi, Boolean) -> Unit,
    onResolvePermissionChange: (ChatMessageUi, Boolean) -> Unit,
    onResolveToolProposal: (ChatMessageUi, Boolean) -> Unit,
    onInlineAction: (ChatInlineAction, AttachedFileSummary?) -> Unit,
    onNavigateTab: (AppTab) -> Unit,
    onNotify: (String) -> Unit,
    evolutionLevel: Int = 1,
    onMessageFeedback: (ChatMessageUi, Int) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var inputText by remember { mutableStateOf("") }
    var showOrbMenu by remember { mutableStateOf(false) }
    var showMacrosSheet by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val displayedMessages = remember(messages, maxHistoryMessages) {
        messages.takeLast(maxHistoryMessages.coerceAtLeast(1))
    }
    val hiddenHistoryCount = (messages.size - displayedMessages.size).coerceAtLeast(0)

    // Zero-permission Android SAF file picker (supports txt, md, csv, json, html, pdf, docx, xlsx, images)
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onAttachFile(uri)
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            inputText = spoken
        }
    }

    val launchVoice = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("es", "ES").toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con Aegis Core...")
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: Exception) {
            onNotify("Dictado por voz no disponible en este emulador/dispositivo; usa el teclado.")
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchVoice()
        else onNotify("Permiso de micrófono denegado. Puedes escribir tu orden directamente.")
    }

    LaunchedEffect(displayedMessages.size, hiddenHistoryCount, imeBottomPx) {
        if (displayedMessages.isNotEmpty()) {
            val offset = if (hiddenHistoryCount > 0) 1 else 0
            listState.animateScrollToItem(displayedMessages.size - 1 + offset)
        }
    }

    val targetAccent = when (executionMode) {
        ExecutionMode.AIR_GAPPED -> GuardAmber
        ExecutionMode.ONLINE_GEMINI -> AegisCyan
        ExecutionMode.ONLINE_NO_NETWORK -> DriveBlue
        ExecutionMode.OFFLINE_LOCAL -> NeuralEmerald
    }
    val modeColor by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 320),
        label = "mode_accent"
    )
    val modeIcon = when (executionMode) {
        ExecutionMode.AIR_GAPPED -> Icons.Rounded.AirplanemodeActive
        ExecutionMode.ONLINE_GEMINI -> Icons.Rounded.CloudQueue
        ExecutionMode.ONLINE_NO_NETWORK -> Icons.Rounded.CloudOff
        ExecutionMode.OFFLINE_LOCAL -> Icons.Rounded.Shield
    }

    val quickChips = remember(executionMode) {
        when (executionMode) {
            ExecutionMode.OFFLINE_LOCAL -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Recuerdos") { onSendMessage("¿Qué recuerdas de mí?") },
                QuickChipItem("Activar Online") { onToggleOnline(true) },
                QuickChipItem("Adjuntar archivo") {
                    filePickerLauncher.launch(arrayOf("*/*"))
                },
                QuickChipItem("Buscar en Cerebro") { onNavigateTab(AppTab.KNOWLEDGE) }
            )
            ExecutionMode.ONLINE_GEMINI -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Recuerdos") { onSendMessage("¿Qué recuerdas de mí?") },
                QuickChipItem("Aprender tema") { inputText = "Aprende sobre " },
                QuickChipItem("Pasar a Offline") { onToggleOnline(false) },
                QuickChipItem("Leer Gmail") { onSendMessage("Lee mis correos en Gmail") },
                QuickChipItem("Adjuntar archivo") {
                    filePickerLauncher.launch(arrayOf("*/*"))
                }
            )
            ExecutionMode.ONLINE_NO_NETWORK -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Pasar a Offline") { onToggleOnline(false) },
                QuickChipItem("Buscar en Cerebro") { onNavigateTab(AppTab.KNOWLEDGE) }
            )
            ExecutionMode.AIR_GAPPED -> listOf(
                QuickChipItem("Macros", isAccent = true) { showMacrosSheet = true },
                QuickChipItem("Modo Live", isAccent = true) { onOpenLiveMode() },
                QuickChipItem("¿Qué puedes hacer?") { onSendMessage("¿Qué puedes hacer?") },
                QuickChipItem("Mis notas") { onSendMessage("Mis notas") },
                QuickChipItem("Abrir Seguridad") { onNavigateTab(AppTab.SECURITY) },
                QuickChipItem("Buscar en Cerebro") { onNavigateTab(AppTab.KNOWLEDGE) }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DeepTeal.copy(alpha = 0.20f),
                        VoidBlack,
                        VoidBlack
                    ),
                    endY = 460f
                )
            )
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // J.A.R.V.I.S. Turquesa HUD Header with live Orb + Mode toggle + Live button
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface.copy(alpha = 0.88f),
                border = BorderStroke(0.8.dp, modeColor.copy(alpha = 0.30f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { showOrbMenu = true }
                                    .testTag("orb_quick_menu_trigger"),
                                contentAlignment = Alignment.Center
                            ) {
                                JarvisCoreOrb(
                                    size = 40.dp,
                                    state = if (isBusy) OrbState.THINKING else orbState,
                                    evolutionLevel = evolutionLevel
                                )
                            }
                            DropdownMenu(
                                expanded = showOrbMenu,
                                onDismissRequest = { showOrbMenu = false },
                                containerColor = ObsidianSurface
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "AIR-GAP TOTAL (Pánico)",
                                            color = ThreatCrimson,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.AirplanemodeActive, contentDescription = null, tint = ThreatCrimson)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        onActivateAirGapTotal()
                                    },
                                    modifier = Modifier.testTag("orb_menu_air_gap_total")
                                )
                                HorizontalDivider(color = StructuralBorder)
                                DropdownMenuItem(
                                    text = { Text("Macros Rápidas", color = TextPrimary) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = AegisCyan)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        showMacrosSheet = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Abrir Modo Live", color = TextPrimary) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = NeuralEmerald)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        onOpenLiveMode()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ver Seguridad", color = TextPrimary) },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Security, contentDescription = null, tint = TextSecondary)
                                    },
                                    onClick = {
                                        showOrbMenu = false
                                        onNavigateTab(AppTab.SECURITY)
                                    }
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "AEGIS CORE",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = if (executionMode == ExecutionMode.AIR_GAPPED) {
                                    "HUD · Air-Gap · ${activeProfile.shortTag}"
                                } else {
                                    "${queryEngineMode.headerSubtitle} · ${activeProfile.shortTag}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Dedicated Live Mode HUD Trigger
                        IconButton(
                            onClick = onOpenLiveMode,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AegisCyan.copy(alpha = 0.14f))
                                .testTag("open_live_mode_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Abrir Modo Live",
                                tint = AegisCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    when (executionMode) {
                                        ExecutionMode.AIR_GAPPED -> {
                                            onNotify("Modo Air-Gapped activo. Desactívalo en Seguridad para cambiar.")
                                            onNavigateTab(AppTab.SECURITY)
                                        }
                                        ExecutionMode.ONLINE_GEMINI, ExecutionMode.ONLINE_NO_NETWORK -> onToggleOnline(false)
                                        ExecutionMode.OFFLINE_LOCAL -> onToggleOnline(true)
                                    }
                                }
                                .testTag("mode_toggle_pill"),
                            shape = RoundedCornerShape(50),
                            color = modeColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, modeColor.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = executionMode.badgeLabel,
                                    tint = modeColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = when (executionMode) {
                                        ExecutionMode.AIR_GAPPED -> "AIR"
                                        ExecutionMode.ONLINE_GEMINI -> "ONLINE"
                                        ExecutionMode.ONLINE_NO_NETWORK -> "SIN RED"
                                        ExecutionMode.OFFLINE_LOCAL -> "OFFLINE"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = modeColor,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Compact HUD Query Engine Selector Strip (Auto | Gemini | Wikipedia | DuckDuckGo | arXiv | Offline)
            val effectiveChipEngine = if (executionMode == ExecutionMode.AIR_GAPPED) {
                QueryEngineMode.OFFLINE
            } else {
                queryEngineMode
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = VoidBlack.copy(alpha = 0.92f),
                border = BorderStroke(0.5.dp, StructuralBorder.copy(alpha = 0.65f))
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("engine_selector_strip"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(QueryEngineMode.entries, key = { it.name }) { mode ->
                        val isSelected = effectiveChipEngine == mode
                        val chipAccent = when (mode) {
                            QueryEngineMode.AUTO -> AegisCyan
                            QueryEngineMode.GEMINI -> AegisCyan
                            QueryEngineMode.WIKIPEDIA,
                            QueryEngineMode.DUCKDUCKGO,
                            QueryEngineMode.ARXIV -> NeuralEmerald
                            QueryEngineMode.OFFLINE -> GuardAmber
                        }
                        val chipIcon = when (mode) {
                            QueryEngineMode.AUTO -> Icons.Rounded.AutoAwesome
                            QueryEngineMode.GEMINI -> Icons.Rounded.CloudQueue
                            QueryEngineMode.WIKIPEDIA -> Icons.Rounded.Public
                            QueryEngineMode.DUCKDUCKGO -> Icons.Rounded.TravelExplore
                            QueryEngineMode.ARXIV -> Icons.Rounded.Science
                            QueryEngineMode.OFFLINE -> Icons.Rounded.CloudOff
                        }
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable { onSelectQueryEngineMode(mode) }
                                .testTag("engine_chip_${mode.name.lowercase()}"),
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) chipAccent.copy(alpha = 0.18f) else ObsidianSurface,
                            border = BorderStroke(
                                width = if (isSelected) 1.25.dp else 0.7.dp,
                                color = if (isSelected) chipAccent.copy(alpha = 0.92f) else StructuralBorder
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = chipIcon,
                                    contentDescription = mode.label,
                                    tint = if (isSelected) chipAccent else TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) chipAccent else TextSecondary,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Delta Sync Queue Banner (visible when Online + queued tasks pending or syncing)
            if ((executionMode == ExecutionMode.ONLINE_GEMINI && pendingSyncCount > 0 && !deltaBannerDismissed) || isDeltaSyncing) {
                DeltaSyncBanner(
                    pendingCount = pendingSyncCount,
                    isSyncing = isDeltaSyncing,
                    onProcessNow = onProcessDeltaSync,
                    onDismiss = onDismissDeltaBanner
                )
            }

            // Active Camera/Screen HUD indicator strip
            if (isCameraHudActive || isScreenHudActive) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onStopSensors() },
                    color = AegisCyan.copy(alpha = 0.12f),
                    border = BorderStroke(0.5.dp, AegisCyan.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                if (isCameraHudActive) append("● Cámara activa  ")
                                if (isScreenHudActive) append("● Pantalla activa")
                            }.trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = AegisCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Detener",
                            style = MaterialTheme.typography.labelSmall,
                            color = ThreatCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Chat list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hiddenHistoryCount > 0) {
                    item(key = "history_cap_notice") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onNavigateTab(AppTab.SECURITY) }
                                .testTag("history_cap_notice"),
                            shape = RoundedCornerShape(10.dp),
                            color = DeepTeal.copy(alpha = 0.22f),
                            border = BorderStroke(0.6.dp, AegisCyan.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Mostrando los últimos ${displayedMessages.size} mensajes (límite RAM ${activeProfile.label}). +$hiddenHistoryCount archivado(s) en Room · Toca para ajustar.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                items(displayedMessages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        onResolveHitl = onResolveHitl,
                        onResolvePermissionChange = onResolvePermissionChange,
                        onResolveToolProposal = onResolveToolProposal,
                        onInlineAction = { action ->
                            if (action.type == InlineActionType.OPEN_MACROS) {
                                showMacrosSheet = true
                            } else {
                                onInlineAction(action, msg.attachedFile)
                            }
                        },
                        onFeedback = { fb -> onMessageFeedback(msg, fb) }
                    )
                }
                if (isBusy) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = modeColor.copy(alpha = 0.08f),
                            border = BorderStroke(0.8.dp, modeColor.copy(alpha = 0.3f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = modeColor
                                )
                                Text(
                                    text = when {
                                        executionMode == ExecutionMode.AIR_GAPPED -> "Procesando en núcleo local..."
                                        queryEngineMode == QueryEngineMode.WIKIPEDIA -> "Consultando Wikipedia REST..."
                                        queryEngineMode == QueryEngineMode.DUCKDUCKGO -> "Consultando DuckDuckGo..."
                                        queryEngineMode == QueryEngineMode.ARXIV -> "Consultando arXiv..."
                                        queryEngineMode == QueryEngineMode.OFFLINE -> "Procesando en núcleo local..."
                                        queryEngineMode == QueryEngineMode.AUTO -> "Procesando (Local → Gemini → Web)..."
                                        executionMode.canUseCloud() -> "Procesando con Gemini Online..."
                                        else -> "Procesando en núcleo local..."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = modeColor
                                )
                            }
                        }
                    }
                }
            }

            // Smooth horizontal context chips with soft left/right fade edges
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_chips_carousel"),
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(quickChips, key = { it.label }) { chip ->
                        val chipAccent = if (chip.isAccent) AegisCyan else StructuralBorder
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    if (!isBusy) chip.onClick()
                                }
                                .testTag("chip_${chip.label.lowercase().replace(" ", "_")}"),
                            shape = RoundedCornerShape(50),
                            color = if (chip.isAccent) AegisCyan.copy(alpha = 0.14f) else GraphiteElevated,
                            border = BorderStroke(1.dp, chipAccent.copy(alpha = if (chip.isAccent) 0.65f else 1f))
                        ) {
                            Text(
                                text = chip.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (chip.isAccent) AegisCyan else TextSecondary,
                                fontWeight = if (chip.isAccent) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
                // Left edge soft fade gradient
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(24.dp)
                        .height(38.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(VoidBlack, Color.Transparent)
                            )
                        )
                )
                // Right edge soft fade gradient
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(28.dp)
                        .height(38.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, VoidBlack)
                            )
                        )
                )
            }

            // Ergonomic non-overlapping composer: Attach + Mic + Input + Send
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianSurface,
                border = BorderStroke(0.8.dp, StructuralBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GraphiteElevated)
                            .testTag("attach_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AttachFile,
                            contentDescription = "Adjuntar archivo offline",
                            tint = AegisCyan,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) launchVoice()
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(GraphiteElevated)
                            .testTag("voice_input_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Dictado por voz",
                            tint = modeColor,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_prompt_input"),
                        placeholder = {
                            Text(
                                text = "Orden o pregunta...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 1
                            )
                        },
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(22.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AegisCyan,
                            unfocusedBorderColor = StructuralBorder,
                            focusedContainerColor = GraphiteElevated,
                            unfocusedContainerColor = GraphiteElevated,
                            cursorColor = AegisCyan,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )

                    IconButton(
                        onClick = {
                            val toSend = inputText.trim()
                            if (toSend.isNotEmpty()) {
                                inputText = ""
                                onSendMessage(toSend)
                            }
                        },
                        enabled = inputText.isNotBlank() && !isBusy,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (inputText.isNotBlank() && !isBusy) AegisCyan
                                else GraphiteElevated
                            )
                            .testTag("send_prompt_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Enviar mensaje",
                            tint = if (inputText.isNotBlank() && !isBusy) VoidBlack else TextSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }

    if (showMacrosSheet) {
        MacrosModalBottomSheet(
            macros = macros,
            onExecuteMacro = { macro ->
                showMacrosSheet = false
                onExecuteMacro(macro)
            },
            onSaveMacro = onSaveMacro,
            onDeleteMacro = onDeleteMacro,
            onDismiss = { showMacrosSheet = false }
        )
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessageUi,
    onResolveHitl: (ChatMessageUi, Boolean) -> Unit,
    onResolvePermissionChange: (ChatMessageUi, Boolean) -> Unit,
    onResolveToolProposal: (ChatMessageUi, Boolean) -> Unit,
    onInlineAction: (ChatInlineAction) -> Unit,
    onFeedback: (Int) -> Unit = {}
) {
    val isUser = message.sender == MessageSender.USER
    val isSecurity = message.sender == MessageSender.SYSTEM_SECURITY

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        val bubbleColor = when {
            isUser -> AegisCyan.copy(alpha = 0.14f)
            isSecurity -> ThreatCrimson.copy(alpha = 0.10f)
            else -> ObsidianSurface.copy(alpha = 0.90f)
        }
        val borderColor = when {
            isUser -> AegisCyan.copy(alpha = 0.45f)
            isSecurity -> ThreatCrimson.copy(alpha = 0.50f)
            else -> StructuralBorder
        }

        val showHeader = !isUser && message.showEngineBadge && message.engineBadge.isNotBlank()
        val hasExtras = message.planSteps.isNotEmpty() ||
            message.sourcesCited.isNotEmpty() ||
            message.learnedCard != null ||
            message.attachedFile != null ||
            message.capabilitiesCard != null ||
            message.utilityCard != null ||
            message.harvestProgress != null ||
            message.pendingToolProposal != null ||
            message.pendingAction != null ||
            message.pendingPermissionChange != null ||
            message.inlineAction != null ||
            message.secondaryActions.isNotEmpty() ||
            message.safetyFlags.isNotEmpty() ||
            message.ragTelemetry != null

        Surface(
            modifier = Modifier
                .widthIn(max = if (message.compactSocial && !hasExtras) 304.dp else 334.dp)
                .then(
                    if (!isUser && hasExtras && !isSecurity) {
                        Modifier.hudCornerBrackets(color = AegisCyan.copy(alpha = 0.35f), cornerLength = 8.dp, strokeWidth = 1.dp)
                    } else Modifier
                ),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = bubbleColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(
                modifier = Modifier.padding(
                    horizontal = 13.dp,
                    vertical = if (message.compactSocial && !showHeader) 10.dp else 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showHeader) {
                    val badgeAccent = when {
                        isSecurity || message.engineBadge.contains("Bloqueado") -> ThreatCrimson
                        message.engineBadge.contains("ONLINE", ignoreCase = true) ||
                            message.engineBadge.contains("Gemini", ignoreCase = true) -> AegisCyan
                        message.engineBadge.contains("HITL") ||
                            message.engineBadge.contains("AIR-GAPPED") -> GuardAmber
                        else -> NeuralEmerald
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isSecurity) Icons.Rounded.Shield else Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = badgeAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        StatusPill(
                            label = message.engineBadge,
                            accent = badgeAccent,
                            showDot = false
                        )
                    }
                }

                Text(
                    text = parseBoldMarkdown(message.content),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )

                message.capabilitiesCard?.let { cap ->
                    CapabilitiesHudCard(cap)
                }

                message.utilityCard?.let { util ->
                    LocalUtilityHudCard(util)
                }

                message.attachedFile?.let { file ->
                    AttachedFileHudCard(file)
                }

                message.learnedCard?.let { card ->
                    LearnedKnowledgeInlineCard(card)
                }

                if (message.planSteps.isNotEmpty()) {
                    ExecutionPlanCard(
                        steps = message.planSteps,
                        defaultExpanded = message.defaultPlanExpanded
                    )
                }

                if (message.sourcesCited.isNotEmpty() && message.learnedCard == null) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MenuBook,
                            contentDescription = null,
                            tint = NeuralEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                        message.sourcesCited.forEach { src ->
                            StatusPill(
                                label = src.take(26),
                                accent = NeuralEmerald,
                                showDot = false
                            )
                        }
                    }
                }

                if (message.safetyFlags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        message.safetyFlags.forEach { flag ->
                            StatusPill(
                                label = flag,
                                accent = if (isSecurity) ThreatCrimson else GuardAmber,
                                showDot = false
                            )
                        }
                    }
                }

                message.harvestProgress?.let { prog ->
                    HarvestProgressHudCard(prog)
                }

                message.pendingPermissionChange?.let { permReq ->
                    PermissionEscalationCard(
                        pending = permReq,
                        onApprove = { onResolvePermissionChange(message, true) },
                        onReject = { onResolvePermissionChange(message, false) }
                    )
                }

                message.pendingToolProposal?.let { proposal ->
                    ToolProposalPreviewCard(
                        proposal = proposal,
                        onApprove = { onResolveToolProposal(message, true) },
                        onReject = { onResolveToolProposal(message, false) }
                    )
                }

                message.pendingAction?.let { pending ->
                    HitlApprovalCard(
                        action = pending,
                        onApprove = { onResolveHitl(message, true) },
                        onReject = { onResolveHitl(message, false) }
                    )
                }

                val allActions = listOfNotNull(message.inlineAction) + message.secondaryActions
                if (allActions.isNotEmpty()) {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allActions.forEachIndexed { idx, action ->
                            val isPrimary = idx == 0
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onInlineAction(action) }
                                    .testTag("inline_action_${action.type.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (isPrimary) AegisCyan.copy(alpha = 0.16f) else GraphiteElevated,
                                border = BorderStroke(
                                    1.dp,
                                    if (isPrimary) AegisCyan.copy(alpha = 0.6f) else StructuralBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = action.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isPrimary) AegisCyan else TextPrimary,
                                        fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = if (isPrimary) AegisCyan else TextSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                message.ragTelemetry?.let { telemetry ->
                    RagCitationTelemetryBar(
                        telemetry = telemetry,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (!isUser && !isSecurity && message.id > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val upSelected = message.userFeedback > 0
                        val downSelected = message.userFeedback < 0
                        Text(
                            text = when {
                                upSelected -> "Útil (+10 XP)"
                                downSelected -> "Registrado"
                                else -> "¿Te sirvió?"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                upSelected -> NeuralEmerald
                                downSelected -> GuardAmber
                                else -> TextSecondary.copy(alpha = 0.72f)
                            }
                        )
                        IconButton(
                            onClick = { onFeedback(if (upSelected) 0 else 1) },
                            modifier = Modifier.testTag("feedback_up_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUp,
                                contentDescription = "Respuesta útil",
                                tint = if (upSelected) NeuralEmerald else TextSecondary.copy(alpha = 0.75f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        IconButton(
                            onClick = { onFeedback(if (downSelected) 0 else -1) },
                            modifier = Modifier.testTag("feedback_down_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbDown,
                                contentDescription = "Respuesta mejorable",
                                tint = if (downSelected) GuardAmber else TextSecondary.copy(alpha = 0.75f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachedFileHudCard(file: AttachedFileSummary) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = DeepTeal.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.48f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = AegisCyan,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "${file.extension} · ${CompressionUtil.formatBytes(file.sizeBytes)}${if (file.detailsLine.isNotBlank()) " · ${file.detailsLine}" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                    label = file.statusLabel,
                    accent = if (file.injectionBlocked) GuardAmber else AegisCyan,
                    showDot = false
                )
                if (file.piiRedactedCount > 0) {
                    StatusPill(
                        label = "${file.piiRedactedCount} PII ocultos",
                        accent = NeuralEmerald,
                        showDot = false
                    )
                }
            }
            Text(
                text = file.summary,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun LearnedKnowledgeInlineCard(card: LearnedCardSummary) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = NeuralEmerald.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, NeuralEmerald.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Compress,
                    contentDescription = null,
                    tint = NeuralEmerald,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "INDEXADO EN CEREBRO OFFLINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = NeuralEmerald,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(label = card.category, accent = AegisCyan, showDot = false)
                StatusPill(label = "${card.ratioPercent}% ahorro", accent = NeuralEmerald, showDot = false)
                Text(
                    text = "${card.originalBytes}B → ${card.compressedBytes}B",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
    }
}
