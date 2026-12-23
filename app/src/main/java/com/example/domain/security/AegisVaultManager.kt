package com.example.domain.security

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.data.local.AegisDatabase
import com.example.data.local.EvolutionStateEntity
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.KnowledgeSynapseEntity
import com.example.data.local.UserTwinProfileEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class VaultExportSummary(
    val articleCount: Int,
    val synapseCount: Int,
    val byteSize: Int,
    val encryptedWithPassword: Boolean
)

data class VaultImportSummary(
    val articlesRestored: Int,
    val synapsesRestored: Int,
    val userTwinRestored: Boolean,
    val evolutionRestored: Boolean
)

/**
 * Bóveda cifrada (EncryptedSharedPreferences + Android Keystore AES-256-GCM)
 * y motor de exportación/importación portátil `.aegis` (GZIP + AES-256-GCM).
 *
 * Modos de cifrado `.aegis`:
 * - Con contraseña: clave derivada con PBKDF2WithHmacSHA256 (120,000 iteraciones, sal aleatoria).
 *   100% portátil entre dispositivos.
 * - Sin contraseña: clave AES-256-GCM almacenada en Android Keystore (solo restaurable
 *   en el mismo dispositivo con el keystore intacto).
 */
class AegisVaultManager(context: Context) {

    // Nunca retener la Activity que crea el gestor.
    private val context: Context = context.applicationContext

    // Sin fallback en claro: si EncryptedSharedPreferences/Keystore falla,
    // la bóveda queda indisponible en vez de guardar secretos sin cifrar en
    // SharedPreferences normales (antes ocurría en silencio en producción).
    private val encryptedPrefs: SharedPreferences? by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(context.applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context.applicationContext,
                VAULT_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrNull()
    }

    fun putSecret(key: String, value: String) {
        require(key.isNotBlank() && key.length <= 120) { "Clave de bóveda no válida." }
        require(value.length <= 100_000) { "Secreto demasiado grande para la bóveda." }
        val prefs = encryptedPrefs
            ?: throw IllegalStateException(
                "Bóveda cifrada no disponible en este dispositivo; no se guardó el secreto sin cifrar."
            )
        prefs.edit().putString(key, value).apply()
    }

    fun getSecret(key: String): String? =
        runCatching { encryptedPrefs?.getString(key, null) }.getOrNull()

    fun removeSecret(key: String) {
        runCatching { encryptedPrefs?.edit()?.remove(key)?.apply() }
    }

    fun hasKeystoreBackedPrefs(): Boolean = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        ks.containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS) || ks.containsAlias(BACKUP_KEY_ALIAS)
    }.getOrDefault(false)

    suspend fun exportBrainToUri(
        uri: Uri,
        password: String?
    ): Result<VaultExportSummary> = withContext(Dispatchers.IO) {
        try {
            Result.success(exportBrainBlocking(uri, password))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun exportBrainBlocking(
        uri: Uri,
        password: String?
    ): VaultExportSummary {
        return run {
            val db = AegisDatabase.getInstance(context)
            val articles = db.knowledgeDao().getAllIncludingArchivedOnce()
            val synapses = db.synapseDao().getAllOnce()
            val twin = db.userTwinDao().getProfileOnce()
            val evo = db.evolutionDao().getStateOnce()

            val payload = JSONObject().apply {
                put("format", "aegis_vault_v1")
                put("exportedAtMs", System.currentTimeMillis())
                put("articles", JSONArray().apply {
                    articles.forEach { art ->
                        put(JSONObject().apply {
                            put("id", art.id)
                            put("title", art.title)
                            put("category", art.category)
                            put("summary", art.summary)
                            put("compressedPayloadBase64", art.compressedPayloadBase64)
                            put("searchTokens", art.searchTokens)
                            put("tagsCsv", art.tagsCsv)
                            put("sourceLabel", art.sourceLabel)
                            put("sourceUrl", art.sourceUrl)
                            put("originalBytes", art.originalBytes)
                            put("compressedBytes", art.compressedBytes)
                            put("compressionRatioPercent", art.compressionRatioPercent)
                            put("createdAtMs", art.createdAtMs)
                            put("isSeed", art.isSeed)
                            put("sourceType", art.sourceType)
                            put("confidenceScore", art.confidenceScore.toDouble())
                            put("accessCount", art.accessCount)
                            put("version", art.version)
                            put("updatedAtMs", art.updatedAtMs)
                            put("mergedIntoId", art.mergedIntoId)
                            put("reviewed", art.reviewed)
                        })
                    }
                })
                put("synapses", JSONArray().apply {
                    synapses.forEach { syn ->
                        put(JSONObject().apply {
                            put("id", syn.id)
                            put("sourceArticleId", syn.sourceArticleId)
                            put("targetArticleId", syn.targetArticleId)
                            put("strength", syn.strength.toDouble())
                            put("reasonLabel", syn.reasonLabel)
                            put("updatedAtMs", syn.updatedAtMs)
                        })
                    }
                })
                if (twin != null) {
                    put("userTwin", JSONObject().apply {
                        put("id", twin.id)
                        put("stylePreference", twin.stylePreference)
                        put("tonePreference", twin.tonePreference)
                        put("preferredLanguage", twin.preferredLanguage)
                        put("interestsCsv", twin.interestsCsv)
                        put("activeProjectsCsv", twin.activeProjectsCsv)
                        put("preferredCodeBlocks", twin.preferredCodeBlocks)
                        put("updatedAtMs", twin.updatedAtMs)
                    })
                }
                if (evo != null) {
                    put("evolution", JSONObject().apply {
                        put("id", evo.id)
                        put("xpTotal", evo.xpTotal)
                        put("level", evo.level)
                        put("stageName", evo.stageName)
                        put("knowledgeCreated", evo.knowledgeCreated)
                        put("knowledgeMerged", evo.knowledgeMerged)
                        put("offlineHits", evo.offlineHits)
                        put("onlineAssists", evo.onlineAssists)
                        put("positiveFeedbackCount", evo.positiveFeedbackCount)
                        put("negativeFeedbackCount", evo.negativeFeedbackCount)
                        put("reflectionsCompleted", evo.reflectionsCompleted)
                        put("evolutionLogJson", evo.evolutionLogJson)
                        put("updatedAtMs", evo.updatedAtMs)
                    })
                }
            }

            val cleanPass = password?.takeIf { it.isNotEmpty() }
            if (cleanPass != null && cleanPass.length < 8) {
                throw IllegalArgumentException(
                    "La contraseña del respaldo es demasiado corta (mínimo 8 caracteres) o déjala vacía para cifrar solo en este teléfono."
                )
            }
            val encryptedBytes = if (cleanPass != null) {
                encryptWithPassword(payload.toString().toByteArray(Charsets.UTF_8), cleanPass)
            } else {
                encryptWithKeystore(payload.toString().toByteArray(Charsets.UTF_8))
            }

            // "wt": truncar si se sobrescribe un respaldo anterior más
            // largo; sin truncar quedaban bytes viejos al final.
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(encryptedBytes)
                out.flush()
            } ?: throw IllegalStateException("No se pudo abrir el destino para guardar el respaldo .aegis.")

            VaultExportSummary(
                articleCount = articles.size,
                synapseCount = synapses.size,
                byteSize = encryptedBytes.size,
                encryptedWithPassword = cleanPass != null
            )
        }
    }

    suspend fun importBrainFromUri(
        uri: Uri,
        password: String?
    ): Result<VaultImportSummary> = withContext(Dispatchers.IO) {
        try {
            Result.success(importBrainBlocking(uri, password))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun importBrainBlocking(
        uri: Uri,
        password: String?
    ): VaultImportSummary {
        return run {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { input ->
                readCappedBytes(input, MAX_BACKUP_FILE_BYTES)
            } ?: throw IllegalStateException("No se pudo leer el archivo .aegis seleccionado.")

            val plainBytes = decryptBackupBytes(rawBytes, password?.takeIf { it.isNotEmpty() })
            val root = JSONObject(String(plainBytes, Charsets.UTF_8))
            if (root.optString("format") != "aegis_vault_v1") {
                throw IllegalArgumentException("Formato de bóveda .aegis no reconocido.")
            }

            val db = AegisDatabase.getInstance(context)
            val articlesArr = root.optJSONArray("articles") ?: JSONArray()
            if (articlesArr.length() > MAX_IMPORT_ARTICLES) {
                throw IllegalArgumentException("El respaldo contiene demasiadas fichas.")
            }
            val restoredArticles = mutableListOf<KnowledgeArticleEntity>()
            val seenArticleIds = mutableSetOf<Long>()
            for (i in 0 until articlesArr.length()) {
                val obj = articlesArr.optJSONObject(i) ?: continue
                val articleId = obj.optLong("id", 0L)
                // Ids duplicados se sobrescribirían entre sí e inflarían el conteo.
                if (articleId > 0L && !seenArticleIds.add(articleId)) continue
                restoredArticles.add(
                    KnowledgeArticleEntity(
                        id = articleId.coerceAtLeast(0L),
                        title = obj.optString("title").take(300),
                        category = obj.optString("category", "TECNOLOGIA").take(60),
                        summary = obj.optString("summary").take(4_000),
                        compressedPayloadBase64 = obj.optString("compressedPayloadBase64").take(2_000_000),
                        searchTokens = obj.optString("searchTokens").take(4_000),
                        tagsCsv = obj.optString("tagsCsv").take(1_000),
                        sourceLabel = obj.optString("sourceLabel", "Respaldo .aegis").take(200),
                        sourceUrl = obj.optString("sourceUrl").take(2_000),
                        originalBytes = obj.optInt("originalBytes", 0).coerceAtLeast(0),
                        compressedBytes = obj.optInt("compressedBytes", 0).coerceAtLeast(0),
                        compressionRatioPercent = obj.optInt("compressionRatioPercent", 0).coerceIn(0, 100),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        isSeed = obj.optBoolean("isSeed", false),
                        sourceType = obj.optString("sourceType", "USER_NOTE").take(60),
                        confidenceScore = obj.optDouble("confidenceScore", 0.85)
                            .takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f) ?: 0.85f,
                        accessCount = obj.optInt("accessCount", 0).coerceAtLeast(0),
                        version = obj.optInt("version", 1).coerceAtLeast(1),
                        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
                        mergedIntoId = obj.optLong("mergedIntoId", 0L).coerceAtLeast(0L),
                        reviewed = obj.optBoolean("reviewed", false)
                    )
                )
            }
            if (restoredArticles.isNotEmpty()) {
                db.knowledgeDao().insertAll(restoredArticles)
            }

            val synArr = root.optJSONArray("synapses") ?: JSONArray()
            if (synArr.length() > MAX_IMPORT_SYNAPSES) {
                throw IllegalArgumentException("El respaldo contiene demasiadas sinapsis.")
            }
            val restoredSynapses = mutableListOf<KnowledgeSynapseEntity>()
            for (i in 0 until synArr.length()) {
                val obj = synArr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                restoredSynapses.add(
                    KnowledgeSynapseEntity(
                        id = id.take(120),
                        sourceArticleId = obj.optLong("sourceArticleId"),
                        targetArticleId = obj.optLong("targetArticleId"),
                        strength = obj.optDouble("strength", 0.5)
                            .takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f) ?: 0.5f,
                        reasonLabel = obj.optString("reasonLabel").take(300),
                        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis())
                    )
                )
            }
            if (restoredSynapses.isNotEmpty()) {
                db.synapseDao().upsertAll(restoredSynapses)
            }

            val twinObj = root.optJSONObject("userTwin")
            val twinRestored = if (twinObj != null) {
                db.userTwinDao().upsert(
                    UserTwinProfileEntity(
                        id = 1,
                        stylePreference = twinObj.optString("stylePreference", "BALANCEADO").take(80),
                        tonePreference = twinObj.optString("tonePreference", "TECNICO").take(80),
                        preferredLanguage = twinObj.optString("preferredLanguage", "Español").take(80),
                        interestsCsv = twinObj.optString("interestsCsv").take(2_000),
                        activeProjectsCsv = twinObj.optString("activeProjectsCsv").take(2_000),
                        preferredCodeBlocks = twinObj.optBoolean("preferredCodeBlocks", false),
                        updatedAtMs = twinObj.optLong("updatedAtMs", System.currentTimeMillis())
                    )
                )
                true
            } else false

            val evoObj = root.optJSONObject("evolution")
            val evoRestored = if (evoObj != null) {
                db.evolutionDao().upsert(
                    EvolutionStateEntity(
                        id = 1,
                        xpTotal = evoObj.optInt("xpTotal", 0).coerceAtLeast(0),
                        level = evoObj.optInt("level", 1).coerceAtLeast(1),
                        stageName = evoObj.optString("stageName", "Iniciado").take(120),
                        knowledgeCreated = evoObj.optInt("knowledgeCreated", 0).coerceAtLeast(0),
                        knowledgeMerged = evoObj.optInt("knowledgeMerged", 0).coerceAtLeast(0),
                        offlineHits = evoObj.optInt("offlineHits", 0).coerceAtLeast(0),
                        onlineAssists = evoObj.optInt("onlineAssists", 0).coerceAtLeast(0),
                        positiveFeedbackCount = evoObj.optInt("positiveFeedbackCount", 0).coerceAtLeast(0),
                        negativeFeedbackCount = evoObj.optInt("negativeFeedbackCount", 0).coerceAtLeast(0),
                        reflectionsCompleted = evoObj.optInt("reflectionsCompleted", 0).coerceAtLeast(0),
                        evolutionLogJson = evoObj.optString("evolutionLogJson", "[]").take(200_000),
                        updatedAtMs = evoObj.optLong("updatedAtMs", System.currentTimeMillis())
                    )
                )
                true
            } else false

            VaultImportSummary(
                articlesRestored = restoredArticles.size,
                synapsesRestored = restoredSynapses.size,
                userTwinRestored = twinRestored,
                evolutionRestored = evoRestored
            )
        }
    }

    private fun encryptWithKeystore(plainUtf8: ByteArray): ByteArray {
        val compressed = gzipCompress(plainUtf8)
        val secretKey = getOrCreateKeystoreAesKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val cipherText = cipher.doFinal(compressed)

        return ByteBuffer.allocate(MAGIC_BYTES.size + 1 + 1 + iv.size + cipherText.size)
            .put(MAGIC_BYTES)
            .put(MODE_KEYSTORE)
            .put(iv.size.toByte())
            .put(iv)
            .put(cipherText)
            .array()
    }

    private fun decryptBackupBytes(rawBytes: ByteArray, password: String?): ByteArray {
        if (rawBytes.size < MAGIC_BYTES.size + 2) {
            throw IllegalArgumentException("El archivo .aegis está incompleto o dañado.")
        }
        val header = rawBytes.copyOfRange(0, MAGIC_BYTES.size)
        if (!header.contentEquals(MAGIC_BYTES)) {
            throw IllegalArgumentException("Cabecera .aegis inválida.")
        }
        val mode = rawBytes[MAGIC_BYTES.size]
        return when (mode) {
            MODE_PASSWORD -> {
                if (password.isNullOrEmpty()) {
                    throw IllegalArgumentException("Este respaldo requiere contraseña para descifrarse.")
                }
                decryptWithPassword(rawBytes, password)
            }
            MODE_KEYSTORE -> {
                var offset = MAGIC_BYTES.size + 1
                val ivLen = rawBytes[offset].toInt() and 0xFF
                offset += 1
                if (ivLen !in 12..16 || rawBytes.size < offset + ivLen + 16) {
                    throw IllegalArgumentException("Bloque cifrado incompleto.")
                }
                val iv = rawBytes.copyOfRange(offset, offset + ivLen)
                offset += ivLen
                val cipherText = rawBytes.copyOfRange(offset, rawBytes.size)
                val key = getOrCreateKeystoreAesKey()
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                val compressed = cipher.doFinal(cipherText)
                gzipDecompressCapped(compressed, MAX_DECOMPRESSED_BYTES)
            }
            else -> throw IllegalArgumentException("Versión de cifrado .aegis no soportada.")
        }
    }

    private fun getOrCreateKeystoreAesKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(BACKUP_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            BACKUP_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    companion object {
        private const val VAULT_PREFS_NAME = "aegis_encrypted_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val BACKUP_KEY_ALIAS = "aegis_core_backup_aes256"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val PBKDF2_ITERATIONS = 120_000
        private const val KEY_LENGTH_BITS = 256
        private const val SALT_BYTES = 16
        private const val IV_BYTES = 12
        private const val MAX_BACKUP_FILE_BYTES = 16 * 1024 * 1024
        private const val MAX_DECOMPRESSED_BYTES = 32 * 1024 * 1024
        private const val MAX_IMPORT_ARTICLES = 20_000
        private const val MAX_IMPORT_SYNAPSES = 50_000

        private val MAGIC_BYTES = "AEGISBKP1".toByteArray(Charsets.US_ASCII)
        private const val MODE_PASSWORD: Byte = 0x01
        private const val MODE_KEYSTORE: Byte = 0x02

        /**
         * Cifra un payload JSON con GZIP + PBKDF2WithHmacSHA256 + AES-256-GCM (portátil y verificable en JVM).
         */
        fun encryptWithPassword(plainUtf8: ByteArray, password: String): ByteArray {
            val compressed = gzipCompress(plainUtf8)
            val random = SecureRandom()
            val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
            val key = deriveAesKey(password, salt)

            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val cipherText = cipher.doFinal(compressed)

            return ByteBuffer.allocate(MAGIC_BYTES.size + 1 + 1 + salt.size + 1 + iv.size + cipherText.size)
                .put(MAGIC_BYTES)
                .put(MODE_PASSWORD)
                .put(salt.size.toByte())
                .put(salt)
                .put(iv.size.toByte())
                .put(iv)
                .put(cipherText)
                .array()
        }

        /**
         * Descifra un respaldo `.aegis` protegido con contraseña y descomprime de forma segura.
         */
        fun decryptWithPassword(rawBytes: ByteArray, password: String): ByteArray {
            if (rawBytes.size < MAGIC_BYTES.size + 4) {
                throw IllegalArgumentException("Respaldo .aegis inválido.")
            }
            val header = rawBytes.copyOfRange(0, MAGIC_BYTES.size)
            if (!header.contentEquals(MAGIC_BYTES) || rawBytes[MAGIC_BYTES.size] != MODE_PASSWORD) {
                throw IllegalArgumentException("El respaldo no corresponde al modo con contraseña.")
            }
            var offset = MAGIC_BYTES.size + 1
            val saltLen = rawBytes[offset].toInt() and 0xFF
            offset += 1
            if (saltLen !in 8..64 || rawBytes.size < offset + saltLen + 1) {
                throw IllegalArgumentException("Cabecera .aegis inválida (sal).")
            }
            val salt = rawBytes.copyOfRange(offset, offset + saltLen)
            offset += saltLen
            val ivLen = rawBytes[offset].toInt() and 0xFF
            offset += 1
            if (ivLen !in 12..16 || rawBytes.size < offset + ivLen + 16) {
                throw IllegalArgumentException("Cabecera .aegis inválida (IV).")
            }
            val iv = rawBytes.copyOfRange(offset, offset + ivLen)
            offset += ivLen
            val cipherText = rawBytes.copyOfRange(offset, rawBytes.size)

            val key = deriveAesKey(password, salt)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val compressed = cipher.doFinal(cipherText)
            return gzipDecompressCapped(compressed, MAX_DECOMPRESSED_BYTES)
        }

        private fun deriveAesKey(password: String, salt: ByteArray): SecretKey {
            val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            val keyBytes = factory.generateSecret(spec).encoded
            spec.clearPassword()
            // SecretKeySpec copia los bytes; limpiar el array intermedio.
            return SecretKeySpec(keyBytes, "AES").also { keyBytes.fill(0) }
        }

        private fun gzipCompress(input: ByteArray): ByteArray {
            val bos = ByteArrayOutputStream()
            GZIPOutputStream(bos).use { it.write(input) }
            return bos.toByteArray()
        }

        private fun gzipDecompressCapped(compressed: ByteArray, maxBytes: Int): ByteArray {
            val bos = ByteArrayOutputStream()
            GZIPInputStream(ByteArrayInputStream(compressed)).use { gzis ->
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = gzis.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IllegalStateException("El respaldo descomprimido supera el límite seguro de tamaño.")
                    }
                    bos.write(buf, 0, read)
                }
            }
            return bos.toByteArray()
        }

        private fun readCappedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
            val bos = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalStateException("El archivo .aegis supera el tamaño máximo permitido (16 MB).")
                }
                bos.write(buf, 0, read)
            }
            return bos.toByteArray()
        }
    }
}
