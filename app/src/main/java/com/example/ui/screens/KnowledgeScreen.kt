package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import com.example.data.model.CustomToolDefinition
import com.example.data.model.CustomToolKind
import com.example.data.model.EpisodicCategory
import com.example.data.model.EpisodicMemoryUi
import com.example.data.model.KnowledgeArticleUi
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeLearnUiState
import com.example.data.model.KnowledgeSourceFilter
import com.example.data.model.KnowledgeSourceType
import com.example.data.model.KnowledgeStats
import com.example.data.model.LocalUtilityCardSummary
import com.example.data.model.MacroDefinitionUi
import com.example.data.model.PendingSyncTaskUi
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.tools.ToolForgeEngine
import kotlinx.coroutines.launch
import com.example.data.model.EvolutionProposalUi
import com.example.data.model.EvolutionStateUi
import com.example.data.model.KnowledgeSynapseUi
import com.example.data.model.ReflectionReportUi
import com.example.data.model.UserTwinProfileUi
import com.example.data.local.BackgroundLearningConfig
import com.example.ui.components.AegisCard
import com.example.ui.components.BackgroundLearningCard
import com.example.ui.components.EpisodicMemoryEditSheet
import com.example.ui.components.EvolutionStatusCard
import com.example.ui.components.LocalUtilityHudCard
import com.example.ui.components.MacrosModalBottomSheet
import com.example.ui.components.StatusPill
import com.example.ui.components.SynapseGraphDialog
import com.example.ui.components.UserTwinCard
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun KnowledgeScreen(
    stats: KnowledgeStats,
    articles: List<KnowledgeArticleUi>,
    customTools: List<CustomToolDefinition>,
    episodicMemories: List<EpisodicMemoryUi>,
    pendingSyncTasks: List<PendingSyncTaskUi>,
    macros: List<MacroDefinitionUi>,
    isDeltaSyncing: Boolean,
    highlightCustomTools: Boolean,
    onConsumeHighlightCustomTools: () -> Unit,
    searchQuery: String,
    selectedCategory: KnowledgeCategory?,
    selectedSourceFilter: KnowledgeSourceFilter,
    learnState: KnowledgeLearnUiState,
    airGappedMode: Boolean,
    isNetworkConnected: Boolean,
    autoCacheOnline: Boolean,
    onToggleAutoCache: (Boolean) -> Unit,
    onSearchChange: (String) -> Unit,
    onCategoryChange: (KnowledgeCategory?) -> Unit,
    onSourceFilterChange: (KnowledgeSourceFilter) -> Unit,
    onLearnFromSource: (String, KnowledgeCategory?) -> Unit,
    onResetLearnState: () -> Unit,
    onDeleteArticle: (Long) -> Unit,
    onDeleteCustomTool: (String) -> Unit,
    onRecordCustomToolUsage: (String) -> Unit,
    onAddEpisodicMemory: (String, EpisodicCategory, String) -> Unit,
    onUpdateEpisodicMemory: (EpisodicMemoryUi) -> Unit,
    onDeleteEpisodicMemory: (Long) -> Unit,
    onProcessDeltaSync: () -> Unit,
    onDeleteSyncTask: (Long) -> Unit,
    onExecuteMacro: (MacroDefinitionUi) -> Unit,
    onSaveMacro: (MacroDefinitionUi) -> Unit,
    onDeleteMacro: (String) -> Unit,
    onExportJson: suspend () -> String,
    onImportJson: (String) -> Unit,
    onNotify: (String) -> Unit,
    evolutionState: EvolutionStateUi = EvolutionStateUi(),
    userTwin: UserTwinProfileUi = UserTwinProfileUi(),
    synapses: List<KnowledgeSynapseUi> = emptyList(),
    proposals: List<EvolutionProposalUi> = emptyList(),
    lastReflectionReport: ReflectionReportUi? = null,
    isConsolidating: Boolean = false,
    onConsolidateMind: () -> Unit = {},
    onApproveProposal: (String) -> Unit = {},
    onRejectProposal: (String) -> Unit = {},
    onRollbackProposal: (String) -> Unit = {},
    onSaveUserTwin: (UserTwinProfileUi) -> Unit = {},
    onResetUserTwin: () -> Unit = {},
    backgroundLearningConfig: BackgroundLearningConfig = BackgroundLearningConfig(),
    isEcoMode: Boolean = false,
    isBackgroundEvolutionRunning: Boolean = false,
    onToggleBgLearning: (Boolean) -> Unit = {},
    onToggleBgOnlyWifi: (Boolean) -> Unit = {},
    onToggleBgPauseLowBattery: (Boolean) -> Unit = {},
    onToggleBgNotifications: (Boolean) -> Unit = {},
    onSelectBgIntervalHours: (Long) -> Unit = {},
    onAddBgFocusTopic: (String) -> Unit = {},
    onRemoveBgFocusTopic: (String) -> Unit = {},
    onRunBgEvolutionNow: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLearnSheet by remember { mutableStateOf(false) }
    var selectedArticle by remember { mutableStateOf<KnowledgeArticleUi?>(null) }
    var showSynapseGraphFor by remember { mutableStateOf<KnowledgeArticleUi?>(null) }
    var activeCustomTool by remember { mutableStateOf<CustomToolDefinition?>(null) }
    var toolsSectionExpanded by remember { mutableStateOf(true) }
    var showEpisodicSheet by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<EpisodicMemoryUi?>(null) }
    var showMacrosSheet by remember { mutableStateOf(false) }

    LaunchedEffect(highlightCustomTools) {
        if (highlightCustomTools) {
            toolsSectionExpanded = true
            if (customTools.isNotEmpty()) {
                activeCustomTool = customTools.first()
            }
            onConsumeHighlightCustomTools()
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = onExportJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("No se pudo abrir el destino.")
                }.onSuccess {
                    onNotify("Respaldo .json guardado correctamente.")
                }.onFailure { err ->
                    onNotify("Error al guardar respaldo: ${err.localizedMessage ?: "desconocido"}")
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("No se pudo leer el archivo.")
            }.onSuccess { raw ->
                onImportJson(raw)
            }.onFailure { err ->
                onNotify("Error al abrir archivo: ${err.localizedMessage ?: "desconocido"}")
            }
        }
    }

    val listState = rememberLazyListState()
    val showExpandedFab by remember {
        androidx.compose.runtime.derivedStateOf {
            !listState.isScrollInProgress &&
                (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 80)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(NeuralEmerald.copy(alpha = 0.06f), VoidBlack),
                    endY = 420f
                )
            )
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 116.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Cerebro Offline",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Enciclopedia comprimida con Deflater e índice local BM25",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Evolutionary companion card (XP, orb stage, synapses, Sleep/Consolidation, proposals)
            item {
                EvolutionStatusCard(
                    evolutionState = evolutionState,
                    synapsesCount = remember(synapses) { synapses.count { !it.id.endsWith("_rev") } },
                    proposals = proposals,
                    lastReport = lastReflectionReport,
                    isConsolidating = isConsolidating,
                    onConsolidateMind = onConsolidateMind,
                    onApproveProposal = onApproveProposal,
                    onRejectProposal = onRejectProposal,
                    onRollbackProposal = onRollbackProposal
                )
            }

            // Controlled autonomous background evolution toggle (WorkManager)
            item {
                BackgroundLearningCard(
                    config = backgroundLearningConfig,
                    airGappedMode = airGappedMode,
                    isEcoMode = isEcoMode,
                    isRunning = isBackgroundEvolutionRunning,
                    onToggleEnabled = onToggleBgLearning,
                    onToggleOnlyWifi = onToggleBgOnlyWifi,
                    onTogglePauseLowBattery = onToggleBgPauseLowBattery,
                    onToggleNotifications = onToggleBgNotifications,
                    onSelectIntervalHours = onSelectBgIntervalHours,
                    onAddFocusTopic = onAddBgFocusTopic,
                    onRemoveFocusTopic = onRemoveBgFocusTopic,
                    onRunNow = onRunBgEvolutionNow,
                    testTagPrefix = "brain_bg_learning"
                )
            }

            // 100% local editable User Twin profile
            item {
                UserTwinCard(
                    profile = userTwin,
                    onSave = onSaveUserTwin,
                    onReset = onResetUserTwin
                )
            }

            // Telemetry card
            item {
                AegisCard(borderColor = NeuralEmerald.copy(alpha = 0.4f)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Storage,
                                    contentDescription = null,
                                    tint = NeuralEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "ESTADO DE MEMORIA LOCAL",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NeuralEmerald
                                )
                            }
                            StatusPill(
                                label = if (airGappedMode) "AIR-GAPPED" else "RAG ACTIVO",
                                accent = if (airGappedMode) GuardAmber else NeuralEmerald
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricTile(
                                label = "TOTAL FICHAS",
                                value = "${stats.articleCount}",
                                sub = "${stats.categoryCount} categorías",
                                accent = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                label = "BASE SEED",
                                value = "v${stats.seedVersion}",
                                sub = "${stats.seedCount} precargadas",
                                accent = NeuralEmerald,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                label = "EVOLUCIONADAS",
                                value = "${stats.evolvedCount}",
                                sub = "${stats.learnedCount} aprendidas",
                                accent = AegisCyan,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricTile(
                                label = "HERRAMIENTAS",
                                value = "${stats.customToolsCount}",
                                sub = "propias offline",
                                accent = AegisCyan,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                label = "ESPACIO",
                                value = CompressionUtil.formatBytes(stats.dbFileBytes.coerceAtLeast(stats.totalCompressedBytes)),
                                sub = "${stats.averageRatioPercent}% ahorro",
                                accent = NeuralEmerald,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Real device storage telemetry (ZERO artificial 5/25 MB cap!)
                        val totalDev = stats.deviceTotalBytes.coerceAtLeast(1L)
                        val usedDev = (stats.deviceTotalBytes - stats.deviceFreeBytes).coerceAtLeast(0L)
                        val deviceUsedFraction = if (stats.deviceTotalBytes > 0L) {
                            (usedDev.toFloat() / totalDev.toFloat()).coerceIn(0f, 1f)
                        } else 0.05f
                        val backendLabel = if (stats.usingInMemoryFallback) {
                            "Respaldo en memoria (almacenamiento restringido)"
                        } else {
                            "SQLite/Room · Sin límite artificial"
                        }
                        val freeSpaceLabel = if (stats.deviceFreeBytes > 0L) {
                            "${CompressionUtil.formatBytes(stats.deviceFreeBytes)} libres en dispositivo"
                        } else {
                            "Espacio dinámico del dispositivo"
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = backendLabel.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeuralEmerald
                                )
                            }
                            Text(
                                text = freeSpaceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            LinearProgressIndicator(
                                progress = { deviceUsedFraction.coerceAtLeast(0.02f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (deviceUsedFraction > 0.90f) GuardAmber else AegisCyan,
                                trackColor = GraphiteElevated
                            )
                        }

                        // Export / Import JSON backup via Android SAF
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { exportJsonLauncher.launch("aegis_core_cerebro.json") },
                                modifier = Modifier.testTag("knowledge_export_json_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.55f))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileDownload,
                                    contentDescription = "Exportar respaldo JSON",
                                    tint = AegisCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Exportar .json", color = AegisCyan, maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/*")) },
                                modifier = Modifier.testTag("knowledge_import_json_button"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                border = BorderStroke(1.dp, NeuralEmerald.copy(alpha = 0.55f))
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FileUpload,
                                    contentDescription = "Importar respaldo JSON",
                                    tint = NeuralEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Importar .json", color = NeuralEmerald, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Episodic Memory Card (Two-Tier Memory CRUD)
            item {
                AegisCard(borderColor = AegisCyan.copy(alpha = 0.42f)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Psychology, contentDescription = null, tint = AegisCyan, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "MEMORIA EPISÓDICA (${episodicMemories.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AegisCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    editingMemory = null
                                    showEpisodicSheet = true
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.55f)),
                                modifier = Modifier.testTag("add_episodic_memory_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Añadir recuerdo", tint = AegisCyan, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Añadir", color = AegisCyan, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }

                        if (episodicMemories.isEmpty()) {
                            Text(
                                text = "Aún sin recuerdos. Escribe en el chat: «recuerda que prefiero respuestas cortas» o pulsa Añadir.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else {
                            episodicMemories.forEach { mem ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = GraphiteElevated,
                                    border = BorderStroke(0.7.dp, StructuralBorder)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${mem.keyLabel} · ${mem.category.displayName}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = NeuralEmerald,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = mem.factText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextPrimary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = {
                                            editingMemory = mem
                                            showEpisodicSheet = true
                                        }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Editar recuerdo", tint = TextSecondary, modifier = Modifier.size(17.dp))
                                        }
                                        IconButton(onClick = { onDeleteEpisodicMemory(mem.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar recuerdo", tint = ThreatCrimson, modifier = Modifier.size(17.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Delta Sync Queue Card (only shown when non-empty)
            if (pendingSyncTasks.isNotEmpty()) {
                item {
                    AegisCard(borderColor = GuardAmber.copy(alpha = 0.5f)) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = GuardAmber, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "COLA DELTA SYNC (${pendingSyncTasks.count { it.status == "PENDING" }})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GuardAmber
                                    )
                                }
                                Button(
                                    onClick = onProcessDeltaSync,
                                    enabled = !isDeltaSyncing && !airGappedMode && isNetworkConnected,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AegisCyan, contentColor = VoidBlack)
                                ) {
                                    Text(if (isDeltaSyncing) "Sync..." else "Procesar", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                            pendingSyncTasks.forEach { task ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StatusPill(label = task.kind.displayName, accent = if (task.status == "ERROR") ThreatCrimson else AegisCyan, showDot = false)
                                    Text(
                                        text = task.prompt,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onDeleteSyncTask(task.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Quitar de cola", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Compact Macros Card
            item {
                AegisCard(borderColor = NeuralEmerald.copy(alpha = 0.35f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showMacrosSheet = true }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = AegisCyan, modifier = Modifier.size(20.dp))
                            Column {
                                Text(
                                    text = "Macros de Un Toque (${macros.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Ejecutar, editar o crear rutinas locales seguras.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        StatusPill(label = "ABRIR", accent = AegisCyan, showDot = false)
                    }
                }
            }

            // Custom Tools ("Herramientas Propias" - ToolForge 100% Offline)
            item {
                AegisCard(borderColor = AegisCyan.copy(alpha = 0.45f)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { toolsSectionExpanded = !toolsSectionExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoFixHigh,
                                    contentDescription = "Herramientas Propias",
                                    tint = AegisCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "HERRAMIENTAS PROPIAS (${customTools.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AegisCyan
                                )
                            }
                            StatusPill(
                                label = "SIN EVAL()",
                                accent = NeuralEmerald,
                                showDot = false
                            )
                        }

                        if (toolsSectionExpanded) {
                            if (customTools.isEmpty()) {
                                Text(
                                    text = "Aún no tienes herramientas personalizadas. Activa «Auto-generar herramientas» en Seguridad y pide en modo Online: «crea una herramienta para calcular interés compuesto».",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    customTools.forEach { tool ->
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("custom_tool_item_${tool.id}"),
                                            shape = RoundedCornerShape(12.dp),
                                            color = GraphiteElevated,
                                            border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.30f))
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = tool.name,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            color = TextPrimary,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${tool.kind.displayName} · Usada ${tool.usageCount}x",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = NeuralEmerald
                                                        )
                                                    }
                                                    IconButton(onClick = { onDeleteCustomTool(tool.id) }) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteOutline,
                                                            contentDescription = "Eliminar herramienta",
                                                            tint = ThreatCrimson,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                                if (tool.description.isNotBlank()) {
                                                    Text(
                                                        text = tool.description,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = TextSecondary,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End
                                                ) {
                                                    Button(
                                                        onClick = { activeCustomTool = tool },
                                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = AegisCyan,
                                                            contentColor = VoidBlack
                                                        )
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.PlayArrow,
                                                            contentDescription = "Ejecutar herramienta offline",
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("Ejecutar", maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Silent Auto-Cache Online -> Offline toggle card
            item {
                AegisCard(
                    borderColor = if (autoCacheOnline) AegisCyan.copy(alpha = 0.55f) else StructuralBorder,
                    containerColor = if (autoCacheOnline) AegisCyan.copy(alpha = 0.06f) else ObsidianSurface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Auto-caché Online",
                                tint = if (autoCacheOnline) AegisCyan else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Auto-guardar respuestas Online en Cerebro Offline",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                                Text(
                                    text = if (autoCacheOnline) "ACTIVO · Sanitiza, comprime y deduplica automáticamente."
                                    else "Opcional · Guarda en silencio las respuestas de Gemini.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = autoCacheOnline,
                            onCheckedChange = onToggleAutoCache,
                            modifier = Modifier.testTag("auto_cache_online_switch_knowledge"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = VoidBlack,
                                checkedTrackColor = AegisCyan,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = GraphiteElevated
                            )
                        )
                    }
                }
            }

            // Search bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("knowledge_search_input"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Buscar",
                            tint = AegisCyan
                        )
                    },
                    placeholder = {
                        Text(
                            text = "Buscar offline (ej. Newton, RGPD, BM25, PAS...)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AegisCyan,
                        unfocusedBorderColor = StructuralBorder,
                        focusedContainerColor = ObsidianSurface,
                        unfocusedContainerColor = ObsidianSurface,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
            }

            // Category chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { onCategoryChange(null) },
                            label = { Text("Todas (${stats.articleCount})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AegisCyan.copy(alpha = 0.2f),
                                selectedLabelColor = AegisCyan,
                                containerColor = ObsidianSurface,
                                labelColor = TextSecondary
                            )
                        )
                        KnowledgeCategory.entries.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { onCategoryChange(if (selectedCategory == cat) null else cat) },
                                label = { Text(cat.displayName) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NeuralEmerald.copy(alpha = 0.18f),
                                    selectedLabelColor = NeuralEmerald,
                                    containerColor = ObsidianSurface,
                                    labelColor = TextSecondary
                                )
                            )
                        }
                    }

                    // Evolutionary sourceType quick filter chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KnowledgeSourceFilter.entries.forEach { filter ->
                            val isSelected = selectedSourceFilter == filter
                            val chipAccent = when (filter) {
                                KnowledgeSourceFilter.ALL -> AegisCyan
                                KnowledgeSourceFilter.SEED -> NeuralEmerald
                                KnowledgeSourceFilter.LEARNED -> AegisCyan
                                KnowledgeSourceFilter.MERGED -> GuardAmber
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSourceFilterChange(filter) },
                                modifier = Modifier.testTag("source_filter_${filter.name.lowercase()}"),
                                label = { Text(filter.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = chipAccent.copy(alpha = 0.2f),
                                    selectedLabelColor = chipAccent,
                                    containerColor = ObsidianSurface,
                                    labelColor = TextSecondary
                                )
                            )
                        }
                    }
                }
            }

            // Empty search state
            if (articles.isEmpty()) {
                item {
                    AegisCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MenuBook,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Sin resultados en el índice offline",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "Prueba otro término o pulsa «Aprender» para indexar este tema desde una fuente online con Gemini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            items(articles, key = { it.id }) { article ->
                ArticleCard(
                    article = article,
                    onClick = { selectedArticle = article },
                    onDelete = if (!article.isSeed) ({ onDeleteArticle(article.id) }) else null
                )
            }
        }

        // Floating CTA: Aprender de Fuente (Online) — collapses cleanly to icon when scrolling
        // so it NEVER covers "Trabajo en segundo plano" or "Aplicada:" cards.
        FloatingActionButton(
            onClick = {
                onResetLearnState()
                showLearnSheet = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 18.dp)
                .testTag("open_learn_source_fab"),
            containerColor = AegisCyan,
            contentColor = VoidBlack
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (showExpandedFab) 16.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (showExpandedFab) 8.dp else 0.dp)
            ) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = "Aprender de fuente online")
                AnimatedVisibility(visible = showExpandedFab) {
                    Text(
                        text = "Aprender",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }

    if (showLearnSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var sourceInput by remember { mutableStateOf("") }
        var chosenCategory by remember { mutableStateOf<KnowledgeCategory?>(null) }

        ModalBottomSheet(
            onDismissRequest = { showLearnSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = AegisCyan)
                    Text(
                        text = "Aprender de Fuente (Online)",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }

                Text(
                    text = "Indica un tema, paquete enciclopédico o URL de referencia. Aegis Core valida seguridad, sintetiza con Gemini, comprime con Deflater e indexa para uso offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                if (airGappedMode || !isNetworkConnected) {
                    StatusPill(
                        label = if (airGappedMode) "Air-Gapped activo · desactívalo en Seguridad"
                        else "Sin red disponible ahora",
                        accent = GuardAmber
                    )
                }

                OutlinedTextField(
                    value = sourceInput,
                    onValueChange = { sourceInput = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("learn_source_input"),
                    label = { Text("Tema o URL de fuente") },
                    placeholder = { Text("Ej. Protocolo Matter IoT o https://es.wikipedia.org/...") },
                    shape = RoundedCornerShape(12.dp),
                    maxLines = 2,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AegisCyan,
                        unfocusedBorderColor = StructuralBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KnowledgeCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = chosenCategory == cat,
                            onClick = { chosenCategory = if (chosenCategory == cat) null else cat },
                            label = { Text(cat.displayName, style = MaterialTheme.typography.bodySmall) }
                        )
                    }
                }

                when (val st = learnState) {
                    is KnowledgeLearnUiState.Processing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = AegisCyan)
                            Text(st.stage, style = MaterialTheme.typography.bodySmall, color = AegisCyan)
                        }
                    }
                    is KnowledgeLearnUiState.Success -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = NeuralEmerald.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, NeuralEmerald.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.Verified, contentDescription = null, tint = NeuralEmerald)
                                Column {
                                    Text(
                                        text = "Indexado: ${st.articleTitle}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = NeuralEmerald
                                    )
                                    Text(
                                        text = "Compresión lograda: ${st.ratioPercent}% · ${st.engineUsed}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }
                    }
                    is KnowledgeLearnUiState.Error -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = ThreatCrimson.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ThreatCrimson.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = st.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = ThreatCrimson,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    KnowledgeLearnUiState.Idle -> Unit
                }

                Button(
                    onClick = { onLearnFromSource(sourceInput, chosenCategory) },
                    enabled = sourceInput.isNotBlank() && learnState !is KnowledgeLearnUiState.Processing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("learn_source_submit_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AegisCyan,
                        contentColor = VoidBlack
                    )
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Validar, Comprimir e Indexar")
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    selectedArticle?.let { art ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedArticle = null },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = TextPrimary
        ) {
            val dateStr = remember(art.createdAtMs) {
                SimpleDateFormat("dd MMM yyyy · HH:mm", Locale("es", "ES")).format(Date(art.createdAtMs))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(label = art.category.displayName, accent = AegisCyan, showDot = false)
                    StatusPill(label = art.sourceType, accent = if (art.sourceType == KnowledgeSourceType.SEED.name) NeuralEmerald else AegisCyan, showDot = false)
                    StatusPill(label = "v${art.version}", accent = if (art.version > 1) GuardAmber else TextSecondary, showDot = false)
                    StatusPill(label = "Compresión ${art.compressionRatioPercent}%", accent = NeuralEmerald, showDot = false)
                    if (art.accessCount > 0) {
                        StatusPill(label = "${art.accessCount} usos", accent = AegisCyan, showDot = false)
                    }
                }
                Text(
                    text = art.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "${art.sourceLabel} · $dateStr",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = GraphiteElevated,
                    border = BorderStroke(1.dp, StructuralBorder)
                ) {
                    Text(
                        text = art.fullText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                val relatedSynapses = remember(art.id, synapses) {
                    synapses.filter { it.sourceArticleId == art.id }
                        .distinctBy { it.targetArticleId }
                        .sortedByDescending { it.strength }
                        .take(6)
                }
                if (relatedSynapses.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Sinapsis (Temas relacionados)",
                            style = MaterialTheme.typography.labelMedium,
                            color = AegisCyan,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            relatedSynapses.forEach { syn ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        articles.firstOrNull { it.id == syn.targetArticleId }?.let { target ->
                                            selectedArticle = target
                                        }
                                    },
                                    modifier = Modifier.testTag("synapse_chip_${syn.targetArticleId}"),
                                    label = {
                                        Text(
                                            text = "${syn.targetTitle.take(26)} (${(syn.strength * 100).toInt()}%)",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ObsidianSurface,
                                        labelColor = AegisCyan
                                    )
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "Tamaño original: ${art.originalBytes} B → Comprimido Deflater: ${art.compressedBytes} B · Relevancia: ${(art.confidenceScore * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                OutlinedButton(
                    onClick = { showSynapseGraphFor = art },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_synapse_graph_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.65f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = AegisCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ver grafo de sinapsis / Ajustar", color = AegisCyan)
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }

    showSynapseGraphFor?.let { graphArticle ->
        SynapseGraphDialog(
            article = graphArticle,
            allArticles = articles,
            synapses = synapses,
            onDismiss = { showSynapseGraphFor = null },
            onSelectRelated = { target ->
                showSynapseGraphFor = target
                selectedArticle = target
            },
            onArticleArchived = {
                showSynapseGraphFor = null
                selectedArticle = null
            },
            onNotify = onNotify
        )
    }

    activeCustomTool?.let { tool ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val inputValues = remember(tool.id) {
            mutableStateMapOf<String, String>().apply {
                tool.inputs.forEach { f -> put(f.key, f.defaultValue) }
                tool.checklistItems.forEachIndexed { idx, _ -> put("item_$idx", "false") }
            }
        }
        var lastResult by remember(tool.id) { mutableStateOf<LocalUtilityCardSummary?>(null) }

        ModalBottomSheet(
            onDismissRequest = { activeCustomTool = null },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = AegisCyan)
                    Text(
                        text = tool.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(label = "OFFLINE", accent = NeuralEmerald, showDot = false)
                }
                if (tool.description.isNotBlank()) {
                    Text(tool.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }

                if (tool.kind == CustomToolKind.CHECKLIST && tool.checklistItems.isNotEmpty()) {
                    tool.checklistItems.forEachIndexed { idx, label ->
                        val key = if (idx < tool.inputs.size) tool.inputs[idx].key else "item_$idx"
                        val checked = inputValues[key].equals("true", ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { inputValues[key] = (!checked).toString() },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { inputValues[key] = it.toString() },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = NeuralEmerald,
                                    uncheckedColor = TextSecondary,
                                    checkmarkColor = VoidBlack
                                )
                            )
                            Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                } else {
                    tool.inputs.forEach { field ->
                        val unitLabel = if (field.unit.isNotBlank()) " (${field.unit})" else ""
                        OutlinedTextField(
                            value = inputValues[field.key].orEmpty(),
                            onValueChange = { inputValues[field.key] = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("${field.label}$unitLabel") },
                            singleLine = tool.kind != CustomToolKind.ANALYZER,
                            maxLines = if (tool.kind == CustomToolKind.ANALYZER) 4 else 1,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AegisCyan,
                                unfocusedBorderColor = StructuralBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )
                    }
                }

                Button(
                    onClick = {
                        lastResult = ToolForgeEngine.execute(tool, inputValues.toMap())
                        onRecordCustomToolUsage(tool.id)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("run_custom_tool_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AegisCyan,
                        contentColor = VoidBlack
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ejecutar Offline")
                }

                lastResult?.let { card ->
                    LocalUtilityHudCard(card)
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showEpisodicSheet) {
        EpisodicMemoryEditSheet(
            initial = editingMemory,
            onSave = { key, fact, cat, existing ->
                if (existing == null) {
                    onAddEpisodicMemory(fact, cat, key)
                } else {
                    onUpdateEpisodicMemory(existing.copy(keyLabel = key, factText = fact, category = cat))
                }
            },
            onDismiss = {
                showEpisodicSheet = false
                editingMemory = null
            }
        )
    }

    if (showMacrosSheet) {
        MacrosModalBottomSheet(
            macros = macros,
            onExecuteMacro = onExecuteMacro,
            onSaveMacro = onSaveMacro,
            onDeleteMacro = onDeleteMacro,
            onDismiss = { showMacrosSheet = false }
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    sub: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = GraphiteElevated,
        border = BorderStroke(1.dp, StructuralBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 1)
            Text(text = value, style = MaterialTheme.typography.titleLarge, color = accent, maxLines = 1)
            Text(text = sub, style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArticleCard(
    article: KnowledgeArticleUi,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?
) {
    AegisCard(
        modifier = Modifier.clickable(onClick = onClick),
        borderColor = if (!article.isSeed) AegisCyan.copy(alpha = 0.45f) else StructuralBorder
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusPill(
                        label = article.category.displayName,
                        accent = if (article.isSeed) NeuralEmerald else AegisCyan,
                        showDot = false
                    )
                    StatusPill(
                        label = article.sourceType,
                        accent = when (article.sourceType) {
                            KnowledgeSourceType.SEED.name -> NeuralEmerald
                            KnowledgeSourceType.URL.name -> GuardAmber
                            KnowledgeSourceType.USER_NOTE.name -> AegisCyan
                            else -> AegisCyan
                        },
                        showDot = false
                    )
                    StatusPill(
                        label = "v${article.version}",
                        accent = if (article.version > 1) GuardAmber else TextSecondary,
                        showDot = false
                    )
                    if (article.accessCount > 0) {
                        StatusPill(
                            label = "${article.accessCount}×",
                            accent = AegisCyan,
                            showDot = false
                        )
                    }
                    AnimatedVisibility(visible = article.relevanceScore > 0.0) {
                        StatusPill(
                            label = "Score ${String.format("%.1f", article.relevanceScore)}",
                            accent = GuardAmber,
                            showDot = false
                        )
                    }
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Eliminar ficha",
                            tint = ThreatCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = article.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = article.summary,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Compress,
                        contentDescription = null,
                        tint = NeuralEmerald,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${article.compressedBytes} B (${article.compressionRatioPercent}% ahorro)",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuralEmerald
                    )
                }
                Text(
                    text = article.tags.take(2).joinToString(" · ") { "#$it" },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}
