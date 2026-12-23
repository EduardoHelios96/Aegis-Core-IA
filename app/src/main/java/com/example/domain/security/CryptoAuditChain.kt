package com.example.domain.security

import com.example.data.local.CryptoAuditDao
import com.example.data.local.CryptoAuditEntryEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

data class CryptoChainVerification(
    val isValid: Boolean,
    val totalEntries: Int,
    val brokenAtSequence: Long? = null,
    val tipHash: String,
    val summary: String
)

/**
 * Deterministic SHA-256 hash-chained Governance & Cryptographic Audit Ledger.
 * Every critical decision, permission toggle, evolution approval, or security block
 * links cryptographically to the previous block (`prevHash -> entryHash`).
 */
class CryptoAuditChain(
    private val cryptoAuditDao: CryptoAuditDao
) {
    // Mutex compartido entre instancias: hay varias CryptoAuditChain en el
    // proceso (repositorio, pantalla de conectores) y un mutex por instancia
    // permitía dos append concurrentes con la misma sequenceIndex (índice
    // único en Room -> excepción y hueco en la cadena).

    suspend fun append(
        timestampMs: Long,
        service: String,
        operation: String,
        decision: String,
        reason: String,
        detail: String,
        ruleDigest: String = DEFAULT_GOVERNANCE_DIGEST
    ): CryptoAuditEntryEntity = APPEND_MUTEX.withLock {
        val latest = cryptoAuditDao.getLatestOnce()
        val nextSeq = (latest?.sequenceIndex ?: 0L) + 1L
        val prevHash = latest?.entryHash ?: GENESIS_HASH
        // Sin '|' ni controles: el hash canónico une campos con '|' y un
        // campo con separadores podría imitar otra entrada distinta.
        fun cleanField(value: String, max: Int): String =
            value.replace('|', '/').filter { it.code >= 32 }.take(max)
        val safeDetail = cleanField(detail, 280)
        val safeService = cleanField(service, 80)
        val safeReason = cleanField(reason, 160)
        val safeOperation = cleanField(operation, 60)
        val safeDecision = cleanField(decision, 60)
        val safeDigest = cleanField(ruleDigest, 128)
        val safeTimestamp = timestampMs.coerceAtLeast(0L)
        val entryHash = computeEntryHash(
            sequenceIndex = nextSeq,
            timestampMs = safeTimestamp,
            service = safeService,
            operation = safeOperation,
            decision = safeDecision,
            reason = safeReason,
            detail = safeDetail,
            ruleDigest = safeDigest,
            prevHash = prevHash
        )
        val entity = CryptoAuditEntryEntity(
            sequenceIndex = nextSeq,
            timestampMs = safeTimestamp,
            service = safeService,
            operation = safeOperation,
            decision = safeDecision,
            reason = safeReason,
            detail = safeDetail,
            ruleDigest = safeDigest,
            prevHash = prevHash,
            entryHash = entryHash
        )
        val insertedId = cryptoAuditDao.insert(entity)
        entity.copy(id = insertedId)
    }

    suspend fun verifyAll(): CryptoChainVerification {
        val entries = cryptoAuditDao.getAllAscOnce()
        return verifyChain(entries)
    }

    companion object {
        private val APPEND_MUTEX = Mutex()

        val GENESIS_HASH: String = "0".repeat(64)
        val DEFAULT_GOVERNANCE_DIGEST: String = sha256Hex("AEGIS_CONSTITUTION_V1|HITL_REQUIRED|AIR_GAP_ENFORCED")

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun computeEntryHash(
            sequenceIndex: Long,
            timestampMs: Long,
            service: String,
            operation: String,
            decision: String,
            reason: String,
            detail: String,
            ruleDigest: String,
            prevHash: String
        ): String {
            val canonical = listOf(
                sequenceIndex.toString(),
                timestampMs.toString(),
                service,
                operation,
                decision,
                reason,
                detail,
                ruleDigest,
                prevHash
            ).joinToString("|")
            return sha256Hex(canonical)
        }

        fun verifyChain(entriesAsc: List<CryptoAuditEntryEntity>): CryptoChainVerification {
            if (entriesAsc.isEmpty()) {
                return CryptoChainVerification(
                    isValid = true,
                    totalEntries = 0,
                    tipHash = GENESIS_HASH,
                    summary = "Cadena génesis vacía e intacta."
                )
            }

            var expectedPrev = GENESIS_HASH
            var expectedSeq = 1L
            for (entry in entriesAsc) {
                if (entry.sequenceIndex != expectedSeq) {
                    return CryptoChainVerification(
                        isValid = false,
                        totalEntries = entriesAsc.size,
                        brokenAtSequence = entry.sequenceIndex,
                        tipHash = entry.entryHash,
                        summary = "Secuencia rota en bloque #${entry.sequenceIndex} (esperado #$expectedSeq)."
                    )
                }
                if (entry.prevHash != expectedPrev) {
                    return CryptoChainVerification(
                        isValid = false,
                        totalEntries = entriesAsc.size,
                        brokenAtSequence = entry.sequenceIndex,
                        tipHash = entry.entryHash,
                        summary = "Enlace prevHash alterado en bloque #${entry.sequenceIndex}."
                    )
                }
                val recomputed = computeEntryHash(
                    sequenceIndex = entry.sequenceIndex,
                    timestampMs = entry.timestampMs,
                    service = entry.service,
                    operation = entry.operation,
                    decision = entry.decision,
                    reason = entry.reason,
                    detail = entry.detail,
                    ruleDigest = entry.ruleDigest,
                    prevHash = entry.prevHash
                )
                if (entry.entryHash != recomputed) {
                    return CryptoChainVerification(
                        isValid = false,
                        totalEntries = entriesAsc.size,
                        brokenAtSequence = entry.sequenceIndex,
                        tipHash = entry.entryHash,
                        summary = "Firma SHA-256 inválida en bloque #${entry.sequenceIndex}."
                    )
                }
                expectedPrev = entry.entryHash
                expectedSeq++
            }

            return CryptoChainVerification(
                isValid = true,
                totalEntries = entriesAsc.size,
                tipHash = expectedPrev,
                summary = "Integridad verificada: ${entriesAsc.size} bloque(s) sellados con SHA-256."
            )
        }
    }
}
