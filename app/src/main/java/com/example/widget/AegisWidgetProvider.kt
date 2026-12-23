package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.util.Log
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R

private const val TAG = "AegisWidgetProvider"

data class WidgetSnapshot(
    val level: Int = 1,
    val stageName: String = "Núcleo Inicial",
    val engineLabel: String = "AUTO",
    val isAirGap: Boolean = false
)

/**
 * Synchronous SharedPreferences cache so AppWidget updates render instantaneously with zero ANR risk.
 */
object WidgetStateCache {
    private const val PREFS = "aegis_widget_cache"
    private const val KEY_LEVEL = "level"
    private const val KEY_STAGE = "stage_name"
    private const val KEY_ENGINE = "engine_label"
    private const val KEY_AIR_GAP = "is_air_gap"

    fun read(context: Context): WidgetSnapshot {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetSnapshot(
            level = prefs.getInt(KEY_LEVEL, 1).coerceAtLeast(1),
            stageName = prefs.getString(KEY_STAGE, "Núcleo Inicial") ?: "Núcleo Inicial",
            engineLabel = prefs.getString(KEY_ENGINE, "AUTO") ?: "AUTO",
            isAirGap = prefs.getBoolean(KEY_AIR_GAP, false)
        )
    }

    fun writeEvolution(context: Context, level: Int, stageName: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_LEVEL, level.coerceAtLeast(1))
            .putString(KEY_STAGE, stageName.ifBlank { "Núcleo Inicial" }.take(60))
            .apply()
    }

    fun writeMode(context: Context, engineLabel: String, isAirGap: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENGINE, engineLabel.ifBlank { if (isAirGap) "SIN RED" else "AUTO" }.take(24))
            .putBoolean(KEY_AIR_GAP, isAirGap)
            .apply()
    }
}

/**
 * Home screen HUD widget displaying Aegis Core evolution level/stage and active engine mode,
 * with 3 PendingIntent (FLAG_IMMUTABLE) quick action buttons: Escribir, Modo Live, Evolucionar.
 *
 * Anti-crash: ningún fallo del widget (AppWidgetManager, RemoteViews o
 * SharedPreferences) debe propagarse a la app; se registra y se sigue.
 */
class AegisWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        runCatching {
            for (appWidgetId in appWidgetIds) {
                updateSingleWidget(context, appWidgetManager, appWidgetId)
            }
        }.onFailure { e ->
            Log.e(TAG, "Error actualizando el widget", e)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            refreshAll(context)
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.example.action.REFRESH_AEGIS_WIDGET"

        fun syncEvolutionAndRefresh(context: Context, level: Int, stageName: String) {
            WidgetStateCache.writeEvolution(context, level, stageName)
            refreshAll(context)
        }

        fun syncModeAndRefresh(context: Context, engineLabel: String, isAirGap: Boolean) {
            WidgetStateCache.writeMode(context, engineLabel, isAirGap)
            refreshAll(context)
        }

        fun refreshAll(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                val manager = AppWidgetManager.getInstance(appCtx) ?: return@runCatching
                val ids = manager.getAppWidgetIds(ComponentName(appCtx, AegisWidgetProvider::class.java))
                if (ids.isEmpty()) return@runCatching
                for (id in ids) {
                    updateSingleWidget(appCtx, manager, id)
                }
            }.onFailure { e ->
                Log.e(TAG, "Error refrescando el widget", e)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            runCatching {
                val snap = WidgetStateCache.read(context)
                val views = RemoteViews(context.packageName, R.layout.aegis_widget)

                views.setTextViewText(R.id.widget_title, "AEGIS CORE")
                views.setTextViewText(R.id.widget_stage, "Nv.${snap.level} · ${snap.stageName.take(40)}")

                val badgeText = if (snap.isAirGap) "SIN RED" else snap.engineLabel.uppercase().take(16)
                views.setTextViewText(R.id.widget_mode_badge, badgeText)
                views.setTextColor(
                    R.id.widget_mode_badge,
                    if (snap.isAirGap) Color.parseColor("#FFB74D") else Color.parseColor("#00F5D4")
                )

                views.setOnClickPendingIntent(
                    R.id.widget_root,
                    buildActionPendingIntent(context, 200, MainActivity.WIDGET_ACTION_ASK)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_ask,
                    buildActionPendingIntent(context, 201, MainActivity.WIDGET_ACTION_ASK)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_live,
                    buildActionPendingIntent(context, 202, MainActivity.WIDGET_ACTION_LIVE)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_btn_evolve,
                    buildActionPendingIntent(context, 203, MainActivity.WIDGET_ACTION_EVOLVE)
                )

                manager.updateAppWidget(appWidgetId, views)
            }.onFailure { e ->
                Log.e(TAG, "Error actualizando el widget $appWidgetId", e)
            }
        }

        private fun buildActionPendingIntent(
            context: Context,
            requestCode: Int,
            widgetAction: String
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "com.example.widget.action.$widgetAction"
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_WIDGET_ACTION, widgetAction)
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
    }
}
