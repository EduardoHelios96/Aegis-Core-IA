package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AegisDarkColorScheme = darkColorScheme(
    primary = AegisCyan,
    onPrimary = OnAegisCyan,
    primaryContainer = AegisCyanContainer,
    onPrimaryContainer = AegisCyan,
    secondary = NeuralEmerald,
    onSecondary = OnNeuralEmerald,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = NeuralEmerald,
    tertiary = GuardAmber,
    onTertiary = OnGuardAmber,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = GuardAmber,
    error = ThreatCrimson,
    onError = OnThreatCrimson,
    errorContainer = CrimsonContainer,
    onErrorContainer = ThreatCrimson,
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = GraphiteElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = VoidBlack,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = GraphiteElevated,
    surfaceContainerHigh = SurfaceHighest,
    surfaceContainerHighest = SurfaceHighest,
    outline = StructuralBorder,
    outlineVariant = StructuralBorder.copy(alpha = 0.55f)
)

val AegisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AegisTheme(
    content: @Composable () -> Unit
) {
    // Intentionally locked to Aegis Core's signature neo-futuristic obsidian dark palette
    MaterialTheme(
        colorScheme = AegisDarkColorScheme,
        typography = AegisTypography,
        shapes = AegisShapes,
        content = content
    )
}
