package com.example.domain.evolution

import com.example.data.local.EvolutionDao
import com.example.data.local.EvolutionStateEntity
import com.example.data.model.EvolutionLogEntry
import com.example.data.model.EvolutionStage
import com.example.data.model.EvolutionStateUi
import com.example.data.model.LevelUpEvent
import com.example.data.model.XpEvent
import com.example.domain.perf.ResourceGovernor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages Aegis Core's persistent XP, cognitive evolution stage, domain counters,
 * and milestone history in Room on ResourceGovernor's bounded IO dispatcher.
 */
class EvolutionEngine(
    private val evolutionDao: EvolutionDao,
    private val resourceGovernor: ResourceGovernor
) {
    // Compartido entre instancias (worker crea su propio repositorio):
    // sin esto dos recordEvent concurrentes perdían actualizaciones.

    val stateFlow: Flow<EvolutionStateUi> = evolutionDao.observeState().map { entity ->
        entity?.toUi() ?: EvolutionStateUi()
    }

    suspend fun ensureInitialized() = withContext(resourceGovernor.ioDispatcher()) {
        MUTEX.withLock {
            if (evolutionDao.getStateOnce() == null) {
                evolutionDao.upsert(EvolutionStateEntity())
            }
        }
    }

    suspend fun getStateOnce(): EvolutionStateUi = withContext(resourceGovernor.ioDispatcher()) {
        evolutionDao.getStateOnce()?.toUi() ?: EvolutionStateUi()
    }

    /**
     * Grants XP for a real system event and returns a LevelUpEvent if level or stage increased.
     */
    suspend fun recordEvent(
        event: XpEvent,
        customDetail: String = ""
    ): LevelUpEvent? = withContext(resourceGovernor.ioDispatcher()) {
        MUTEX.withLock {
            val now = System.currentTimeMillis()
            val current = evolutionDao.getStateOnce() ?: EvolutionStateEntity(updatedAtMs = now)
            val prevLevel = current.level.coerceAtLeast(1)
            val prevRank = EvolutionStage.forLevel(prevLevel)
            val nextXp = (current.xpTotal.toLong() + event.xpDelta)
                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            val nextLevel = EvolutionStage.levelForXp(nextXp)
            val nextRank = EvolutionStage.forLevel(nextLevel)
            val nextLabel = EvolutionStage.formatLabel(nextLevel)
            val leveledUp = nextLevel > prevLevel
            val rankedUp = nextRank.rankOrder > prevRank.rankOrder

            val logEntries = decodeLog(current.evolutionLogJson).toMutableList()
            val entryText = buildString {
                if (rankedUp) {
                    append("ASCENSO DE RANGO → $nextLabel · ")
                } else if (leveledUp) {
                    append("EVOLUCIÓN → $nextLabel · ")
                }
                append(event.label)
                if (customDetail.isNotBlank()) {
                    append(" (${customDetail.replace(Regex("\\s+"), " ").trim().take(80)})")
                }
            }
            if (event.xpDelta > 0 || leveledUp || logEntries.isEmpty()) {
                logEntries.add(
                    0,
                    EvolutionLogEntry(
                        timestampMs = now,
                        eventLabel = entryText.take(140),
                        xpDelta = event.xpDelta,
                        newLevel = nextLevel,
                        stageName = nextLabel
                    )
                )
            }
            val cappedLog = logEntries.take(MAX_LOG_ENTRIES)

            val updated = current.copy(
                id = 1,
                xpTotal = nextXp,
                level = nextLevel,
                stageName = nextLabel,
                knowledgeCreated = bump(current.knowledgeCreated, event == XpEvent.KNOWLEDGE_CREATED),
                knowledgeMerged = bump(current.knowledgeMerged, event == XpEvent.KNOWLEDGE_MERGED),
                offlineHits = bump(current.offlineHits, event == XpEvent.OFFLINE_HIT),
                onlineAssists = bump(current.onlineAssists, event == XpEvent.ONLINE_ASSIST),
                positiveFeedbackCount = bump(current.positiveFeedbackCount, event == XpEvent.POSITIVE_FEEDBACK),
                negativeFeedbackCount = bump(current.negativeFeedbackCount, event == XpEvent.NEGATIVE_FEEDBACK),
                reflectionsCompleted = bump(current.reflectionsCompleted, event == XpEvent.REFLECTION_COMPLETED),
                evolutionLogJson = encodeLog(cappedLog),
                updatedAtMs = now
            )
            evolutionDao.upsert(updated)

            if (leveledUp) {
                LevelUpEvent(
                    previousLevel = prevLevel,
                    newLevel = nextLevel,
                    newStageName = nextLabel,
                    xpTotal = nextXp,
                    timestampMs = now
                )
            } else {
                null
            }
        }
    }

    suspend fun exportJson(): JSONObject = withContext(resourceGovernor.ioDispatcher()) {
        val state = getStateOnce()
        val logArr = JSONArray()
        state.evolutionLog.forEach { entry ->
            logArr.put(
                JSONObject()
                    .put("ts", entry.timestampMs)
                    .put("ev", entry.eventLabel)
                    .put("xp", entry.xpDelta)
                    .put("lv", entry.newLevel)
                    .put("st", entry.stageName)
            )
        }
        JSONObject()
            .put("xpTotal", state.xpTotal)
            .put("level", state.level)
            .put("stageName", state.stageName)
            .put("knowledgeCreated", state.knowledgeCreated)
            .put("knowledgeMerged", state.knowledgeMerged)
            .put("offlineHits", state.offlineHits)
            .put("onlineAssists", state.onlineAssists)
            .put("positiveFeedbackCount", state.positiveFeedbackCount)
            .put("negativeFeedbackCount", state.negativeFeedbackCount)
            .put("reflectionsCompleted", state.reflectionsCompleted)
            .put("evolutionLog", logArr)
            .put("updatedAtMs", state.updatedAtMs)
    }

    suspend fun importJson(obj: JSONObject) = withContext(resourceGovernor.ioDispatcher()) {
        MUTEX.withLock {
            val current = evolutionDao.getStateOnce() ?: EvolutionStateEntity()
            val incomingXp = obj.optInt("xpTotal", 0).coerceAtLeast(0)
            // Non-destructive: keep the higher XP milestone so restoring never downgrades progress
            val mergedXp = maxOf(current.xpTotal, incomingXp)
            val level = EvolutionStage.levelForXp(mergedXp)
            val label = EvolutionStage.formatLabel(level)
            val incomingLogArr = obj.optJSONArray("evolutionLog") ?: JSONArray()
            val incomingLog = (0 until minOf(incomingLogArr.length(), MAX_LOG_ENTRIES))
                .mapNotNull { i ->
                    val e = incomingLogArr.optJSONObject(i) ?: return@mapNotNull null
                    EvolutionLogEntry(
                        timestampMs = e.optLong("ts", 0L),
                        eventLabel = e.optString("ev").take(140).ifBlank { return@mapNotNull null },
                        xpDelta = e.optInt("xp", 0),
                        newLevel = e.optInt("lv", 1).coerceAtLeast(1),
                        stageName = e.optString("st", EvolutionStage.formatLabel(1)).take(80)
                    )
                }
            val mergedLog = (decodeLog(current.evolutionLogJson) + incomingLog)
                .distinctBy { "${it.timestampMs}_${it.eventLabel}" }
                .sortedByDescending { it.timestampMs }
                .take(MAX_LOG_ENTRIES)

            evolutionDao.upsert(
                EvolutionStateEntity(
                    id = 1,
                    xpTotal = mergedXp,
                    level = level,
                    stageName = label,
                    knowledgeCreated = maxOf(current.knowledgeCreated, obj.optInt("knowledgeCreated", 0)).coerceIn(0, 1_000_000_000),
                    knowledgeMerged = maxOf(current.knowledgeMerged, obj.optInt("knowledgeMerged", 0)).coerceIn(0, 1_000_000_000),
                    offlineHits = maxOf(current.offlineHits, obj.optInt("offlineHits", 0)).coerceIn(0, 1_000_000_000),
                    onlineAssists = maxOf(current.onlineAssists, obj.optInt("onlineAssists", 0)).coerceIn(0, 1_000_000_000),
                    positiveFeedbackCount = maxOf(current.positiveFeedbackCount, obj.optInt("positiveFeedbackCount", 0)).coerceIn(0, 1_000_000_000),
                    negativeFeedbackCount = maxOf(current.negativeFeedbackCount, obj.optInt("negativeFeedbackCount", 0)).coerceIn(0, 1_000_000_000),
                    reflectionsCompleted = maxOf(current.reflectionsCompleted, obj.optInt("reflectionsCompleted", 0)).coerceIn(0, 1_000_000_000),
                    evolutionLogJson = encodeLog(mergedLog),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    companion object {
        private val MUTEX = Mutex()

        /** Contador saneado: nunca negativo ni desbordado. */
        private fun bump(value: Int, active: Boolean): Int =
            (value.coerceIn(0, 1_000_000_000) + if (active) 1 else 0)
                .coerceAtMost(1_000_000_000)
        private const val MAX_LOG_ENTRIES = 60

        fun encodeLog(entries: List<EvolutionLogEntry>): String {
            val arr = JSONArray()
            entries.forEach { e ->
                arr.put(
                    JSONObject()
                        .put("ts", e.timestampMs)
                        .put("ev", e.eventLabel)
                        .put("xp", e.xpDelta)
                        .put("lv", e.newLevel)
                        .put("st", e.stageName)
                )
            }
            return arr.toString()
        }

        fun decodeLog(json: String): List<EvolutionLogEntry> {
            if (json.isBlank() || json.length > 100_000) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                (0 until minOf(arr.length(), MAX_LOG_ENTRIES)).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    EvolutionLogEntry(
                        timestampMs = o.optLong("ts", 0L),
                        eventLabel = o.optString("ev").take(140).ifBlank { return@mapNotNull null },
                        xpDelta = o.optInt("xp", 0),
                        newLevel = o.optInt("lv", 1).coerceAtLeast(1),
                        stageName = o.optString("st", EvolutionStage.formatLabel(1)).take(80)
                    )
                }
            }.getOrDefault(emptyList())
        }

        fun EvolutionStateEntity.toUi(): EvolutionStateUi {
            val resolvedLevel = EvolutionStage.levelForXp(xpTotal)
            val resolvedLabel = EvolutionStage.formatLabel(resolvedLevel)
            return EvolutionStateUi(
                xpTotal = xpTotal.coerceAtLeast(0),
                level = resolvedLevel,
                stageName = resolvedLabel,
                knowledgeCreated = knowledgeCreated.coerceAtLeast(0),
                knowledgeMerged = knowledgeMerged.coerceAtLeast(0),
                offlineHits = offlineHits.coerceAtLeast(0),
                onlineAssists = onlineAssists.coerceAtLeast(0),
                positiveFeedbackCount = positiveFeedbackCount.coerceAtLeast(0),
                negativeFeedbackCount = negativeFeedbackCount.coerceAtLeast(0),
                reflectionsCompleted = reflectionsCompleted.coerceAtLeast(0),
                evolutionLog = decodeLog(evolutionLogJson),
                updatedAtMs = updatedAtMs
            )
        }
    }
}
