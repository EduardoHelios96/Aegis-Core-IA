package com.example.domain.evolution

import com.example.data.local.UserTwinDao
import com.example.data.local.UserTwinProfileEntity
import com.example.data.model.ResponseStylePref
import com.example.data.model.TechnicalTonePref
import com.example.data.model.UserTwinProfileUi
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.perf.ResourceGovernor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 100% local User Twin model stored in Room.
 * Learns response style, technical tone, language, recurring interests, and active projects
 * from user interactions and thumbs feedback — fully editable and clearable by the user.
 */
class UserTwinManager(
    private val userTwinDao: UserTwinDao,
    private val resourceGovernor: ResourceGovernor
) {
    // Compartido entre instancias (ver EvolutionEngine).

    val profileFlow: Flow<UserTwinProfileUi> = userTwinDao.observeProfile().map { entity ->
        entity?.toUi() ?: UserTwinProfileUi()
    }

    suspend fun ensureInitialized() = withContext(resourceGovernor.ioDispatcher()) {
        MUTEX.withLock {
            if (userTwinDao.getProfileOnce() == null) {
                userTwinDao.upsert(UserTwinProfileEntity())
            }
        }
    }

    suspend fun getProfileOnce(): UserTwinProfileUi = withContext(resourceGovernor.ioDispatcher()) {
        userTwinDao.getProfileOnce()?.toUi() ?: UserTwinProfileUi()
    }

    suspend fun saveProfile(profile: UserTwinProfileUi) = withContext(resourceGovernor.ioDispatcher()) {
        MUTEX.withLock {
            userTwinDao.upsert(
                profile.copy(
                    preferredLanguage = profile.preferredLanguage.trim().ifBlank { "Español" }.take(32),
                    interests = profile.interests
                        .map { it.replace(",", " ").trim().take(64) }
                        .filter { it.isNotBlank() }.distinct().take(18),
                    activeProjects = profile.activeProjects
                        .map { it.replace(",", " ").trim().take(64) }
                        .filter { it.isNotBlank() }.distinct().take(12),
                    updatedAtMs = System.currentTimeMillis()
                ).toEntity()
            )
        }
    }

    suspend fun resetProfile() = withContext(resourceGovernor.ioDispatcher()) {
        MUTEX.withLock {
            userTwinDao.upsert(UserTwinProfileEntity(updatedAtMs = System.currentTimeMillis()))
        }
    }

    /**
     * Lightweight local signal extraction from user prompts (never calls network).
     * Detects explicit style preferences, projects, and recurring technical interests.
     */
    suspend fun observeUserPrompt(prompt: String) = withContext(resourceGovernor.ioDispatcher()) {
        if (resourceGovernor.shouldPauseBackgroundTasks()) return@withContext
        val clean = prompt.trim()
        if (clean.length < 6) return@withContext
        val norm = CompressionUtil.normalizeText(clean)

        MUTEX.withLock {
            val current = userTwinDao.getProfileOnce()?.toUi() ?: UserTwinProfileUi()
            var changed = false
            var style = current.stylePreference
            var tone = current.tonePreference
            var codeBlocks = current.preferredCodeBlocks
            val interests = current.interests.toMutableList()
            val projects = current.activeProjects.toMutableList()

            if (Regex("\\b(se breve|resumido|conciso|en pocas palabras|corto|directo)\\b").containsMatchIn(norm)) {
                if (style != ResponseStylePref.CONCISO) {
                    style = ResponseStylePref.CONCISO
                    changed = true
                }
            } else if (Regex("\\b(detallado|paso a paso|profundiza|explica bien|completo)\\b").containsMatchIn(norm)) {
                if (style != ResponseStylePref.DETALLADO) {
                    style = ResponseStylePref.DETALLADO
                    changed = true
                }
            }

            if (Regex("\\b(explica simple|para principiantes|sin tecnicismos|facil)\\b").containsMatchIn(norm)) {
                if (tone != TechnicalTonePref.SIMPLE) {
                    tone = TechnicalTonePref.SIMPLE
                    changed = true
                }
            } else if (Regex("\\b(codigo|kotlin|arquitectura|sql|api|compose|algoritmo)\\b").containsMatchIn(norm)) {
                if (!codeBlocks) {
                    codeBlocks = true
                    changed = true
                }
            }

            val projectMatch = Regex("(?i)(?:mi proyecto|estoy desarrollando|trabajando en)\\s+([\\p{L}0-9_\\- ]{3,32})").find(clean)
            projectMatch?.groupValues?.getOrNull(1)?.trim()?.trimEnd('.', ',', ';')
                ?.split(Regex("\\s+"))?.take(3)?.joinToString(" ")
                ?.takeIf { proj ->
                    proj.length >= 3 &&
                        proj.substringBefore(' ').lowercase() !in
                        setOf("la", "el", "una", "un", "mi", "los", "las", "en", "con")
                }
                ?.let { proj ->
                if (projects.none { it.equals(proj, ignoreCase = true) }) {
                    projects.add(0, proj)
                    changed = true
                }
            }

            val domainKeywords = listOf(
                "kotlin", "android", "compose", "room", "fts5", "rag", "gemini",
                "ia", "inteligencia artificial", "ciberseguridad", "fisica", "historia",
                "derecho", "salud", "idiomas", "arxiv", "python", "arquitectura"
            )
            domainKeywords.firstOrNull { kw ->
                Regex("\\b${Regex.escape(kw)}\\b").containsMatchIn(norm)
            }?.let { kw ->
                val pretty = kw.replaceFirstChar { it.uppercase() }
                if (interests.none { it.equals(pretty, ignoreCase = true) }) {
                    interests.add(0, pretty)
                    changed = true
                }
            }

            if (changed) {
                userTwinDao.upsert(
                    current.copy(
                        stylePreference = style,
                        tonePreference = tone,
                        preferredCodeBlocks = codeBlocks,
                        interests = interests.take(18),
                        activeProjects = projects.take(12),
                        updatedAtMs = System.currentTimeMillis()
                    ).toEntity()
                )
            }
        }
    }

    /**
     * Reinforces style preference when user taps 👍 or 👎 on an agent reply.
     */
    suspend fun applyFeedbackSignal(positive: Boolean, replyContent: String) =
        withContext(resourceGovernor.ioDispatcher()) {
            MUTEX.withLock {
                val current = userTwinDao.getProfileOnce()?.toUi() ?: UserTwinProfileUi()
                val hasCode = replyContent.contains("```") || replyContent.contains("fun ")
                val isShort = replyContent.length < 360
                val isLong = replyContent.length > 900
                var updated = current
                if (positive) {
                    if (hasCode && !current.preferredCodeBlocks) {
                        updated = updated.copy(preferredCodeBlocks = true)
                    } else if (isShort && current.stylePreference == ResponseStylePref.DETALLADO) {
                        updated = updated.copy(stylePreference = ResponseStylePref.BALANCEADO)
                    } else if (isLong && current.stylePreference == ResponseStylePref.CONCISO) {
                        updated = updated.copy(stylePreference = ResponseStylePref.BALANCEADO)
                    }
                } else {
                    if (isLong && current.stylePreference != ResponseStylePref.CONCISO) {
                        updated = updated.copy(stylePreference = ResponseStylePref.CONCISO)
                    }
                }
                if (updated != current) {
                    userTwinDao.upsert(updated.copy(updatedAtMs = System.currentTimeMillis()).toEntity())
                }
            }
        }

    suspend fun snapshotJson(): String = exportJson().toString()

    suspend fun restoreFromSnapshot(snapshotJson: String) = withContext(resourceGovernor.ioDispatcher()) {
        try {
            importJson(JSONObject(snapshotJson))
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Snapshot corrupto: se conserva el perfil actual.
        }
    }

    suspend fun exportJson(): JSONObject = withContext(resourceGovernor.ioDispatcher()) {
        val p = getProfileOnce()
        JSONObject()
            .put("stylePreference", p.stylePreference.name)
            .put("tonePreference", p.tonePreference.name)
            .put("preferredLanguage", p.preferredLanguage)
            .put("interests", JSONArray(p.interests))
            .put("activeProjects", JSONArray(p.activeProjects))
            .put("preferredCodeBlocks", p.preferredCodeBlocks)
            .put("updatedAtMs", p.updatedAtMs)
    }

    suspend fun importJson(obj: JSONObject) = withContext(resourceGovernor.ioDispatcher()) {
        val interestsArr = obj.optJSONArray("interests") ?: JSONArray()
        val projectsArr = obj.optJSONArray("activeProjects") ?: JSONArray()
        val profile = UserTwinProfileUi(
            stylePreference = ResponseStylePref.fromString(obj.optString("stylePreference", "BALANCEADO")),
            tonePreference = TechnicalTonePref.fromString(obj.optString("tonePreference", "TECNICO")),
            preferredLanguage = obj.optString("preferredLanguage", "Español").ifBlank { "Español" }.take(32),
            interests = (0 until minOf(interestsArr.length(), 64))
                .mapNotNull { interestsArr.optString(it).trim().take(64).takeIf { s -> s.isNotBlank() } },
            activeProjects = (0 until minOf(projectsArr.length(), 64))
                .mapNotNull { projectsArr.optString(it).trim().take(64).takeIf { s -> s.isNotBlank() } },
            preferredCodeBlocks = obj.optBoolean("preferredCodeBlocks", false),
            updatedAtMs = System.currentTimeMillis()
        )
        saveProfile(profile)
    }

    companion object {
        private val MUTEX = Mutex()

        private fun UserTwinProfileEntity.toUi() = UserTwinProfileUi(
            stylePreference = ResponseStylePref.fromString(stylePreference),
            tonePreference = TechnicalTonePref.fromString(tonePreference),
            preferredLanguage = preferredLanguage.ifBlank { "Español" },
            interests = interestsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
            activeProjects = activeProjectsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
            preferredCodeBlocks = preferredCodeBlocks,
            updatedAtMs = updatedAtMs
        )

        private fun UserTwinProfileUi.toEntity() = UserTwinProfileEntity(
            id = 1,
            stylePreference = stylePreference.name,
            tonePreference = tonePreference.name,
            preferredLanguage = preferredLanguage,
            interestsCsv = interests.joinToString(","),
            activeProjectsCsv = activeProjects.joinToString(","),
            preferredCodeBlocks = preferredCodeBlocks,
            updatedAtMs = updatedAtMs
        )
    }
}
