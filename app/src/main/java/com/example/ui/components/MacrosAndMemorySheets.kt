package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EpisodicCategory
import com.example.data.model.EpisodicMemoryUi
import com.example.data.model.MacroActionType
import com.example.data.model.MacroDefinitionUi
import com.example.data.model.MacroStep
import com.example.ui.theme.AegisCyan
import com.example.ui.theme.GraphiteElevated
import com.example.ui.theme.NeuralEmerald
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StructuralBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThreatCrimson
import com.example.ui.theme.VoidBlack

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacrosModalBottomSheet(
    macros: List<MacroDefinitionUi>,
    onExecuteMacro: (MacroDefinitionUi) -> Unit,
    onSaveMacro: (MacroDefinitionUi) -> Unit,
    onDeleteMacro: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editingMacro by remember { mutableStateOf<MacroDefinitionUi?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    var pendingDeleteMacro by remember { mutableStateOf<MacroDefinitionUi?>(null) }

    // Atrás dentro del editor vuelve a la lista, no cierra toda la hoja.
    BackHandler(enabled = creatingNew || editingMacro != null) {
        editingMacro = null
        creatingNew = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (creatingNew || editingMacro != null) {
                val base = editingMacro
                var name by remember(base) { mutableStateOf(base?.name.orEmpty()) }
                var desc by remember(base) { mutableStateOf(base?.description.orEmpty()) }
                var selectedAction by remember(base) {
                    mutableStateOf(base?.steps?.firstOrNull()?.type ?: MacroActionType.SEND_PROMPT)
                }
                var promptParam by remember(base) {
                    mutableStateOf(base?.steps?.firstOrNull()?.param.orEmpty())
                }

                Text(
                    text = if (base == null) "Nueva Macro Rápida" else "Editar Macro",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = "Una macro nunca envía ni escribe fuera sin pedirte confirmación antes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nombre") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AegisCyan,
                        unfocusedBorderColor = StructuralBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Descripción breve") },
                    maxLines = 2,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AegisCyan,
                        unfocusedBorderColor = StructuralBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
                Text(
                    text = "ACCIÓN PRINCIPAL",
                    style = MaterialTheme.typography.labelSmall,
                    color = AegisCyan
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MacroActionType.entries.forEach { action ->
                        FilterChip(
                            selected = selectedAction == action,
                            onClick = { selectedAction = action },
                            label = { Text(action.displayName, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AegisCyan.copy(alpha = 0.2f),
                                selectedLabelColor = AegisCyan,
                                containerColor = GraphiteElevated,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }
                if (selectedAction == MacroActionType.SEND_PROMPT) {
                    OutlinedTextField(
                        value = promptParam,
                        onValueChange = { promptParam = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Orden que se enviará al chat") },
                        placeholder = { Text("Ej. Muestra mis notas y recuerda revisar copias") },
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AegisCyan,
                            unfocusedBorderColor = StructuralBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            editingMacro = null
                            creatingNew = false
                        },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, StructuralBorder)
                    ) {
                        Text("Cancelar", color = TextSecondary)
                    }
                    Button(
                        onClick = {
                            val steps = if (base != null && base.steps.size > 1 && selectedAction == base.steps.firstOrNull()?.type) {
                                listOf(MacroStep(selectedAction, promptParam.trim())) + base.steps.drop(1)
                            } else {
                                listOf(MacroStep(selectedAction, promptParam.trim()))
                            }
                            val saved = MacroDefinitionUi(
                                id = base?.id ?: "macro_custom_${System.currentTimeMillis()}",
                                name = name.trim(),
                                description = desc.trim().ifBlank { selectedAction.displayName },
                                iconKey = base?.iconKey ?: "BOLT",
                                steps = steps,
                                isBuiltIn = base?.isBuiltIn ?: false,
                                updatedAtMs = System.currentTimeMillis()
                            )
                            onSaveMacro(saved)
                            editingMacro = null
                            creatingNew = false
                        },
                        enabled = name.isNotBlank() && (selectedAction != MacroActionType.SEND_PROMPT || promptParam.isNotBlank()),
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AegisCyan,
                            contentColor = VoidBlack
                        )
                    ) {
                        Text("Guardar", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = AegisCyan)
                        Text(
                            text = "Macros de Un Toque",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = { creatingNew = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.6f)),
                        modifier = Modifier.testTag("macros_new_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = AegisCyan, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Nueva", color = AegisCyan, maxLines = 1, softWrap = false)
                    }
                }
                Text(
                    text = "Rutinas de un toque en tu teléfono. Nada se envía fuera sin tu confirmación.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                if (macros.isEmpty()) {
                    Text(
                        text = "Aún no tienes macros. Pulsa «Nueva» para crear la primera.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                macros.forEach { macro ->
                    val icon = when (macro.iconKey.uppercase()) {
                        "SCHOOL" -> Icons.Rounded.School
                        "DASHBOARD" -> Icons.Rounded.Speed
                        "SHIELD" -> Icons.Rounded.Shield
                        else -> Icons.Rounded.Bolt
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("macro_card_${macro.id}"),
                        shape = RoundedCornerShape(12.dp),
                        color = GraphiteElevated,
                        border = BorderStroke(1.dp, AegisCyan.copy(alpha = 0.28f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(icon, contentDescription = null, tint = AegisCyan, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = macro.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${macro.steps.size} paso${if (macro.steps.size == 1) "" else "s"}${if (macro.isBuiltIn) " · Integrada" else " · Propia"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NeuralEmerald
                                    )
                                }
                                IconButton(onClick = { editingMacro = macro }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Editar macro",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (!macro.isBuiltIn) {
                                    IconButton(onClick = { pendingDeleteMacro = macro }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Eliminar macro",
                                            tint = ThreatCrimson,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = macro.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(
                                    onClick = {
                                        onExecuteMacro(macro)
                                        onDismiss()
                                    },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AegisCyan,
                                        contentColor = VoidBlack
                                    ),
                                    modifier = Modifier.testTag("run_macro_${macro.id}")
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Ejecutar", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    pendingDeleteMacro?.let { macro ->
        ConfirmActionDialog(
            title = "¿Borrar la macro «${macro.name}»?",
            message = "Se eliminará de tus rutinas. No se puede deshacer.",
            confirmLabel = "Sí, borrar",
            onConfirm = {
                pendingDeleteMacro = null
                onDeleteMacro(macro.id)
            },
            onDismiss = { pendingDeleteMacro = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodicMemoryEditSheet(
    initial: EpisodicMemoryUi?,
    onSave: (keyLabel: String, factText: String, category: EpisodicCategory, existing: EpisodicMemoryUi?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var keyDraft by remember(initial) { mutableStateOf(initial?.keyLabel.orEmpty()) }
    var factDraft by remember(initial) { mutableStateOf(initial?.factText.orEmpty()) }
    var category by remember(initial) { mutableStateOf(initial?.category ?: EpisodicCategory.PREFERENCIA) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Psychology, contentDescription = null, tint = AegisCyan)
                Text(
                    text = if (initial == null) "Nuevo recuerdo sobre ti" else "Editar recuerdo",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }
            Text(
                text = "Se guarda solo en tu teléfono y Aegis lo tiene en cuenta al responderte.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Etiqueta (opcional)") },
                placeholder = { Text("Ej. Estilo de respuesta") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AegisCyan,
                    unfocusedBorderColor = StructuralBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )

            OutlinedTextField(
                value = factDraft,
                onValueChange = { factDraft = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("episodic_fact_input"),
                label = { Text("Dato o preferencia") },
                placeholder = { Text("Ej. Prefiero respuestas cortas y directas") },
                maxLines = 3,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AegisCyan,
                    unfocusedBorderColor = StructuralBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EpisodicCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat.displayName, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeuralEmerald.copy(alpha = 0.2f),
                            selectedLabelColor = NeuralEmerald,
                            containerColor = GraphiteElevated,
                            labelColor = TextSecondary
                        )
                    )
                }
            }

            Button(
                onClick = {
                    onSave(keyDraft.trim(), factDraft.trim(), category, initial)
                    onDismiss()
                },
                enabled = factDraft.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("episodic_save_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AegisCyan,
                    contentColor = VoidBlack
                )
            ) {
                Text(if (initial == null) "Guardar recuerdo" else "Guardar cambios", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
