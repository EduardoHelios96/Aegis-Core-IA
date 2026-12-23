package com.example.domain.knowledge

import android.content.Context
import android.util.Log
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.KnowledgeDao
import com.example.data.local.PreferencesManager
import com.example.data.model.KnowledgeCategory
import com.example.data.model.KnowledgeSourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAG = "KnowledgeSeeder"
private const val ASSET_FILE_NAME = "aegis_seed_knowledge.json"

data class SeedSyncReport(
    val seedVersion: Int,
    val insertedCount: Int,
    val updatedSeedCount: Int,
    val skippedUserOrExistingCount: Int
)

/**
 * Asynchronous, idempotent seeder that imports the pre-bundled factory knowledge base
 * from `app/src/main/assets/aegis_seed_knowledge.json` into Room v6 on Dispatchers.IO.
 *
 * Guarantee:
 * - NEVER blocks the Main Thread.
 * - NEVER deletes or overwrites user-learned articles or evolved articles (version > 1).
 * - Only refreshes unmodified SEED articles when `seedVersion` in the JSON asset increases.
 */
class KnowledgeSeeder(
    private val context: Context,
    private val knowledgeDao: KnowledgeDao,
    private val prefs: PreferencesManager
) {
    suspend fun seedFromAssetsIfNeeded(): SeedSyncReport = withContext(Dispatchers.IO) {
        val rawJson = runCatching {
            context.assets.open(ASSET_FILE_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse { err ->
            Log.e(TAG, "No se pudo leer $ASSET_FILE_NAME desde assets", err)
            return@withContext SeedSyncReport(
                seedVersion = prefs.seedKnowledgeVersion.value,
                insertedCount = 0,
                updatedSeedCount = 0,
                skippedUserOrExistingCount = 0
            )
        }

        val root = runCatching { JSONObject(rawJson) }.getOrElse { err ->
            Log.e(TAG, "JSON inválido en $ASSET_FILE_NAME", err)
            return@withContext SeedSyncReport(
                seedVersion = prefs.seedKnowledgeVersion.value,
                insertedCount = 0,
                updatedSeedCount = 0,
                skippedUserOrExistingCount = 0
            )
        }

        val assetVersion = root.optInt("seedVersion", 1)
        val installedVersion = prefs.seedKnowledgeVersion.value
        val existingList = knowledgeDao.getAllArticlesOnce()
        val existingByNormTitle = existingList.associateBy { CompressionUtil.normalizeText(it.title) }

        val articlesArr = root.optJSONArray("articles") ?: return@withContext SeedSyncReport(
            seedVersion = installedVersion,
            insertedCount = 0,
            updatedSeedCount = 0,
            skippedUserOrExistingCount = 0
        )

        val now = System.currentTimeMillis()
        val toInsert = mutableListOf<KnowledgeArticleEntity>()
        val toUpdate = mutableListOf<KnowledgeArticleEntity>()
        var skipped = 0

        for (i in 0 until articlesArr.length()) {
            val obj = articlesArr.optJSONObject(i) ?: continue
            val seedId = obj.optString("id", "seed_$i").trim()
            val title = obj.optString("title", "").trim()
            val summary = obj.optString("summary", "").trim()
            val body = obj.optString("body", "").trim()
            if (title.isBlank() || body.isBlank()) continue

            val category = KnowledgeCategory.fromString(obj.optString("category", "TECNOLOGIA"))
            val confidence = obj.optDouble("confidenceScore", 0.94).toFloat().coerceIn(0.5f, 1.0f)
            val kwArr = obj.optJSONArray("keywords")
            val keywords = if (kwArr != null) {
                (0 until kwArr.length())
                    .map { kwArr.optString(it).trim().lowercase() }
                    .filter { it.isNotBlank() }
                    .distinct()
            } else {
                emptyList()
            }

            val normTitle = CompressionUtil.normalizeText(title)
            val existing = existingByNormTitle[normTitle]

            if (existing == null) {
                val bundle = CompressionUtil.compress(body)
                toInsert.add(
                    KnowledgeArticleEntity(
                        title = title,
                        category = category.name,
                        summary = summary,
                        compressedPayloadBase64 = bundle.base64Data,
                        searchTokens = CompressionUtil.buildIndexString(title, summary, body, keywords),
                        tagsCsv = keywords.joinToString(","),
                        sourceLabel = "Seed v$assetVersion · ${category.displayName}",
                        sourceUrl = "asset://seed/$seedId",
                        originalBytes = bundle.originalBytes,
                        compressedBytes = bundle.compressedBytes,
                        compressionRatioPercent = bundle.ratioPercent,
                        createdAtMs = now - (i * 5_000L),
                        isSeed = true,
                        sourceType = KnowledgeSourceType.SEED.name,
                        confidenceScore = confidence,
                        accessCount = 0,
                        version = 1,
                        updatedAtMs = now
                    )
                )
            } else if (
                assetVersion > installedVersion &&
                existing.isSeed &&
                existing.sourceType == KnowledgeSourceType.SEED.name &&
                existing.version == 1
            ) {
                // Safe upgrade of unmodified factory seed entry when seedVersion increments
                val bundle = CompressionUtil.compress(body)
                toUpdate.add(
                    existing.copy(
                        summary = summary,
                        compressedPayloadBase64 = bundle.base64Data,
                        searchTokens = CompressionUtil.buildIndexString(title, summary, body, keywords),
                        tagsCsv = keywords.joinToString(","),
                        sourceLabel = "Seed v$assetVersion · ${category.displayName}",
                        confidenceScore = confidence,
                        originalBytes = bundle.originalBytes,
                        compressedBytes = bundle.compressedBytes,
                        compressionRatioPercent = bundle.ratioPercent,
                        updatedAtMs = now
                    )
                )
            } else {
                // Preserve user-learned, URL, or evolved (version > 1) articles untouched!
                skipped++
            }
        }

        if (toInsert.isNotEmpty()) {
            knowledgeDao.insertAll(toInsert)
        }
        toUpdate.forEach { knowledgeDao.update(it) }
        if (assetVersion > installedVersion) {
            prefs.setSeedKnowledgeVersion(assetVersion)
        }

        Log.d(
            TAG,
            "Seed sync v$assetVersion completado: +${toInsert.size} nuevas, ${toUpdate.size} actualizadas, $skipped preservadas."
        )
        SeedSyncReport(
            seedVersion = maxOf(assetVersion, installedVersion),
            insertedCount = toInsert.size,
            updatedSeedCount = toUpdate.size,
            skippedUserOrExistingCount = skipped
        )
    }
}
