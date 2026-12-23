package com.example.domain.evolution

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.AegisDatabase
import com.example.data.local.BackgroundLearningPrefs
import com.example.data.local.PreferencesManager
import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.data.model.ChatMessageUi
import com.example.data.model.KnowledgeSourceType
import com.example.data.model.MessageSender
import com.example.data.model.QueryEngineMode
import com.example.data.model.ResourceProfile
import com.example.data.model.XpEvent
import com.example.data.repository.AegisRepository
import com.example.domain.ai.SynthesizedKnowledge
import com.example.domain.perf.ThermalGuard
import com.example.domain.web.WebKnowledgeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

data class AutonomousEvolutionOutcome(
    val executed: Boolean,
    val skippedReason: String = "",
    val goalsPlanned: List<LearningGoal> = emptyList(),
    val learnedTitles: List<String> = emptyList(),
    val mergedCount: Int = 0,
    val addedCount: Int = 0,
    val synapsesCreated: Int = 0,
    val proposalsCreated: Int = 0,
    val xpGained: Int = 0,
    val summary: String = "",
    val shouldRetry: Boolean = false,
    val searchedTopics: List<String> = emptyList()
)

/**
 * Shared execution engine used by both AutonomousEvolutionWorker (WorkManager background)
 * and foreground manual triggers ("evoluciona" / "mejórate").
 * Enforces strict privacy, Air-Gap, OFFLINE, ECO, and Constitution guardrails.
 */
object AutonomousEvolutionRunner {

    const val CHANNEL_ID = "aegis_autonomous_evolution"
    private const val NOTIFICATION_ID = 4107
    private const val REQUEST_PAUSE_MS = 850L
    private const val MAX_GOALS_PER_CYCLE = 2
    private const val MAX_GOALS_STRICT_BATTERY = 1

    // Un solo ciclo a la vez en el proceso: el periódico, el one-time manual
    // y el foreground tienen nombres únicos distintos en WorkManager y
    // podían solaparse (doble red, doble XP, fichas duplicadas).
    private val cycleMutex = Mutex()

    // Búsquedas online ya hechas en esta sesión del proceso (tope duro).
    private val sessionSearches = java.util.concurrent.atomic.AtomicInteger(0)

    fun sessionSearchesUsed(): Int = sessionSearches.get()

    suspend fun runCycle(
        context: Context,
        triggerSource: String,
        isManualOverride: Boolean,
        // Temas exactos aprobados en la tarjeta HITL del chat; si viene,
        // no se replantea la agenda ni se busca nada fuera de esta lista.
        approvedGoals: List<LearningGoal>? = null
    ): AutonomousEvolutionOutcome {
        if (!cycleMutex.tryLock()) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Ya hay un ciclo de evolución en curso.",
                summary = "Omitido: ya hay un ciclo de evolución en curso.",
                shouldRetry = !isManualOverride
            )
        }
        try {
            return runCycleLocked(context, triggerSource, isManualOverride, approvedGoals)
        } finally {
            cycleMutex.unlock()
        }
    }

    private suspend fun runCycleLocked(
        context: Context,
        triggerSource: String,
        isManualOverride: Boolean,
        approvedGoals: List<LearningGoal>? = null
    ): AutonomousEvolutionOutcome {
        val appContext = context.applicationContext
        val bgPrefs = BackgroundLearningPrefs(appContext)
        val bgConfig = bgPrefs.current
        val prefs = PreferencesManager(appContext)
        val repo = AegisRepository(appContext)
        val resourceGovernor = repo.resourceGovernor
        val effConfig = resourceGovernor.refreshTelemetry()

        // 1) Mandatory safety & resource gates before any network/CPU work
        if (!bgConfig.selfLearningEnabled) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Auto-aprendizaje apagado.",
                summary = "Omitido: el auto-aprendizaje está apagado en Cerebro."
            )
        }
        if (!isManualOverride && !bgConfig.backgroundLearningEnabled) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Aprendizaje en segundo plano apagado.",
                summary = "Omitido: auto-evolución en segundo plano desactivada."
            )
        }
        if (prefs.airGappedMode.value) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Modo aislado (Air-Gap) activo.",
                summary = "Omitido: el modo aislado (Air-Gap) bloquea toda salida a internet."
            )
        }
        val queryMode = prefs.queryEngineMode.value
        if (queryMode == QueryEngineMode.OFFLINE) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Motor sin conexión seleccionado.",
                summary = "Omitido: motor configurado sin conexión (offline local)."
            )
        }
        if (effConfig.effectiveProfile == ResourceProfile.ECO) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Perfil de ahorro activo (batería o ahorro estricto).",
                summary = "Omitido: perfil de ahorro de recursos activo."
            )
        }
        val thermalStatus = ThermalGuard.evaluate(appContext)
        if (!isManualOverride && thermalStatus.shouldThrottleBackground) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = thermalStatus.reason,
                summary = "Pospuesto por temperatura del teléfono: ${thermalStatus.reason}",
                shouldRetry = true
            )
        }
        if (!repo.isNetworkAvailable()) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Sin conexión de red disponible.",
                summary = "Omitido: sin conexión a internet.",
                shouldRetry = !isManualOverride
            )
        }
        // Wifi por defecto: con «solo wifi» activado no se gastan datos
        // móviles ni siquiera en el ciclo manual aprobado.
        if (bgConfig.onlyOnWifi && !repo.isWifiConnected()) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Solo wifi activado y no hay wifi.",
                summary = "Omitido: tienes «solo con wifi» activado y ahora no hay wifi; no gasto datos móviles.",
                shouldRetry = !isManualOverride
            )
        }
        if (sessionSearches.get() >= SelfImprovementEngine.MAX_SEARCHES_PER_SESSION) {
            return AutonomousEvolutionOutcome(
                executed = false,
                skippedReason = "Tope de búsquedas de la sesión alcanzado.",
                summary = "Omitido: ya hice ${SelfImprovementEngine.MAX_SEARCHES_PER_SESSION} búsquedas en esta sesión; el tope protege datos y batería."
            )
        }

        return withContext(resourceGovernor.ioDispatcher()) {
            val db = AegisDatabase.getInstance(appContext)
            val xpBefore = repo.evolutionEngine.getStateOnce().xpTotal
            val articles = db.knowledgeDao().getAllArticlesOnce()
            val recentEntities = db.chatDao().getRecentMessagesOnce(limit = 40)
            val userTwin = repo.userTwinManager.getProfileOnce()

            val batteryAwareCap = if (effConfig.batteryPercent in 0..35 && !effConfig.isCharging) {
                MAX_GOALS_STRICT_BATTERY
            } else {
                MAX_GOALS_PER_CYCLE
            }
            val remainingSearches = (SelfImprovementEngine.MAX_SEARCHES_PER_SESSION -
                sessionSearches.get()).coerceAtLeast(0)
            val safeApprovedGoals = approvedGoals
                ?.map { it.copy(topic = it.topic.trim().replace(Regex("\\s+"), " ").take(120)) }
                ?.filter { it.topic.length >= 3 }
                ?.distinctBy { it.topic.lowercase() }
            var goals = (safeApprovedGoals ?: LearningAgendaPlanner.planGoals(
                articles = articles,
                recentMessagesNewestFirst = recentEntities,
                userTwin = userTwin,
                focusTopics = bgConfig.autoFocusTopics,
                maxGoals = batteryAwareCap
            )).take(minOf(remainingSearches, SelfImprovementEngine.MAX_SEARCHES_PER_SESSION))

            if (goals.isEmpty()) {
                return@withContext AutonomousEvolutionOutcome(
                    executed = true,
                    summary = "Agenda vacía: la memoria local ya está equilibrada."
                )
            }

            val draftCount = articles.count { art ->
                art.tagsCsv.split(",").any { it.trim() == SelfImprovementEngine.DRAFT_TAG }
            }
            goals = goals.take(
                (SelfImprovementEngine.MAX_UNVERIFIED_DRAFTS - draftCount).coerceAtLeast(0)
            )
            if (draftCount >= SelfImprovementEngine.MAX_UNVERIFIED_DRAFTS) {
                return@withContext AutonomousEvolutionOutcome(
                    executed = false,
                    skippedReason = "Demasiados borradores sin verificar.",
                    summary = "Omitido: ya hay $draftCount fichas borrador sin verificar (tope ${SelfImprovementEngine.MAX_UNVERIFIED_DRAFTS}). Revisa o borra algunas en Cerebro antes de aprender más."
                )
            }

            var added = 0
            var merged = 0
            var errorCount = 0
            val learnedTitles = mutableListOf<String>()
            val searchedTopics = mutableListOf<String>()
            val sourcesUsed = linkedSetOf<String>()
            // Sin refinado con Gemini: el borrador guarda la fuente pública
            // tal cual, etiquetada sin verificar, sin síntesis que invente.

            for ((index, goal) in goals.withIndex()) {
                // Re-chequeo entre metas con preferencias FRESCAS: la
                // instancia creada al inicio no ve cambios hechos desde
                // la UI (otro PreferencesManager) durante el ciclo.
                val freshPrefs = PreferencesManager(appContext)
                val freshBg = bgPrefs.current
                if (!freshBg.selfLearningEnabled ||
                    freshPrefs.airGappedMode.value ||
                    freshPrefs.queryEngineMode.value == QueryEngineMode.OFFLINE ||
                    (!isManualOverride && !freshBg.backgroundLearningEnabled) ||
                    (freshBg.onlyOnWifi && !repo.isWifiConnected()) ||
                    !repo.isNetworkAvailable()
                ) {
                    break
                }

                sessionSearches.incrementAndGet()
                searchedTopics += goal.topic
                // Fuentes públicas existentes (Wikipedia/DuckDuckGo/arXiv/GitHub)
                val webResult = try {
                    fetchForGoal(repo, goal)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    errorCount++
                    null
                }
                if (webResult != null) {
                    val primarySource = webResult.sourceLabel.substringBefore(" ").ifBlank { "Web" }
                    // Fast lexical/title similarity guard to avoid storing exact duplicates.
                    // Reusa la foto inicial del ciclo (la deduplicación al
                    // guardar cubre lo aprendido dentro del mismo ciclo) en
                    // vez de recargar todas las fichas por cada meta.
                    val incomingTokens = com.example.domain.knowledge.CompressionUtil.tokenize(webResult.title).toSet()
                    val isNearIdentical = incomingTokens.size >= 2 && articles.any { existing ->
                        val exTokens = com.example.domain.knowledge.CompressionUtil.tokenize(existing.title).toSet()
                        val union = incomingTokens.union(exTokens).size
                        union > 0 && incomingTokens.intersect(exTokens).size.toDouble() / union.toDouble() >= 0.90 &&
                            existing.confidenceScore >= 0.86f
                    }
                    if (!isNearIdentical) {
                        val dateLabel = java.text.SimpleDateFormat(
                            "dd/MM/yyyy", java.util.Locale("es", "ES")
                        ).format(java.util.Date())
                        val synthesized = SynthesizedKnowledge(
                            title = webResult.title.take(120),
                            category = webResult.suggestedCategory,
                            summary = "Borrador sin verificar: ${webResult.summary.take(180)}",
                            body = "BORRADOR SIN VERIFICAR · Fuente: ${webResult.sourceLabel} · " +
                                "Fecha: $dateLabel · Puede contener errores o rumores; " +
                                "no sustituye datos confirmados ni correcciones tuyas.\n\n" +
                                webResult.body.take(3600),
                            tags = (webResult.tags + listOf(
                                SelfImprovementEngine.DRAFT_TAG, "no-verificado"
                            )).distinct().take(8),
                            engineUsed = webResult.badgeLabel
                        )
                        val upsert = repo.knowledgeHarvester.upsertDeduplicated(
                            synthesized = synthesized,
                            sourceLabel = "Borrador sin verificar · ${webResult.sourceLabel} · $dateLabel",
                            sourceUrl = webResult.sourceUrl,
                            sourceType = KnowledgeSourceType.URL,
                            confidenceScore = 0.45f,
                            asUnverifiedDraft = true
                        )
                        upsert.onSuccess { res ->
                            sourcesUsed.add(primarySource)
                            if (res.merged) merged++ else added++
                            learnedTitles.add(if (res.merged) "${res.title} (fusionada)" else res.title)
                        }.onFailure {
                            errorCount++
                        }
                    }
                } else {
                    errorCount++
                }

                if (index < goals.lastIndex) {
                    delay(REQUEST_PAUSE_MS)
                }
            }

            // Build Evolution Report & compute synapses (NEVER auto-applies changes!)
            val recentUiMessages = recentEntities.map { e ->
                ChatMessageUi(
                    id = e.id,
                    sender = runCatching { MessageSender.valueOf(e.sender) }.getOrDefault(MessageSender.AGENT),
                    content = e.content,
                    engineBadge = e.engineBadge,
                    timestampMs = e.timestampMs
                )
            }
            val report = repo.selfReflectionEngine.runConsolidation(
                recentMessages = recentUiMessages,
                allowOnlineGemini = false // Keep background reflection lightweight and quota-safe
            )
            if (report.synapsesCreated > 0 || added + merged > 0) {
                repo.evolutionEngine.recordEvent(
                    XpEvent.REFLECTION_COMPLETED,
                    "Ciclo $triggerSource (${added + merged} fichas)"
                )
            }

            val xpAfter = repo.evolutionEngine.getStateOnce().xpTotal
            val xpGained = (xpAfter - xpBefore).coerceAtLeast(0)
            val now = System.currentTimeMillis()
            val summary = buildString {
                if (added > 0 || merged > 0) {
                    val srcLabel = sourcesUsed.joinToString("/").ifBlank { "fuente pública" }
                    if (added > 0) append("+$added ficha${if (added == 1) "" else "s"} borrador sin verificar de $srcLabel")
                    if (merged > 0) {
                        if (isNotEmpty()) append(", ")
                        append("$merged fusionada${if (merged == 1) "" else "s"}")
                    }
                    append(", $errorCount error${if (errorCount == 1) "" else "es"}")
                    if (xpGained > 0) append(" · +$xpGained XP")
                } else {
                    append("Sin fichas nuevas, $errorCount error${if (errorCount == 1) "" else "es"} · ${report.synapsesCreated} sinapsis revisadas")
                }
                if (report.proposalsCreated > 0) {
                    append(" · ${report.proposalsCreated} propuesta(s) pendiente(s)")
                }
            }

            bgPrefs.recordRunResult(
                timestampMs = now,
                summary = summary,
                learnedCount = added + merged,
                xpGained = xpGained
            )

            repo.connectorsManager.logAudit(
                service = "Auto-Evolución",
                operation = AuditOperation.KNOWLEDGE,
                decision = if (added + merged > 0 || report.synapsesCreated > 0) AuditDecision.ALLOWED else AuditDecision.SANITIZED,
                reason = "Ciclo $triggerSource completado",
                detail = summary
            )

            if (bgConfig.notificationsEnabled && (added + merged > 0 || report.proposalsCreated > 0)) {
                postDiscreetNotification(
                    context = appContext,
                    learnedCount = added + merged,
                    xpGained = xpGained
                )
            }

            AutonomousEvolutionOutcome(
                executed = true,
                // Si todas las metas fallaron (red caída a mitad), reintentar
                // con backoff en vez de dar el ciclo por bueno.
                shouldRetry = !isManualOverride && goals.isNotEmpty() &&
                    added + merged == 0 && errorCount >= goals.size,
                goalsPlanned = goals,
                learnedTitles = learnedTitles,
                mergedCount = merged,
                addedCount = added,
                synapsesCreated = report.synapsesCreated,
                proposalsCreated = report.proposalsCreated,
                xpGained = xpGained,
                summary = summary,
                searchedTopics = searchedTopics
            )
        }
    }

    private suspend fun fetchForGoal(
        repo: AegisRepository,
        goal: LearningGoal
    ): WebKnowledgeResult? {
        val client = repo.publicKnowledgeClient
        return when (goal.sourceHint) {
            LearningSourceHint.GITHUB -> {
                client.fetchGithubReadmeSummary(goal.topic)
                    ?: client.fetchDuckDuckGoAnswer(goal.topic)
            }
            LearningSourceHint.ARXIV -> {
                client.fetchArxivSummaries(goal.topic, maxResults = 1).firstOrNull()
                    ?: client.fetchWikipediaSummary(goal.topic)
                    ?: client.fetchDuckDuckGoAnswer(goal.topic)
            }
            LearningSourceHint.WIKIPEDIA -> {
                client.fetchWikipediaSummary(goal.topic)
                    ?: client.fetchDuckDuckGoAnswer(goal.topic)
            }
            LearningSourceHint.DUCKDUCKGO -> {
                client.fetchDuckDuckGoAnswer(goal.topic)
                    ?: client.fetchWikipediaSummary(goal.topic)
            }
            LearningSourceHint.AUTO -> {
                // Máx. 2 peticiones por meta: cada fallback gasta datos.
                client.fetchWikipediaSummary(goal.topic)
                    ?: client.fetchDuckDuckGoAnswer(goal.topic)
            }
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = mgr.getNotificationChannel(CHANNEL_ID)
            if (existing != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Auto-Evolución de Aegis Core",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Resúmenes discretos de temas aprendidos en segundo plano."
                setShowBadge(false)
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun postDiscreetNotification(
        context: Context,
        learnedCount: Int,
        xpGained: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        runCatching {
            ensureNotificationChannel(context)
            val contentText = buildString {
                if (learnedCount > 0) append("$learnedCount ficha(s) indexada(s)")
                else append("Auto-reflexión completada")
                if (xpGained > 0) append(" · +$xpGained XP")
                // Sin títulos en la notificación: pueden ser temas
                // personales y se ven en la pantalla de bloqueo.
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_sync)
                .setContentTitle("Aegis Core evolucionó en segundo plano")
                .setContentText(contentText)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}

/**
 * WorkManager CoroutineWorker for periodic or one-time controlled autonomous learning.
 */
class AutonomousEvolutionWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val trigger = (inputData.getString(KEY_TRIGGER_SOURCE) ?: "periodic")
                .replace(Regex("[^\\p{L}0-9 _-]"), "").trim().take(40).ifBlank { "periodic" }
            val isManual = inputData.getBoolean(KEY_IS_MANUAL, false)
            val outcome = AutonomousEvolutionRunner.runCycle(
                context = applicationContext,
                triggerSource = trigger,
                isManualOverride = isManual
            )
            if (outcome.shouldRetry && runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                Result.success(
                    workDataOf(
                        KEY_SUMMARY to outcome.summary,
                        KEY_LEARNED_COUNT to (outcome.addedCount + outcome.mergedCount),
                        KEY_XP_GAINED to outcome.xpGained
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                Result.failure(
                    workDataOf(
                        KEY_SUMMARY to "Error en evolución autónoma."
                    )
                )
            }
        }
    }

    companion object {
        const val KEY_TRIGGER_SOURCE = "trigger_source"
        const val KEY_IS_MANUAL = "is_manual"
        const val KEY_SUMMARY = "summary"
        const val KEY_LEARNED_COUNT = "learned_count"
        const val KEY_XP_GAINED = "xp_gained"
        private const val MAX_RETRIES = 2
    }
}

typealias AutonomousLearningWorker = AutonomousEvolutionWorker

