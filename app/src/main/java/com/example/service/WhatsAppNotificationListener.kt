package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.local.AegisDatabase
import com.example.data.local.WhatsAppMessageEntity
import com.example.data.model.ConnectorType
import com.example.data.model.PermissionMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Calendar

/**
 * Real local-only WhatsApp / WhatsApp Business Notification Listener.
 * Captures incoming message notifications strictly on-device into Room (`whatsapp_messages`).
 * Never transmits notification contents to external servers automatically.
 *
 * Capture is fail-closed: nothing is stored while Air-Gap mode is active or
 * while the WhatsApp connector is disconnected / has no read permission,
 * even if the system notification access is still granted. Revoking the
 * system access itself is only possible in Android Settings.
 */
class WhatsAppNotificationListener : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastPruneMs: Long = 0L

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // Nunca lanza: este callback lo invoca el sistema y una excepción
        // aquí (extras raros, Bundle corrupto, etc.) tumbaría la app.
        // Etiqueta explícita para no confundir estos retornos con los del
        // runCatching interno de la corrutina de inserción.
        runCatching posted@{
            val statusBar = sbn ?: return@posted
            val pkg = statusBar.packageName ?: return@posted
            if (pkg !in SUPPORTED_PACKAGES) return@posted

            // Air-Gap: do not even parse notification contents.
            if (isAirGapped()) return@posted

            val notification = statusBar.notification ?: return@posted
            if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return@posted

            val extras = notification.extras ?: return@posted
            val parsed = extractMessageFromExtras(extras) ?: return@posted

            val timestamp = statusBar.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
            val dedupKey = buildDedupKey(
                packageName = pkg,
                chatTitle = parsed.chatTitle,
                sender = parsed.sender,
                body = parsed.body,
                timestampMs = timestamp
            )

            val entity = WhatsAppMessageEntity(
                sender = parsed.sender.take(120),
                chatTitle = parsed.chatTitle.take(140),
                body = parsed.body.take(1200),
                packageName = pkg,
                timestampMs = timestamp,
                dedupKey = dedupKey
            )

            serviceScope.launch {
                runCatching {
                    // Re-check at insert time: the user may have enabled Air-Gap or
                    // disconnected WhatsApp between posting and this coroutine.
                    if (isAirGapped()) return@runCatching
                    val db = AegisDatabase.getInstance(applicationContext)
                    val config = db.connectorDao().getByKey(ConnectorType.WHATSAPP.name)
                    val captureAllowed = config != null &&
                        config.isConnected &&
                        PermissionMode.fromString(config.permissionMode).allowsRead()
                    if (!captureAllowed) return@runCatching

                    val dao = db.whatsAppMessageDao()
                    dao.insertIgnore(entity)
                    val now = System.currentTimeMillis()
                    if (now - lastPruneMs >= PRUNE_INTERVAL_MS) {
                        lastPruneMs = now
                        dao.pruneOlderThan(now - RETENTION_MS)
                    }
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // Poda de caducados aunque no llegue ningún mensaje nuevo: sin esto,
        // los mensajes viejos podían quedarse más de la retención si WhatsApp
        // dejaba de notificar. Solo borra; no captura nada.
        serviceScope.launch {
            runCatching {
                AegisDatabase.getInstance(applicationContext)
                    .whatsAppMessageDao()
                    .pruneOlderThan(System.currentTimeMillis() - RETENTION_MS)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun isAirGapped(): Boolean =
        runCatching {
            applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AIR_GAPPED, false)
        }.getOrDefault(true) // fail closed if prefs cannot be read

    private data class ParsedWhatsAppMessage(
        val sender: String,
        val chatTitle: String,
        val body: String
    )

    private fun extractMessageFromExtras(extras: Bundle): ParsedWhatsAppMessage? {
        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val plainText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

        // Prefer the latest entry from MessagingStyle bundles when available
        val messagesArray = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
                ?.mapNotNull { it as? Bundle }
                ?.toTypedArray()
        }

        if (!messagesArray.isNullOrEmpty()) {
            val latest = messagesArray.lastOrNull()
            val msgText = latest?.getCharSequence("text")?.toString()?.trim().orEmpty()
            val msgSender = latest?.getCharSequence("sender")?.toString()?.trim().orEmpty()
            if (isUsefulBody(msgText)) {
                val chat = convTitle.ifBlank { rawTitle }.ifBlank { "WhatsApp" }
                val sender = msgSender.ifBlank { rawTitle }.ifBlank { chat }
                return ParsedWhatsAppMessage(sender = sender.take(120), chatTitle = chat.take(140), body = msgText.take(1200))
            }
        }

        var body = bigText.ifBlank { plainText }
        if (!isUsefulBody(body)) {
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { line -> isUsefulBody(line) } }
                .orEmpty()
            body = lines.lastOrNull().orEmpty()
        }
        if (!isUsefulBody(body)) return null

        val chat = convTitle.ifBlank { rawTitle }.ifBlank { "WhatsApp" }
        val sender = rawTitle.ifBlank { chat }
        return ParsedWhatsAppMessage(sender = sender.take(120), chatTitle = chat.take(140), body = body.take(1200))
    }

    companion object {
        val SUPPORTED_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

        // Must match PreferencesManager (its constants are private there).
        private const val PREFS_NAME = "aegis_core_prefs"
        private const val KEY_AIR_GAPPED = "air_gapped_mode"
        private const val RETENTION_MS = 7L * 24L * 60L * 60L * 1000L
        private const val PRUNE_INTERVAL_MS = 60L * 60L * 1000L

        private val ignoredSummaryRegex = Regex(
            "(?i)^(\\d+\\s+(new\\s+)?messages?|\\d+\\s+mensajes?(\\s+nuevos?)?|" +
                "checking for new messages.*|buscando nuevos mensajes.*|" +
                "whatsapp web.*|llamada\\s+.*|incoming\\s+(voice|video)\\s+call.*|" +
                "ongoing\\s+(voice|video)\\s+call.*|backup\\s+in\\s+progress.*|" +
                "copia\\s+de\\s+seguridad.*|mensaje\\s+eliminado|this\\s+message\\s+was\\s+deleted)$"
        )

        fun isUsefulBody(body: String): Boolean {
            val clean = body.trim()
            if (clean.length < 2) return false
            return !ignoredSummaryRegex.matches(clean)
        }

        fun buildDedupKey(
            packageName: String,
            chatTitle: String,
            sender: String,
            body: String,
            timestampMs: Long
        ): String {
            // Bucket into 15-second windows to deduplicate Android notification re-posts cleanly
            val bucket = timestampMs / 15_000L
            val raw = "$packageName|${chatTitle.lowercase().trim()}|${sender.lowercase().trim()}|${body.lowercase().trim()}|$bucket"
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }.take(32)
        }

        fun startOfTodayMs(): Long {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }

        fun isEnabled(context: Context): Boolean = runCatching {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = ComponentName(context, WhatsAppNotificationListener::class.java)
            return flat.split(':').any { entry ->
                val parsed = ComponentName.unflattenFromString(entry)
                parsed != null &&
                    parsed.packageName == target.packageName &&
                    parsed.className == target.className
            }
        }.getOrDefault(false)

        fun openSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
                .onFailure {
                    // Algunos fabricantes no exponen esa pantalla: Ajustes general.
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
        }
    }
}
