package com.example.domain.evolution

import android.content.Context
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

/**
 * Coordinates WorkManager scheduling and immediate cancellation for Aegis Core's
 * controlled autonomous evolution worker.
 */
object BackgroundEvolutionScheduler {

    const val UNIQUE_PERIODIC_WORK = "aegis_autonomous_evolution_periodic"
    const val UNIQUE_ONETIME_WORK = "aegis_autonomous_evolution_onetime"

    fun syncSchedule(context: Context, config: BackgroundLearningConfig, airGapped: Boolean) {
        if (!config.backgroundLearningEnabled || airGapped) {
            cancelAll(context)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (config.onlyOnWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
            // Batería no baja SIEMPRE, aunque la preferencia pauseOnLowBattery
            // esté en OFF: la evolución en segundo plano nunca debe drenar el móvil.
            .setRequiresBatteryNotLow(true)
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
    }

    fun enqueueImmediate(context: Context, onlyOnWifi: Boolean = true) {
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
    }

    fun cancelAll(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        wm.cancelUniqueWork(UNIQUE_ONETIME_WORK)
    }

    fun observeActiveState(context: Context): Flow<Boolean> {
        return WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_ONETIME_WORK)
            .map { infos ->
                infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
            }
    }
}
