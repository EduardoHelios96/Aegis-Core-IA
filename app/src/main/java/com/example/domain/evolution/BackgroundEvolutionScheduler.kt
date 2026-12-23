package com.example.domain.evolution

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.local.BackgroundLearningConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

/**
 * Coordinates WorkManager scheduling and immediate cancellation for Aegis Core's
 * controlled autonomous evolution worker.
 *
 * Todas las entradas son anti-crash: si WorkManager no está inicializado o
 * falla (p. ej. en algunos dispositivos al arrancar), se registra el error y
 * se sigue sin tumbar la app; la evolución en segundo plano es opcional.
 */
object BackgroundEvolutionScheduler {

    private const val TAG = "BackgroundEvolutionScheduler"

    const val UNIQUE_PERIODIC_WORK = "aegis_autonomous_evolution_periodic"
    const val UNIQUE_ONETIME_WORK = "aegis_autonomous_evolution_onetime"

    fun syncSchedule(context: Context, config: BackgroundLearningConfig, airGapped: Boolean) {
        runCatching {
            if (!config.backgroundLearningEnabled || !config.selfLearningEnabled || airGapped) {
                cancelAll(context)
                return@runCatching
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (config.onlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                // Respeta el ajuste de Eduardo (por defecto: pausar con
                // batería baja). El worker además limita metas con poca carga.
                .setRequiresBatteryNotLow(config.pauseOnLowBattery)
                .build()

            // Intervalo periódico mínimo de 12 h (antes 6 h) para limitar consumo.
            val interval = config.intervalHours.coerceIn(12L, 24L)
            val periodic = PeriodicWorkRequestBuilder<AutonomousEvolutionWorker>(interval, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(15L, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.MINUTES)
                .setInputData(
                    workDataOf(
                        AutonomousEvolutionWorker.KEY_TRIGGER_SOURCE to "periódico",
                        AutonomousEvolutionWorker.KEY_IS_MANUAL to false
                    )
                )
                .addTag(UNIQUE_PERIODIC_WORK)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodic
            )
        }.onFailure { e ->
            Log.e(TAG, "No se pudo sincronizar la evolución en segundo plano", e)
        }
    }

    fun enqueueImmediate(context: Context, onlyOnWifi: Boolean = true) {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (onlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = OneTimeWorkRequestBuilder<AutonomousEvolutionWorker>()
                .setConstraints(constraints)
                // Backoff real: 10 s reintentaba casi al instante con batería/
                // temperatura aún malas; 5 min da tiempo a que se recupere.
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5L, TimeUnit.MINUTES)
                .setInputData(
                    workDataOf(
                        AutonomousEvolutionWorker.KEY_TRIGGER_SOURCE to "manual-bg",
                        AutonomousEvolutionWorker.KEY_IS_MANUAL to true
                    )
                )
                .addTag(UNIQUE_ONETIME_WORK)
                .build()

            // KEEP, no REPLACE: REPLACE cancelaba el ciclo en curso y lo
            // reiniciaba (trabajo duplicado si se pulsa dos veces).
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_ONETIME_WORK,
                ExistingWorkPolicy.KEEP,
                request
            )
        }.onFailure { e ->
            Log.e(TAG, "No se pudo encolar la evolución inmediata", e)
        }
    }

    fun cancelAll(context: Context) {
        runCatching {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
            wm.cancelUniqueWork(UNIQUE_ONETIME_WORK)
        }.onFailure { e ->
            Log.e(TAG, "No se pudo cancelar la evolución en segundo plano", e)
        }
    }

    fun observeActiveState(context: Context): Flow<Boolean> {
        // WorkManager.getInstance() puede lanzar si no está inicializado; este
        // flow se crea al construir el ViewModel, así que nunca debe propagar.
        return try {
            WorkManager.getInstance(context.applicationContext)
                .getWorkInfosForUniqueWorkFlow(UNIQUE_ONETIME_WORK)
                .map { infos ->
                    infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
                }
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.e(TAG, "Error observando el estado de WorkManager", e)
                    emit(false)
                }
        } catch (e: Exception) {
            Log.e(TAG, "WorkManager no disponible; evolución en segundo plano inactiva", e)
            flow { emit(false) }
        }
    }
}
