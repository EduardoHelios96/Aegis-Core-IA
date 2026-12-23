package com.example.domain.tools

import com.example.data.local.KnowledgeDao
import com.example.data.local.LocalNoteDao
import com.example.data.local.LocalNoteEntity
import com.example.data.local.PreferencesManager
import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.data.model.CapabilitiesCardSummary
import com.example.data.model.CapabilitiesSection
import com.example.data.model.ChatInlineAction
import com.example.data.model.ConnectorType
import com.example.data.model.InlineActionType
import com.example.data.model.KnowledgeCategory
import com.example.data.model.LocalUtilityCardSummary
import com.example.data.model.PendingPermissionChange
import com.example.data.model.PermissionMode
import com.example.data.model.PermissionTargetKind
import com.example.domain.agent.AgentResponseEnvelope
import com.example.domain.connectors.ConnectorsManager
import kotlinx.coroutines.CancellationException
import java.util.UUID

/**
 * Bridges LocalToolsEngine with persistent Room storage (notes/tasks),
 * live Cerebro metrics, ConnectorsManager, and PreferencesManager under strict zero-trust rules.
 */
class LocalToolsCoordinator(
    private val localNoteDao: LocalNoteDao,
    private val knowledgeDao: KnowledgeDao,
    private val connectorsManager: ConnectorsManager,
    private val prefs: PreferencesManager,
    private val customToolsCountProvider: suspend () -> Int = { 0 }
) {
    // Confirmación en dos pasos para borrar: primer «borra nota N» muestra el texto
    // y pide repetir el comando; solo el segundo, idéntico y antes de caducar, borra.
    @Volatile private var pendingDeleteId: Long = -1L
    @Volatile private var pendingDeleteIndex: Int = -1
    @Volatile private var pendingDeleteExpiresMs: Long = 0L
    /**
     * Nunca lanza (salvo cancelación): si algo falla al reunir el estado
     * (Room, conectores, preferencias), devuelve una tarjeta de error amable
     * en vez de tumbar la respuesta al usuario.
     */
    suspend fun buildCapabilitiesSnapshot(): CapabilitiesCardSummary {
        return try {
            buildCapabilitiesSnapshotInternal()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            CapabilitiesCardSummary(
                headerSubtitle = "No pude leer el estado ahora mismo",
                sections = listOf(
                    CapabilitiesSection(
                        iconKey = "tools",
                        title = "Estado no disponible",
                        detail = "Hubo un problema interno al reunir tus capacidades. " +
                            "Inténtalo de nuevo en un momento; no se cambió ningún permiso.",
                        statusBadge = "ERROR",
                        isActive = false
                    )
                )
            )
        }
    }

    private suspend fun buildCapabilitiesSnapshotInternal(): CapabilitiesCardSummary {
        val articles = knowledgeDao.getAllArticlesOnce()
        val notes = localNoteDao.getAllOnce()
        val customToolsCount = customToolsCountProvider()
        val categoryCounts = articles.groupingBy { KnowledgeCategory.fromString(it.category).displayName }.eachCount()
        val categorySummary = if (categoryCounts.isEmpty()) {
            "Sin artículos indexados aún."
        } else {
            categoryCounts.entries.sortedByDescending { it.value }
                .joinToString(" · ") { "${it.key} (${it.value})" }
        }

        val connectorLines = listOf(ConnectorType.WHATSAPP, ConnectorType.GMAIL, ConnectorType.DRIVE).map { type ->
            val cfg = connectorsManager.getConfig(type)
            val state = if (!cfg.isConnected) {
                "Desconectado"
            } else if (type == ConnectorType.WHATSAPP) {
                "${PermissionMode.fromString(cfg.permissionMode).displayName} (solo notificaciones locales)"
            } else {
                "${PermissionMode.fromString(cfg.permissionMode).displayName} (sin cuenta real vinculada)"
            }
            "${type.displayName}: $state"
        }

        val cam = if (prefs.cameraAccessEnabled.value) "ON" else "OFF"
        val scr = if (prefs.screenReadEnabled.value) "ON" else "OFF"
        val acc = if (prefs.accessibilityControlEnabled.value) "ON" else "OFF"
        val voz = if (prefs.backgroundWakeWordEnabled.value) "ON (${prefs.wakeWord.value})" else "OFF"

        val anyHardwareOn = prefs.cameraAccessEnabled.value ||
            prefs.screenReadEnabled.value ||
            prefs.accessibilityControlEnabled.value ||
            prefs.backgroundWakeWordEnabled.value

        val toolForgeStatus = if (prefs.toolForgeEnabled.value) "ON" else "OFF"
        val sections = listOf(
            CapabilitiesSection(
                iconKey = "brain",
                title = "Cerebro Offline",
                detail = "${articles.size} artículos comprimidos · $categorySummary",
                statusBadge = "${articles.size} DOCS",
                isActive = articles.isNotEmpty()
            ),
            CapabilitiesSection(
                iconKey = "tool_forge",
                title = "Auto-generar herramientas",
                detail = "Permiso: $toolForgeStatus · $customToolsCount herramienta(s) propia(s) guardada(s) en el teléfono (solo fórmulas y plantillas seguras, sin código).",
                statusBadge = if (prefs.toolForgeEnabled.value) "$customToolsCount PROPIAS" else "OFF",
                isActive = prefs.toolForgeEnabled.value
            ),
            CapabilitiesSection(
                iconKey = "files",
                title = "Archivos Offline",
                detail = "Lectura y guardado en Cerebro: .txt, .md, .csv, .json, .html, .pdf, .docx, .xlsx. De imágenes solo dimensiones (OCR aparte).",
                statusBadge = "EN EL TELÉFONO",
                isActive = true
            ),
            CapabilitiesSection(
                iconKey = "connectors",
                title = "Conectores (estado real)",
                detail = connectorLines.joinToString("\n"),
                statusBadge = "GRANULAR",
                isActive = true
            ),
            CapabilitiesSection(
                iconKey = "live",
                title = "Modo Live y Control",
                detail = "Interruptores locales — Cámara: $cam · Pantalla: $scr · Accesibilidad: $acc · Voz 2º plano: $voz. Pantalla/Accesibilidad no dan control real de otras apps.",
                statusBadge = if (anyHardwareOn) "ACTIVO" else "BLINDADO",
                isActive = anyHardwareOn
            ),
            CapabilitiesSection(
                iconKey = "tools",
                title = "Utilidades Rápidas Offline",
                detail = "Notas/tareas (${notes.size} guardadas), calculadora/porcentajes, conversor de unidades, glosario ES↔EN y control de permisos por chat.",
                statusBadge = "LISTO",
                isActive = true
            )
        )

        return CapabilitiesCardSummary(
            headerSubtitle = "Estado actual en el teléfono",
            sections = sections
        )
    }

    /**
     * Nunca lanza (salvo cancelación): cualquier fallo interno de una
     * herramienta local se convierte en un envelope de error amable en
     * español, sin filtrar el mensaje de la excepción al usuario.
     */
    suspend fun execute(req: LocalToolRequest): AgentResponseEnvelope {
        return try {
            executeInternal(req)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            AgentResponseEnvelope(
                content = "Uy, algo falló por dentro al ejecutar esa acción y no pude completarla. " +
                    "Inténtalo de nuevo en un momento; si se repite, prueba con otra petición.",
                engineBadge = "Error interno",
                compactSocial = true
            )
        }
    }

    private suspend fun executeInternal(req: LocalToolRequest): AgentResponseEnvelope {
        return when (req.kind) {
            LocalToolKind.NOTE_ADD -> addNoteOrTask(req.payload, isTask = false)
            LocalToolKind.TASK_ADD -> addNoteOrTask(req.payload, isTask = true)
            LocalToolKind.NOTES_LIST -> listNotes()
            LocalToolKind.NOTE_DELETE -> deleteNoteByIndex(req.indexOneBased ?: -1)
            LocalToolKind.TASK_COMPLETE -> completeNoteByIndex(req.indexOneBased ?: -1)
            LocalToolKind.CALCULATE -> {
                val card = LocalToolsEngine.calculate(req.payload)
                if (card != null) {
                    AgentResponseEnvelope(
                        content = "Resultado instantáneo offline:",
                        engineBadge = "Calculadora Offline",
                        utilityCard = card,
                        compactSocial = true
                    )
                } else {
                    AgentResponseEnvelope(
                        content = "No pude evaluar «${req.payload}». Prueba por ejemplo: **15% de 200** o **(120 + 45) * 3**.",
                        engineBadge = "Calculadora Offline",
                        compactSocial = true
                    )
                }
            }
            LocalToolKind.CONVERT_UNIT -> {
                val card = LocalToolsEngine.convertUnit(req.payload)
                if (card != null) {
                    AgentResponseEnvelope(
                        content = "Conversión offline completada:",
                        engineBadge = "Conversor Offline",
                        utilityCard = card,
                        compactSocial = true
                    )
                } else {
                    AgentResponseEnvelope(
                        content = "No pude convertir esas unidades entre sí. Soporto longitud (km, m, mi, ft), peso (kg, g, lb, oz), temperatura (°C, °F, K) y moneda base (USD, EUR, AED/dírham, MXN, COP, ARS, CLP, PEN).",
                        engineBadge = "Conversor Offline",
                        compactSocial = true
                    )
                }
            }
            LocalToolKind.TRANSLATE_GLOSSARY -> {
                val card = LocalToolsEngine.lookupGlossary(req.payload)
                AgentResponseEnvelope(
                    content = "Consulta en glosario esencial offline:",
                    engineBadge = "Glosario Offline",
                    utilityCard = card,
                    inlineAction = ChatInlineAction(
                        type = InlineActionType.OPEN_TAB_KNOWLEDGE,
                        label = "Ver Idiomas en Cerebro"
                    ),
                    compactSocial = true
                )
            }
            LocalToolKind.PERMISSIONS_SHOW -> showPermissions()
            LocalToolKind.PERMISSIONS_LOCK_ALL -> lockAllPermissions()
            LocalToolKind.PERMISSION_CHANGE_REQUEST -> handlePermissionChangeRequest(req)
        }
    }

    private suspend fun addNoteOrTask(rawContent: String, isTask: Boolean): AgentResponseEnvelope {
        val clean = rawContent.trim().take(4_000)
        if (clean.isBlank()) {
            return AgentResponseEnvelope(
                content = "Dime el texto que deseas guardar. Ejemplo: **guarda una nota: revisar permisos**.",
                engineBadge = "Notas Offline",
                compactSocial = true
            )
        }
        localNoteDao.insert(LocalNoteEntity(content = clean, isTask = isTask))
        val all = localNoteDao.getAllOnce()
        val label = if (isTask) "Tarea añadida" else "Nota guardada"
        connectorsManager.logAudit(
            service = "Notas Offline",
            operation = AuditOperation.WRITE,
            decision = AuditDecision.ALLOWED,
            reason = "$label localmente",
            // Auditoría sin el texto de la nota (dato personal).
            detail = "${clean.length} caracteres (contenido no registrado)"
        )
        return AgentResponseEnvelope(
            content = "$label en almacenamiento local offline.",
            engineBadge = "Notas Offline",
            utilityCard = buildNotesCard(all, highlightTitle = "$label (#${all.size})"),
            inlineAction = ChatInlineAction(
                type = InlineActionType.OPEN_NOTES,
                label = "Ver todas las notas"
            ),
            compactSocial = true
        )
    }

    private suspend fun listNotes(): AgentResponseEnvelope {
        val all = localNoteDao.getAllOnce()
        return AgentResponseEnvelope(
            content = if (all.isEmpty()) {
                "Aún no tienes notas ni tareas guardadas. Prueba **guarda una nota: revisar permisos** o **añade tarea: exportar Cerebro**."
            } else {
                "Aquí tienes tus notas y tareas guardadas offline:"
            },
            engineBadge = "Notas Offline",
            utilityCard = buildNotesCard(all, highlightTitle = "Mis Notas y Tareas (${all.size})"),
            compactSocial = true
        )
    }

    private suspend fun deleteNoteByIndex(indexOneBased: Int): AgentResponseEnvelope {
        val all = localNoteDao.getAllOnce()
        if (indexOneBased !in 1..all.size) {
            return AgentResponseEnvelope(
                content = if (all.isEmpty()) "No tienes notas para borrar." else "Indica un número válido entre 1 y ${all.size}.",
                engineBadge = "Notas Offline",
                utilityCard = buildNotesCard(all, highlightTitle = "Mis Notas y Tareas (${all.size})"),
                compactSocial = true
            )
        }
        val target = all[indexOneBased - 1]
        val nowMs = System.currentTimeMillis()
        val confirmed = pendingDeleteId == target.id &&
            pendingDeleteIndex == indexOneBased &&
            nowMs <= pendingDeleteExpiresMs
        if (!confirmed) {
            pendingDeleteId = target.id
            pendingDeleteIndex = indexOneBased
            pendingDeleteExpiresMs = nowMs + 120_000L
            return AgentResponseEnvelope(
                content = "¿Seguro que quieres borrar la #$indexOneBased: «${target.content}»? " +
                    "Repite **borra nota $indexOneBased** en los próximos 2 minutos para confirmar; " +
                    "si no, no borro nada.",
                engineBadge = "Confirmación requerida",
                utilityCard = buildNotesCard(all, highlightTitle = "Mis Notas y Tareas (${all.size})"),
                compactSocial = true
            )
        }
        pendingDeleteId = -1L
        pendingDeleteIndex = -1
        pendingDeleteExpiresMs = 0L
        localNoteDao.deleteById(target.id)
        connectorsManager.logAudit(
            service = "Notas Offline",
            operation = AuditOperation.WRITE,
            decision = AuditDecision.ALLOWED,
            reason = "Nota/tarea eliminada por orden explícita",
            detail = "#$indexOneBased eliminada (contenido no registrado)"
        )
        val remaining = localNoteDao.getAllOnce()
        return AgentResponseEnvelope(
            content = "Eliminada #${indexOneBased}: «${target.content}».",
            engineBadge = "Notas Offline",
            utilityCard = buildNotesCard(remaining, highlightTitle = "Notas actualizadas (${remaining.size})"),
            compactSocial = true
        )
    }

    private suspend fun completeNoteByIndex(indexOneBased: Int): AgentResponseEnvelope {
        val all = localNoteDao.getAllOnce()
        if (indexOneBased !in 1..all.size) {
            return AgentResponseEnvelope(
                content = if (all.isEmpty()) "No tienes tareas para completar." else "Indica un número válido entre 1 y ${all.size}.",
                engineBadge = "Notas Offline",
                utilityCard = buildNotesCard(all, highlightTitle = "Mis Notas y Tareas (${all.size})"),
                compactSocial = true
            )
        }
        val target = all[indexOneBased - 1]
        if (!target.isTask) {
            return AgentResponseEnvelope(
                content = "La #$indexOneBased es una nota, no una tarea: «${target.content.take(200)}». No la marqué como completada.",
                engineBadge = "Notas Offline",
                utilityCard = buildNotesCard(all, highlightTitle = "Mis Notas y Tareas (${all.size})"),
                compactSocial = true
            )
        }
        if (target.isDone) {
            return AgentResponseEnvelope(
                content = "La tarea #$indexOneBased ya estaba completada: «${target.content.take(200)}».",
                engineBadge = "Notas Offline",
                utilityCard = buildNotesCard(all, highlightTitle = "Notas y Tareas (${all.size})"),
                compactSocial = true
            )
        }
        localNoteDao.updateDone(target.id, true)
        val updated = localNoteDao.getAllOnce()
        return AgentResponseEnvelope(
            content = "Completada #${indexOneBased}: «${target.content}».",
            engineBadge = "Notas Offline",
            utilityCard = buildNotesCard(updated, highlightTitle = "Notas y Tareas (${updated.size})"),
            compactSocial = true
        )
    }

    private fun buildNotesCard(items: List<LocalNoteEntity>, highlightTitle: String): LocalUtilityCardSummary {
        val bullets = items.take(50).mapIndexed { idx, n ->
            val marker = when {
                n.isTask && n.isDone -> "[✓]"
                n.isTask -> "[ ]"
                else -> "•"
            }
            "${idx + 1}. $marker ${n.content.take(280)}"
        }
        val doneCount = items.count { it.isTask && it.isDone }
        val taskCount = items.count { it.isTask }
        return LocalUtilityCardSummary(
            toolKind = "NOTES",
            title = highlightTitle,
            primaryValue = if (items.isEmpty()) "0 elementos" else "${items.size} guardado(s)",
            subtitle = if (taskCount > 0) "$doneCount/$taskCount tareas completadas" else "Persistidas en SQLite/Room local",
            bullets = if (items.size > 50) bullets + "… y ${items.size - 50} más (ábrelo en Notas)" else bullets,
            disclaimer = if (items.isNotEmpty()) "Comandos: «borra nota 1» · «completa tarea 1» · «añade tarea: ...»" else ""
        )
    }

    private suspend fun showPermissions(): AgentResponseEnvelope {
        val connBullets = listOf(ConnectorType.WHATSAPP, ConnectorType.GMAIL, ConnectorType.DRIVE).map { type ->
            val cfg = connectorsManager.getConfig(type)
            val mode = if (!cfg.isConnected) {
                "Desconectado"
            } else if (type == ConnectorType.WHATSAPP) {
                "${PermissionMode.fromString(cfg.permissionMode).displayName} (solo notificaciones locales)"
            } else {
                "${PermissionMode.fromString(cfg.permissionMode).displayName} (sin cuenta real vinculada)"
            }
            "${type.displayName}: $mode"
        }
        val hwBullets = listOf(
            "Cámara: ${if (prefs.cameraAccessEnabled.value) "ON" else "OFF"}",
            "Lectura de pantalla (interruptor, sin lectura real): ${if (prefs.screenReadEnabled.value) "ON" else "OFF"}",
            "Accesibilidad/Control (interruptor, sin control real): ${if (prefs.accessibilityControlEnabled.value) "ON" else "OFF"}",
            "Voz 2º plano: ${if (prefs.backgroundWakeWordEnabled.value) "ON (${prefs.wakeWord.value})" else "OFF"}",
            "Auto-generar herramientas: ${if (prefs.toolForgeEnabled.value) "ON" else "OFF"}",
            "Acciones del teléfono: ${if (prefs.phoneActionsEnabled.value) "ON" else "OFF"}"
        )
        return AgentResponseEnvelope(
            content = "Estado real actual de tus permisos locales:",
            engineBadge = "PERMISOS · EN VIVO",
            utilityCard = LocalUtilityCardSummary(
                toolKind = "PERMISSIONS",
                title = "Centro de Permisos",
                primaryValue = if (prefs.airGappedMode.value) "Modo sin red ON" else "Control por permisos",
                subtitle = "Ningún permiso sensible se activa sin tu confirmación.",
                bullets = connBullets + hwBullets
            ),
            inlineAction = ChatInlineAction(
                type = InlineActionType.OPEN_TAB_SECURITY,
                label = "Abrir Seguridad"
            ),
            secondaryActions = listOf(
                ChatInlineAction(
                    type = InlineActionType.OPEN_TAB_CONNECTORS,
                    label = "Conectores"
                )
            ),
            compactSocial = true
        )
    }

    private suspend fun lockAllPermissions(): AgentResponseEnvelope {
        listOf(ConnectorType.WHATSAPP, ConnectorType.GMAIL, ConnectorType.DRIVE).forEach { type ->
            connectorsManager.setPermissionMode(type, PermissionMode.NONE)
            connectorsManager.setConnected(type, false)
        }
        prefs.setCameraAccessEnabled(false)
        prefs.setScreenReadEnabled(false)
        prefs.setAccessibilityControlEnabled(false)
        prefs.setBackgroundWakeWordEnabled(false)
        prefs.setToolForgeEnabled(false)
        prefs.setPhoneActionsEnabled(false)
        connectorsManager.logAudit(
            service = "Control de Permisos",
            operation = AuditOperation.SECURITY,
            decision = AuditDecision.BLOCKED,
            reason = "Bloqueo total solicitado por chat",
            detail = "Conectores desconectados (Ninguno), sensores, ToolForge y acciones del teléfono apagados."
        )
        return AgentResponseEnvelope(
            content = "🔒 **Bloqueo total aplicado.** Desconecté WhatsApp, Gmail y Drive (**Ninguno**) y apagué Cámara, Pantalla, Accesibilidad, voz en segundo plano, Auto-generar herramientas y **Acciones del teléfono**.\n\n" +
                "Nota: el **acceso a notificaciones** de WhatsApp lo concede Android y solo se revoca en **Ajustes del sistema > Acceso a notificaciones**; mientras tanto, con el conector desconectado, Aegis no captura ningún mensaje.",
            engineBadge = "BLOQUEO TOTAL",
            utilityCard = LocalUtilityCardSummary(
                toolKind = "PERMISSIONS",
                title = "Estado Seguro Máximo",
                primaryValue = "Todo bloqueado",
                subtitle = "Puedes reactivar permisos individualmente cuando lo decidas.",
                bullets = listOf(
                    "WhatsApp / Gmail / Drive: Desconectado (Ninguno)",
                    "Cámara / Pantalla / Accesibilidad / Voz / ToolForge: OFF",
                    "Acciones del teléfono: OFF",
                    "Acceso a notificaciones: revocar en Ajustes del sistema"
                )
            ),
            inlineAction = ChatInlineAction(
                type = InlineActionType.OPEN_TAB_SECURITY,
                label = "Revisar Seguridad"
            ),
            compactSocial = true
        )
    }

    private suspend fun handlePermissionChangeRequest(req: LocalToolRequest): AgentResponseEnvelope {
        // Case 1: Connector permission change
        val conn = req.connectorType
        val newMode = req.permissionMode
        if (conn != null && newMode != null) {
            val currentCfg = connectorsManager.getConfig(conn)
            val currentMode = PermissionMode.fromString(currentCfg.permissionMode)

            // Solo se aplica al instante lo que restringe o no amplía nada.
            // Ampliar a lectura (o conectar) también exige confirmación explícita.
            val widens = newMode != PermissionMode.NONE &&
                (!currentCfg.isConnected ||
                    (newMode.allowsRead() && !currentMode.allowsRead()) ||
                    (newMode.allowsWrite() && !currentMode.allowsWrite()))
            if (!widens) {
                connectorsManager.setPermissionMode(conn, newMode)
                if (newMode == PermissionMode.NONE) {
                    connectorsManager.setConnected(conn, false)
                }
                return AgentResponseEnvelope(
                    content = "Permiso de **${conn.displayName}** actualizado de forma segura a **${newMode.displayName}**.",
                    engineBadge = "Permiso Aplicado",
                    utilityCard = LocalUtilityCardSummary(
                        toolKind = "PERMISSIONS",
                        title = conn.displayName,
                        primaryValue = newMode.displayName,
                        subtitle = if (newMode == PermissionMode.NONE) "Conector desconectado." else "Cambio restrictivo aplicado al instante."
                    ),
                    compactSocial = true
                )
            }

            // Widening (read or write) -> MANDATORY explicit user confirmation!
            connectorsManager.logAudit(
                service = conn.displayName,
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.PENDING_HITL,
                reason = "Ampliación a ${newMode.displayName} retenida",
                detail = "Requiere confirmación explícita del usuario."
            )
            return AgentResponseEnvelope(
                content = "No puedo ampliar **${conn.displayName}** a **${newMode.displayName}** sin tu confirmación explícita.",
                engineBadge = "CONFIRMACIÓN REQUERIDA",
                pendingPermissionChange = PendingPermissionChange(
                    requestId = UUID.randomUUID().toString(),
                    targetKind = PermissionTargetKind.CONNECTOR,
                    targetName = conn.displayName,
                    connectorType = conn,
                    requestedConnectorMode = newMode,
                    summary = "Cambiar ${conn.displayName} a ${newMode.displayName}",
                    warning = "Esto amplía el acceso de ${conn.displayName} a ${newMode.displayName} (las acciones de escritura seguirán pidiendo confirmación)."
                ),
                isSecurityBlocked = false
            )
        }

        // Case 2: Hardware / Control permission change
        val hwKind = req.hardwareKind
        val enable = req.hardwareEnabled
        if (hwKind != null && enable != null) {
            val label = when (hwKind) {
                PermissionTargetKind.CAMERA -> "Cámara"
                PermissionTargetKind.SCREEN_READ -> "Lectura de Pantalla"
                PermissionTargetKind.ACCESSIBILITY -> "Accesibilidad y Control de Apps"
                PermissionTargetKind.WAKE_WORD -> "Activación por Voz en 2º Plano"
                PermissionTargetKind.TOOL_FORGE -> "Auto-generar herramientas"
                PermissionTargetKind.CONNECTOR -> "Conector"
            }

            // Turning OFF is always safe immediately
            if (!enable) {
                applyHardwarePermission(hwKind, false)
                connectorsManager.logAudit(
                    service = label,
                    operation = AuditOperation.SECURITY,
                    decision = AuditDecision.BLOCKED,
                    reason = "Permiso desactivado por chat",
                    detail = "$label puesto en OFF."
                )
                return AgentResponseEnvelope(
                    content = "**$label** desactivado de inmediato (**OFF**).",
                    engineBadge = "Permiso Aplicado",
                    compactSocial = true
                )
            }

            // Turning ON sensitive hardware/accessibility -> MANDATORY confirmation card!
            connectorsManager.logAudit(
                service = label,
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.PENDING_HITL,
                reason = "Activación de $label retenida",
                detail = "Esperando confirmación explícita del usuario."
            )
            return AgentResponseEnvelope(
                content = "Por seguridad, activar **$label** requiere tu confirmación explícita.",
                engineBadge = "CONFIRMACIÓN REQUERIDA",
                pendingPermissionChange = PendingPermissionChange(
                    requestId = UUID.randomUUID().toString(),
                    targetKind = hwKind,
                    targetName = label,
                    requestedEnabled = true,
                    summary = "Activar permiso: $label",
                    warning = "Puedes apagarlo en cualquier momento desde el chat o en Seguridad."
                )
            )
        }

        return showPermissions()
    }

    suspend fun applyApprovedPermissionChange(change: PendingPermissionChange) {
        when (change.targetKind) {
            PermissionTargetKind.CONNECTOR -> {
                val type = change.connectorType ?: return
                val mode = change.requestedConnectorMode ?: return
                connectorsManager.setConnected(type, true)
                connectorsManager.setPermissionMode(type, mode)
            }
            else -> applyHardwarePermission(change.targetKind, change.requestedEnabled)
        }
        connectorsManager.logAudit(
            service = change.targetName,
            operation = AuditOperation.SECURITY,
            decision = AuditDecision.ALLOWED,
            reason = "Cambio aprobado explícitamente por el usuario",
            detail = change.summary
        )
    }

    private fun applyHardwarePermission(kind: PermissionTargetKind, enabled: Boolean) {
        when (kind) {
            PermissionTargetKind.CAMERA -> prefs.setCameraAccessEnabled(enabled)
            PermissionTargetKind.SCREEN_READ -> prefs.setScreenReadEnabled(enabled)
            PermissionTargetKind.ACCESSIBILITY -> prefs.setAccessibilityControlEnabled(enabled)
            PermissionTargetKind.WAKE_WORD -> prefs.setBackgroundWakeWordEnabled(enabled)
            PermissionTargetKind.TOOL_FORGE -> prefs.setToolForgeEnabled(enabled)
            PermissionTargetKind.CONNECTOR -> Unit
        }
    }
}
