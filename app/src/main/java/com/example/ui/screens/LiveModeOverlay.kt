package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.DevicePermissionsState
import com.example.data.model.ExecutionMode
import com.example.ui.components.JarvisCoreOrb
import com.example.ui.components.OrbState
import com.example.ui.components.StatusPill
import com.example.ui.components.hudCornerBrackets
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.DeepTeal
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.GuardAmber
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack
import java.util.Locale

private val liveQuickOrders = listOf(
    "Hola",
    "¿Qué puedes hacer?",
    "Mis notas",
    "¿Qué recuerdas de mí?",
    "Sube el volumen"
)

@Composable
fun LiveModeOverlay(
    orbState: OrbState,
    executionMode: ExecutionMode,
    permissions: DevicePermissionsState,
    userSubtitle: String,
    agentSubtitle: String,
    spokenSequence: Pair<Long, String>,
    isCameraHudActive: Boolean,
    isScreenHudActive: Boolean,
    isInPipMode: Boolean = false,
    onEnterPip: () -> Unit = {},
    onSetOrbState: (OrbState) -> Unit,
    onSubmitVoiceOrder: (String) -> Unit,
    onToggleCamera: () -> Unit,
    onToggleScreenRead: () -> Unit,
    onActivateAirGapTotal: () -> Unit,
    onClose: () -> Unit,
    onNotify: (String) -> Unit
) {
    BackHandler(enabled = !isInPipMode, onBack = onClose)

    val context = LocalContext.current
    var isMuted by remember { mutableStateOf(false) }
    var ttsReady by remember { mutableStateOf(false) }
    val ttsHolder = remember { mutableStateOf<TextToSpeech?>(null) }

    // Real Android TextToSpeech with clean lifecycle disposal (zero leaks!)
    DisposableEffect(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale("es", "ES")
                instance?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSetOrbState(OrbState.SPEAKING)
                    }
                    override fun onDone(utteranceId: String?) {
                        onSetOrbState(OrbState.IDLE)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        onSetOrbState(OrbState.IDLE)
                    }
                })
                ttsReady = true
            }
        }
        ttsHolder.value = instance
        onDispose {
            instance?.stop()
            instance?.shutdown()
            ttsHolder.value = null
        }
    }

    var lastSpokenSequenceId by remember { mutableLongStateOf(0L) }
    LaunchedEffect(spokenSequence.first, ttsReady, isMuted) {
        val sequenceId = spokenSequence.first
        val text = spokenSequence.second
        if (sequenceId <= 0L || text.isBlank() || sequenceId == lastSpokenSequenceId) {
            return@LaunchedEffect
        }
        if (isMuted) {
            // Silenciada a propósito: no repetirla al quitar el silencio.
            lastSpokenSequenceId = sequenceId
            return@LaunchedEffect
        }
        if (!ttsReady) return@LaunchedEffect
        lastSpokenSequenceId = sequenceId
        ttsHolder.value?.speak(
            text.take(420),
            TextToSpeech.QUEUE_FLUSH,
            null,
            "aegis_$sequenceId"
        )
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            onSubmitVoiceOrder(spoken)
        } else {
            onSetOrbState(OrbState.IDLE)
        }
    }

    val startListening = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("es", "ES").toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con Aegis Core...")
        }
        try {
            onSetOrbState(OrbState.LISTENING)
            speechLauncher.launch(intent)
        } catch (_: Exception) {
            onSetOrbState(OrbState.IDLE)
            onNotify("El reconocimiento de voz no está disponible en este dispositivo. Usa las órdenes rápidas de abajo.")
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening()
        else onNotify("Sin permiso de micrófono no puedo escucharte. Puedes activarlo en Ajustes.")
    }

    // Minimalist floating Picture-in-Picture HUD: strictly animated orb + compact network/Air-Gap badge
    if (isInPipMode) {
        val pipBadgeColor = when (executionMode) {
            ExecutionMode.AIR_GAPPED -> ThreatCrimson
            ExecutionMode.ONLINE_GEMINI -> NeuralEmerald
            ExecutionMode.ONLINE_NO_NETWORK -> GuardAmber
            ExecutionMode.OFFLINE_LOCAL -> AegisCyan
        }
        val pipBadgeLabel = when (executionMode) {
            ExecutionMode.AIR_GAPPED -> "AISLADO"
            ExecutionMode.ONLINE_GEMINI -> "EN LÍNEA"
            ExecutionMode.ONLINE_NO_NETWORK -> "SIN RED"
            ExecutionMode.OFFLINE_LOCAL -> "LOCAL"
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(DeepTeal.copy(alpha = 0.36f), VoidBlack),
                        radius = 420f
                    )
                )
                .padding(8.dp)
                .testTag("live_pip_minimal_hud"),
            contentAlignment = Alignment.Center
        ) {
            JarvisCoreOrb(
                size = 112.dp,
                state = orbState,
                modifier = Modifier.testTag("live_pip_orb")
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp),
                shape = RoundedCornerShape(50),
                color = ObsidianSurface.copy(alpha = 0.88f),
                border = BorderStroke(0.8.dp, pipBadgeColor.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(pipBadgeColor)
                    )
                    Text(
                        text = "$pipBadgeLabel · ${orbState.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        DeepTeal.copy(alpha = 0.28f),
                        VoidBlack,
                        VoidBlack
                    ),
                    radius = 900f
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
            .hudCornerBrackets(color = AegisCyan.copy(alpha = 0.45f), cornerLength = 18.dp, strokeWidth = 1.8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top HUD telemetry bar
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "MODO LIVE",
                            style = MaterialTheme.typography.titleMedium,
                            color = AegisCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Palabra de activación: «${permissions.wakeWord}» (aún sin escucha en segundo plano)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(GraphiteElevated)
                            .testTag("live_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Minimizar Modo Live en ventana flotante",
                            tint = AegisCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button) {
                                ttsHolder.value?.stop()
                                onActivateAirGapTotal()
                            }
                            .testTag("live_air_gap_button"),
                        shape = RoundedCornerShape(50),
                        color = ThreatCrimson.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ThreatCrimson.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AirplanemodeActive,
                                contentDescription = null,
                                tint = ThreatCrimson,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "AISLAR TODO",
                                style = MaterialTheme.typography.labelSmall,
                                color = ThreatCrimson,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusPill(
                        label = orbState.label,
                        accent = when (orbState) {
                            OrbState.ERROR -> ThreatCrimson
                            OrbState.EXECUTING -> GuardAmber
                            else -> AegisCyan
                        }
                    )
                }
            }

            // Active hardware sensor HUD strips
            if (isCameraHudActive || isScreenHudActive) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isCameraHudActive) {
                        StatusPill(label = "CÁMARA ACTIVA", accent = AegisCyan)
                    }
                    if (isScreenHudActive) {
                        StatusPill(label = "PANTALLA (SIMULACIÓN)", accent = NeuralEmerald)
                    }
                }
            }

            // Center giant holographic J.A.R.V.I.S. Orb
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                JarvisCoreOrb(
                    size = 216.dp,
                    state = orbState,
                    modifier = Modifier.testTag("live_mode_giant_orb")
                )
                AudioWaveVisualizer(active = orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING)
            }

            // Live subtitles HUD box
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = ObsidianSurface.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, StructuralBorder)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (userSubtitle.isNotBlank()) {
                        Text(
                            text = "«$userSubtitle»",
                            style = MaterialTheme.typography.labelMedium,
                            color = AegisCyan,
                            textAlign = TextAlign.Center
                        )
                    }
                    Text(
                        text = agentSubtitle.ifBlank { "Toca el micrófono y dime qué necesitas." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "No escucho en segundo plano: toca el micrófono para hablar. Antes de enviar o llamar te pediré confirmación.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Quick voice/device control chips
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    liveQuickOrders.forEach { order ->
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .clickable(role = Role.Button) { onSubmitVoiceOrder(order) },
                            shape = RoundedCornerShape(50),
                            color = GraphiteElevated,
                            border = BorderStroke(1.dp, StructuralBorder)
                        ) {
                            Text(
                                text = order,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                maxLines = 1
                            )
                        }
                    }
                }

                // Bottom HUD control dock (all 48dp+ touch targets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudDockButton(
                        icon = Icons.Rounded.PhotoCamera,
                        label = "Cámara",
                        active = isCameraHudActive,
                        onClick = onToggleCamera,
                        testTag = "live_camera_button"
                    )
                    HudDockButton(
                        icon = if (isScreenHudActive) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                        label = "Pantalla",
                        active = isScreenHudActive,
                        onClick = onToggleScreenRead,
                        testTag = "live_screen_button"
                    )
                    // Primary Mic Orb Button
                    Surface(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) startListening()
                                else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            .testTag("live_mic_button"),
                        shape = CircleShape,
                        color = AegisCyan,
                        border = BorderStroke(2.dp, TextPrimary.copy(alpha = 0.5f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Hablar ahora",
                                tint = VoidBlack,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    HudDockButton(
                        icon = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        label = if (isMuted) "Silencio" else "Voz",
                        active = !isMuted,
                        onClick = {
                            isMuted = !isMuted
                            if (isMuted) ttsHolder.value?.stop()
                        },
                        testTag = "live_mute_button"
                    )
                    Surface(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                ttsHolder.value?.stop()
                                onClose()
                            }
                            .testTag("live_close_button"),
                        shape = CircleShape,
                        color = ThreatCrimson.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ThreatCrimson.copy(alpha = 0.55f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cerrar Modo Live",
                                tint = ThreatCrimson,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudDockButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (active) AegisCyan.copy(alpha = 0.22f) else GraphiteElevated)
                .semantics { contentDescription = label }
                .testTag(testTag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) AegisCyan else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) AegisCyan else TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun AudioWaveVisualizer(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "hud_wave")
    val bars = listOf(0.3f, 0.7f, 1.0f, 0.6f, 0.9f, 0.5f, 0.8f, 0.4f, 0.65f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(28.dp)
    ) {
        bars.forEachIndexed { idx, base ->
            val anim by transition.animateFloat(
                initialValue = if (active) 0.22f else 0.16f,
                targetValue = if (active) base else 0.22f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 360 + (idx * 65),
                        easing = FastOutSlowInEasing
                    ),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar_$idx"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((28.dp * anim).coerceAtLeast(4.dp))
                    .clip(RoundedCornerShape(50))
                    .background(if (active) AegisCyan else DeepTeal.copy(alpha = 0.55f))
            )
        }
    }
}
