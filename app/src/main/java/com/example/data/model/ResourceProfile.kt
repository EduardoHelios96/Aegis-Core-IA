package com.example.data.model

enum class ResourceProfile(val label: String, val shortTag: String, val description: String) {
    ECO(
        label = "ECO",
        shortTag = "ECO",
        description = "Bajo consumo / Gaming: 1 hilo, 6 mensajes en RAM, 2 fragmentos RAG, orbe estático y pausa en PiP."
    ),
    BALANCED(
        label = "BALANCEADO",
        shortTag = "BAL",
        description = "Equilibrio diario: 2 hilos, 15 mensajes en RAM, 5 fragmentos RAG y animaciones fluidas medias."
    ),
    TURBO(
        label = "TURBO",
        shortTag = "TRB",
        description = "Máximo poder: hasta 4 hilos, 30 mensajes en RAM, 10 fragmentos RAG, tokens altos y HUD completo."
    ),
    CUSTOM(
        label = "CUSTOM",
        shortTag = "CST",
        description = "Configuración personalizada definida manualmente por el usuario."
    );

    companion object {
        fun fromString(raw: String): ResourceProfile {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BALANCED
        }
    }
}

enum class OrbQuality(
    val label: String,
    val speedFactor: Float,
    val drawTicks: Boolean,
    val drawAmbientGlow: Boolean,
    val isStatic: Boolean
) {
    HIGH(
        label = "Alta",
        speedFactor = 1.0f,
        drawTicks = true,
        drawAmbientGlow = true,
        isStatic = false
    ),
    MEDIUM(
        label = "Media",
        speedFactor = 1.6f,
        drawTicks = false,
        drawAmbientGlow = true,
        isStatic = false
    ),
    STATIC(
        label = "Estática",
        speedFactor = 0f,
        drawTicks = false,
        drawAmbientGlow = false,
        isStatic = true
    );

    companion object {
        fun fromString(raw: String): OrbQuality {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
        }
    }
}

enum class GeminiOutputBudget(
    val label: String,
    val shortLabel: String,
    val maxOutputTokens: Int,
    val maxContextChars: Int
) {
    SHORT("Corto (512)", "512", 512, 2_200),
    MEDIUM("Medio (2048)", "2048", 2_048, 6_000),
    LONG("Largo (4096)", "4096", 4_096, 12_000);

    companion object {
        fun fromString(raw: String): GeminiOutputBudget {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
        }
    }
}

data class ResourceConfig(
    val profile: ResourceProfile = ResourceProfile.BALANCED,
    val maxWorkerThreads: Int = 2,
    val maxHistoryMessages: Int = 15,
    val maxRagChunks: Int = 5,
    val orbQuality: OrbQuality = OrbQuality.MEDIUM,
    val outputBudget: GeminiOutputBudget = GeminiOutputBudget.MEDIUM,
    val allowBackgroundTasksInPip: Boolean = true,
    val lowBatteryAutoEco: Boolean = true
) {
    companion object {
        const val MIN_THREADS = 1
        const val MAX_THREADS = 4
        const val MIN_HISTORY = 6
        const val MAX_HISTORY = 30
        const val MIN_RAG_CHUNKS = 2
        const val MAX_RAG_CHUNKS = 10
        const val LOW_BATTERY_THRESHOLD_PERCENT = 20

        fun presetFor(profile: ResourceProfile, availableCores: Int = 4): ResourceConfig {
            val safeCores = availableCores.coerceIn(MIN_THREADS, MAX_THREADS)
            return when (profile) {
                ResourceProfile.ECO -> ResourceConfig(
                    profile = ResourceProfile.ECO,
                    maxWorkerThreads = 1,
                    maxHistoryMessages = 6,
                    maxRagChunks = 2,
                    orbQuality = OrbQuality.STATIC,
                    outputBudget = GeminiOutputBudget.SHORT,
                    allowBackgroundTasksInPip = false,
                    lowBatteryAutoEco = true
                )
                ResourceProfile.BALANCED -> ResourceConfig(
                    profile = ResourceProfile.BALANCED,
                    maxWorkerThreads = minOf(2, safeCores),
                    maxHistoryMessages = 15,
                    maxRagChunks = 5,
                    orbQuality = OrbQuality.MEDIUM,
                    outputBudget = GeminiOutputBudget.MEDIUM,
                    allowBackgroundTasksInPip = true,
                    lowBatteryAutoEco = true
                )
                ResourceProfile.TURBO -> ResourceConfig(
                    profile = ResourceProfile.TURBO,
                    maxWorkerThreads = safeCores,
                    maxHistoryMessages = 30,
                    maxRagChunks = 10,
                    orbQuality = OrbQuality.HIGH,
                    outputBudget = GeminiOutputBudget.LONG,
                    allowBackgroundTasksInPip = true,
                    lowBatteryAutoEco = true
                )
                ResourceProfile.CUSTOM -> ResourceConfig(
                    profile = ResourceProfile.CUSTOM,
                    maxWorkerThreads = minOf(2, safeCores),
                    maxHistoryMessages = 15,
                    maxRagChunks = 5,
                    orbQuality = OrbQuality.MEDIUM,
                    outputBudget = GeminiOutputBudget.MEDIUM,
                    allowBackgroundTasksInPip = true,
                    lowBatteryAutoEco = true
                )
            }
        }
    }
}

data class ResourceTelemetry(
    val appUsedRamMb: Long = 0L,
    val appMaxRamMb: Long = 0L,
    val systemFreeRamMb: Long = 0L,
    val systemTotalRamMb: Long = 0L,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val activeWorkerLimit: Int = 2,
    val availableCpuCores: Int = 4,
    val effectiveProfile: ResourceProfile = ResourceProfile.BALANCED,
    val lowBatteryEcoActive: Boolean = false,
    val orbQuality: OrbQuality = OrbQuality.MEDIUM,
    val backgroundPaused: Boolean = false
)
