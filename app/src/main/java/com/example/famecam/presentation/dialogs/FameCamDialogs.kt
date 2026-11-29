@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.famecam.presentation.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.famecam.core.util.Formatters
import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.CaptureFormat
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.GridMode
import com.example.famecam.domain.model.ISO_STEPS
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.domain.model.SHUTTER_STEPS
import com.example.famecam.domain.model.SWATCH_OPTIONS
import com.example.famecam.domain.model.VolumeKeyAction
import com.example.famecam.presentation.ActiveDialog
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamScreen
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.ui.theme.FameCamTheme
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import com.example.famecam.ui.theme.FameTypography
import java.util.Locale

private const val MAX_RECIPE_NAME = 24

/**
 * Renders the currently active sheet / dialog in the warm editorial (light) chrome, whichever
 * screen it was opened from.
 */
@Composable
fun FameCamDialogs(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit
) {
    if (uiState.activeDialog == ActiveDialog.NONE) return
    val dismiss = { onIntent(FameCamIntent.DismissDialog) }

    FameCamTheme(darkTheme = false) {
        when (uiState.activeDialog) {
            ActiveDialog.NONE -> Unit
            ActiveDialog.SETTINGS -> SettingsSheet(uiState, onIntent, dismiss)
            ActiveDialog.RECIPE_BOOK -> RecipeBookSheet(uiState, onIntent, dismiss)
            ActiveDialog.SAVE_RECIPE -> SaveRecipeDialog(uiState, onIntent, dismiss)
            ActiveDialog.EXIF -> ExifSheet(uiState, dismiss)
            ActiveDialog.SAVE_PRO_SETUP -> SaveProSetupDialog(uiState, onIntent, dismiss)
            ActiveDialog.DELETE_PHOTO -> DeletePhotoDialog(uiState, onIntent, dismiss)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------------------------

@Composable
private fun SettingsSheet(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val s = uiState.settings

    FameSheet(onDismiss = onDismiss) {
        SheetTitle(title = "Settings", subtitle = "Tune the viewfinder & capture pipeline", onClose = onDismiss)

        GroupCard(label = "COMPOSITION") {
            Text(text = "Grid", style = MaterialTheme.typography.titleSmall, color = FameColors.InkPrimary)
            Segmented(
                options = listOf(GridMode.NONE to "Off", GridMode.RULE_OF_THIRDS to "3×3", GridMode.GOLDEN_RATIO to "Golden"),
                selected = s.grid,
                onSelect = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(grid = v) }) }
            )
            ToggleRow(
                title = "Horizon Level",
                subtitle = "Show a gyro-driven level line",
                checked = s.horizon,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(horizon = v) }) }
            )
            ToggleRow(
                title = "Live Histogram",
                subtitle = "Always show exposure distribution",
                checked = s.histogram,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(histogram = v) }) }
            )
        }

        GroupCard(label = "DREAMY RENDERING") {
            Text(text = "Default Optical Glass", style = MaterialTheme.typography.titleSmall, color = FameColors.InkPrimary)
            Text(
                text = s.defaultOptics.description,
                style = MaterialTheme.typography.bodySmall,
                color = FameColors.InkMuted
            )
            ChoiceChips(
                options = OpticalGlass.entries.map { it to it.label },
                selected = s.defaultOptics,
                onSelect = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(defaultOptics = v) }) }
            )
        }

        GroupCard(label = "ANDROID CAPTURE & FORMATS") {
            Text(text = "Capture Format", style = MaterialTheme.typography.titleSmall, color = FameColors.InkPrimary)
            ChoiceChips(
                options = CaptureFormat.entries.map { it to it.label },
                selected = s.captureFormat,
                onSelect = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(captureFormat = v) }) }
            )
            ToggleRow(
                title = "Ultra HDR",
                subtitle = if (uiState.capabilities.supportsUltraHdr) {
                    "Gain-mapped JPEGs with brighter highlights"
                } else {
                    "Requires Android 14+ · standard JPEG active"
                },
                checked = s.ultraHdr && uiState.capabilities.supportsUltraHdr,
                enabled = uiState.capabilities.supportsUltraHdr,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(ultraHdr = v) }) }
            )
            ToggleRow(
                title = "Top Shot",
                subtitle = "Pick the best frame around the shutter",
                checked = s.topShot,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(topShot = v) }) }
            )
            Text(text = "Volume Key Action", style = MaterialTheme.typography.titleSmall, color = FameColors.InkPrimary)
            Segmented(
                options = VolumeKeyAction.entries.map { it to it.label },
                selected = s.volumeKeyAction,
                onSelect = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(volumeKeyAction = v) }) }
            )
            ToggleRow(
                title = "Shutter Sound",
                checked = s.shutterSound,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(shutterSound = v) }) }
            )
            ToggleRow(
                title = "Location Tagging",
                subtitle = "Write GPS coordinates into EXIF",
                checked = s.locationTagging,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(locationTagging = v) }) }
            )
            ToggleRow(
                title = "Preserve Settings",
                subtitle = "Remember mode & film between launches",
                checked = s.preserveSettings,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(preserveSettings = v) }) }
            )
            ToggleRow(
                title = "Haptics",
                checked = s.haptics,
                onChecked = { v -> onIntent(FameCamIntent.UpdateSettings { it.copy(haptics = v) }) }
            )
        }

        val manageShape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(manageShape)
                .background(FameColors.PaperSurface)
                .border(1.dp, FameColors.PaperBorder, manageShape)
                .clickable(role = Role.Button) { onIntent(FameCamIntent.OpenDialog(ActiveDialog.RECIPE_BOOK)) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(FameColors.AccentCoralSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = FameColors.AccentCoral,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Recipe Book", style = MaterialTheme.typography.titleSmall, color = FameColors.InkPrimary)
                Text(
                    text = "${uiState.customRecipes.size} saved · ${BuiltInFilmSimulations.ALL.size} sample films",
                    style = FameMono.caption,
                    color = FameColors.InkMuted
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = FameColors.InkMuted
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Recipe Book
// ---------------------------------------------------------------------------------------------

@Composable
private fun RecipeBookSheet(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val inEditor = uiState.screen == FameCamScreen.PHOTO_DETAIL
    val currentId = if (inEditor) {
        uiState.draftPresetId ?: uiState.draftFilmId
    } else {
        uiState.activePresetId ?: uiState.activeFilmId
    }
    val appliedLabel = if (inEditor) "In Editor" else "In Viewfinder"

    FameSheet(onDismiss = onDismiss) {
        SheetTitle(title = "Recipe Book", subtitle = "Looks you love, one tap away", onClose = onDismiss)

        SectionLabel("SAMPLE FILM SIMULATIONS")
        BuiltInFilmSimulations.ALL.forEach { sim ->
            RecipeRow(sim = sim) {
                if (sim.id == currentId) {
                    AppliedPill(appliedLabel)
                } else {
                    CoralButton(
                        text = "Use Recipe",
                        onClick = { onIntent(FameCamIntent.UseRecipeFromBook(sim.id)) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        SectionLabel("YOUR SAVED RECIPES")
        if (uiState.customRecipes.isEmpty()) {
            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(FameColors.PaperWarm)
                    .border(1.dp, FameColors.PaperBorder, shape)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "No saved recipes yet",
                    style = FameTypography.titleSerifItalic,
                    color = FameColors.InkPrimary
                )
                Text(
                    text = "Tweak a film in the viewfinder or a frame's editor, then tap Save Recipe to keep the look.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FameColors.InkMuted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else {
            uiState.customRecipes.forEach { sim ->
                val pending = uiState.pendingDeletePresetId == sim.id
                RecipeRow(sim = sim) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (sim.id == currentId) {
                            AppliedPill(appliedLabel)
                        } else {
                            CoralButton(
                                text = "Use",
                                onClick = { onIntent(FameCamIntent.UseRecipeFromBook(sim.id)) }
                            )
                        }
                        OutlinedPillButton(
                            text = "Duplicate",
                            onClick = { onIntent(FameCamIntent.DuplicateCustomRecipe(sim.id)) }
                        )
                        if (pending) {
                            Button(
                                onClick = { onIntent(FameCamIntent.RequestDeleteCustomRecipe(sim.id)) },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FameColors.DangerRed,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(text = "Confirm delete", style = FameTypography.chip)
                            }
                        } else {
                            OutlinedPillButton(
                                text = "Delete",
                                color = FameColors.DangerRed,
                                onClick = { onIntent(FameCamIntent.RequestDeleteCustomRecipe(sim.id)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeRow(
    sim: FilmSimulation,
    actions: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FameColors.PaperSurface)
            .border(1.dp, FameColors.PaperBorder, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Color(sim.swatchStartHex), Color(sim.swatchEndHex)))),
                contentAlignment = Alignment.BottomStart
            ) {
                Text(
                    text = sim.code,
                    style = FameMono.badge,
                    color = Color.White,
                    modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = sim.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = FameColors.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = Formatters.recipeSummary(sim.recipe, sim.code),
                    style = FameMono.caption,
                    color = FameColors.InkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        actions()
    }
}

// ---------------------------------------------------------------------------------------------
// Save Recipe
// ---------------------------------------------------------------------------------------------

@Composable
private fun SaveRecipeDialog(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val fromViewfinder = uiState.saveRecipeFromViewfinder
    val recipe: FilmRecipe = if (fromViewfinder) uiState.activeRecipe else uiState.draftRecipe ?: uiState.activeRecipe

    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeTouched by remember { mutableStateOf(false) }
    var swatchId by remember { mutableStateOf(SWATCH_OPTIONS.first().id) }
    var applyToViewfinder by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FameColors.PaperSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Text(text = "Save Recipe", style = FameTypography.titleSerif, color = FameColors.InkPrimary)
                Text(
                    text = if (fromViewfinder) "From the viewfinder" else "From this frame's editor",
                    style = FameMono.caption,
                    color = FameColors.InkMuted
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Formatters.recipePills(recipe).forEachIndexed { index, pill ->
                        SummaryPill(pill, highlighted = index == 0)
                    }
                }

                FameTextField(
                    value = name,
                    onValueChange = { input ->
                        if (input.length <= MAX_RECIPE_NAME) {
                            name = input
                            if (!codeTouched) code = suggestCode(input)
                        }
                    },
                    label = "Recipe Name",
                    placeholder = "Golden Hour Walk",
                    error = uiState.saveRecipeErrorName,
                    counter = "${name.length}/$MAX_RECIPE_NAME",
                    capitalization = KeyboardCapitalization.Words
                )

                FameTextField(
                    value = code,
                    onValueChange = { input ->
                        codeTouched = true
                        code = input.filter { it in 'a'..'z' || it in 'A'..'Z' }.take(2).uppercase(Locale.ROOT)
                    },
                    label = "Film Code",
                    placeholder = "GH",
                    error = uiState.saveRecipeErrorCode,
                    counter = "2 letters",
                    capitalization = KeyboardCapitalization.Characters,
                    modifier = Modifier.width(160.dp)
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("SWATCH TINT")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SWATCH_OPTIONS.forEach { option ->
                            val selected = option.id == swatchId
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.RadioButton) { swatchId = option.id }
                                    .padding(2.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(option.startColorHex), Color(option.endColorHex))
                                            )
                                        )
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) FameColors.InkPrimary else FameColors.PaperBorder,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = option.label,
                                    style = FameMono.caption.copy(fontSize = 9.sp, letterSpacing = 0.2.sp),
                                    color = FameColors.InkMuted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Use in Viewfinder",
                            style = MaterialTheme.typography.titleSmall,
                            color = FameColors.InkPrimary
                        )
                        Text(
                            text = if (fromViewfinder) "Already active in the viewfinder" else "Load it as the active film",
                            style = MaterialTheme.typography.bodySmall,
                            color = FameColors.InkMuted
                        )
                    }
                    Switch(
                        checked = applyToViewfinder || fromViewfinder,
                        onCheckedChange = { applyToViewfinder = it },
                        enabled = !fromViewfinder,
                        colors = fameSwitchColors()
                    )
                }
            }
        },
        confirmButton = {
            CoralButton(
                text = "Save Recipe",
                height = 44.dp,
                onClick = {
                    onIntent(
                        FameCamIntent.ConfirmSaveNewRecipe(
                            name = name,
                            code = code,
                            swatchId = swatchId,
                            applyToViewfinder = applyToViewfinder || fromViewfinder
                        )
                    )
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", style = FameTypography.button, color = FameColors.InkSecondary)
            }
        }
    )
}

private fun suggestCode(name: String): String =
    name.filter { it in 'a'..'z' || it in 'A'..'Z' }.take(2).uppercase(Locale.ROOT)

// ---------------------------------------------------------------------------------------------
// EXIF
// ---------------------------------------------------------------------------------------------

@Composable
private fun ExifSheet(
    uiState: FameCamUiState,
    onDismiss: () -> Unit
) {
    val photo = uiState.activePhoto
    val rows: List<Pair<String, String>>
    val title: String
    val subtitle: String

    if (photo != null) {
        val simLabel = uiState.allFilmSimulations
            .firstOrNull { it.id == (photo.presetId ?: photo.filmId) }?.label ?: "Film"
        title = "Frame Info"
        subtitle = photo.title
        rows = listOf(
            "Film" to "${photo.code} $simLabel",
            "Mode" to photo.mode.label,
            "Lens" to photo.lensLabel,
            "Aperture" to photo.aperture,
            "Shutter" to photo.shutter,
            "ISO" to photo.iso,
            "White balance" to "${photo.wbKelvin}K",
            "Exposure comp." to Formatters.formatEv(photo.ev),
            "Autofocus" to photo.afMode.label,
            "Focus peaking" to if (photo.focusPeaking > 0) "${photo.focusPeaking}%" else "Off",
            "Metering" to photo.metering.label,
            "Guide" to photo.guide.label,
            "Optics" to photo.optics.label,
            "Aspect" to photo.aspect.label,
            "Format" to photo.format.label,
            "Size" to "${photo.width} × ${photo.height}",
            "Captured" to Formatters.formatTimestamp(photo.timestampMillis),
            "Recipe" to Formatters.recipeSummary(photo.recipe, photo.code)
        )
    } else {
        val pro = uiState.proTools
        title = "Camera Info"
        subtitle = "Current viewfinder setup"
        rows = listOf(
            "Film" to "${uiState.activeSimulation.code} ${uiState.activeSimulation.label}",
            "Mode" to uiState.captureMode.label,
            "Lens" to uiState.focalLengthLabel,
            "Aperture" to String.format(Locale.US, "f/%.1f", uiState.aperture),
            "Shutter" to if (pro.shutterAuto) "Auto" else SHUTTER_STEPS[uiState.shutterIdx.coerceIn(SHUTTER_STEPS.indices)],
            "ISO" to if (pro.isoAuto) "Auto" else ISO_STEPS[uiState.isoIdx.coerceIn(ISO_STEPS.indices)].toString(),
            "White balance" to "${pro.wbKelvin}K",
            "Exposure comp." to Formatters.formatEv(uiState.ev),
            "Autofocus" to pro.afMode.label,
            "Metering" to pro.metering.label,
            "Guide" to pro.guide.label,
            "Optics" to uiState.activeOptics.label,
            "Aspect" to uiState.aspectRatio.label,
            "Format" to uiState.settings.captureFormat.label,
            "Recipe" to Formatters.recipeSummary(uiState.activeRecipe, uiState.activeSimulation.code)
        )
    }

    FameSheet(onDismiss = onDismiss) {
        SheetTitle(title = title, subtitle = subtitle, onClose = onDismiss)

        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(FameColors.PaperSurface)
                .border(1.dp, FameColors.PaperBorder, shape)
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            rows.forEachIndexed { index, (key, value) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = key.uppercase(),
                        style = FameMono.caption,
                        color = FameColors.InkMuted,
                        modifier = Modifier.width(112.dp)
                    )
                    Text(
                        text = value,
                        style = FameMono.telemetry.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = FameColors.InkPrimary,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End
                    )
                }
                if (index != rows.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(FameColors.PaperBorder)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Save Pro Setup
// ---------------------------------------------------------------------------------------------

@Composable
private fun SaveProSetupDialog(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    onDismiss: () -> Unit
) {
    val pro = uiState.proTools
    var name by remember { mutableStateOf("") }

    val pills = buildList {
        add(pro.guide.label)
        add("Mask ${pro.aspectMask.label}")
        add(pro.metering.label)
        add(pro.afMode.label)
        add("${pro.wbKelvin}K")
        add(pro.histogramMode.label)
        add(if (pro.isoAuto) "ISO Auto" else "ISO ${ISO_STEPS[uiState.isoIdx.coerceIn(ISO_STEPS.indices)]}")
        add(if (pro.shutterAuto) "Shutter Auto" else SHUTTER_STEPS[uiState.shutterIdx.coerceIn(SHUTTER_STEPS.indices)])
        if (pro.focusPeaking) add("Peaking")
        if (pro.zebra) add("Zebra")
        if (pro.virtualHorizon) add("Horizon")
        if (pro.aebShots > 0) add("AEB ×${pro.aebShots}")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FameColors.PaperSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column {
                Text(text = "Save Pro Setup", style = FameTypography.titleSerif, color = FameColors.InkPrimary)
                Text(text = "Snapshot of every pro tool", style = FameMono.caption, color = FameColors.InkMuted)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pills.forEachIndexed { index, pill -> SummaryPill(pill, highlighted = index == 0) }
                }
                FameTextField(
                    value = name,
                    onValueChange = { if (it.length <= MAX_RECIPE_NAME) name = it },
                    label = "Setup Name",
                    placeholder = "Street Portrait",
                    error = uiState.saveProSetupError,
                    counter = "${name.length}/$MAX_RECIPE_NAME",
                    capitalization = KeyboardCapitalization.Words
                )
            }
        },
        confirmButton = {
            CoralButton(
                text = "Save Setup",
                height = 44.dp,
                onClick = { onIntent(FameCamIntent.SaveNewProSetup(name)) }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", style = FameTypography.button, color = FameColors.InkSecondary)
            }
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Delete photo
// ---------------------------------------------------------------------------------------------

@Composable
private fun DeletePhotoDialog(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FameColors.PaperSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Delete from Film Roll?",
                style = FameTypography.titleSerif.copy(fontSize = 24.sp, lineHeight = 30.sp),
                color = FameColors.InkPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                uiState.activePhoto?.let { photo ->
                    Text(
                        text = photo.title,
                        style = FameMono.readout.copy(fontSize = 14.sp),
                        color = FameColors.InkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "The frame and its ungraded original will be removed. This can't be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FameColors.InkSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onIntent(FameCamIntent.ConfirmDeleteActivePhoto) },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FameColors.DangerRed,
                    contentColor = Color.White
                ),
                modifier = Modifier.height(44.dp)
            ) {
                Text(text = "Delete", style = FameTypography.button)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", style = FameTypography.button, color = FameColors.InkSecondary)
            }
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Shared primitives
// ---------------------------------------------------------------------------------------------

@Composable
private fun FameSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = FameColors.PaperCanvas,
        contentColor = FameColors.InkPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(FameColors.PaperOutline)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String?, onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = FameTypography.titleSerif, color = FameColors.InkPrimary)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = FameMono.telemetry,
                    color = FameColors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(FameColors.PaperSurface)
                .border(1.dp, FameColors.PaperBorder, CircleShape)
                .clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close",
                tint = FameColors.InkPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text = text, style = FameTypography.sectionLabel, color = FameColors.InkMuted)
}

@Composable
private fun GroupCard(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(label)
        val shape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(FameColors.PaperSurface)
                .border(1.dp, FameColors.PaperBorder, shape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) FameColors.InkPrimary else FameColors.InkMuted
            )
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = FameColors.InkMuted)
            }
        }
        Switch(checked = checked, onCheckedChange = onChecked, enabled = enabled, colors = fameSwitchColors())
    }
}

@Composable
private fun fameSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = FameColors.AccentCoral,
    checkedBorderColor = FameColors.AccentCoral,
    uncheckedThumbColor = FameColors.PaperSurface,
    uncheckedTrackColor = FameColors.PaperOutline,
    uncheckedBorderColor = FameColors.PaperOutline,
    disabledCheckedThumbColor = Color.White,
    disabledCheckedTrackColor = FameColors.AccentCoral.copy(alpha = 0.5f),
    disabledCheckedBorderColor = Color.Transparent
)

@Composable
private fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    val trackShape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(FameColors.PaperTonal)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(trackShape)
                    .background(if (isSelected) FameColors.InkPrimary else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = FameTypography.chip,
                    color = if (isSelected) FameColors.PaperCanvas else FameColors.InkSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun <T> ChoiceChips(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val shape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(shape)
                    .background(if (isSelected) FameColors.AccentCoralSoft else FameColors.PaperCanvas)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) FameColors.AccentCoral else FameColors.PaperBorder,
                        shape = shape
                    )
                    .clickable(role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = FameTypography.chip,
                    color = if (isSelected) FameColors.AccentCoralStrong else FameColors.InkSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SummaryPill(text: String, highlighted: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (highlighted) FameColors.AccentCoralSoft else FameColors.PaperTonal)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = FameMono.telemetry.copy(fontSize = 10.sp, lineHeight = 13.sp),
            color = if (highlighted) FameColors.AccentCoralStrong else FameColors.InkSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun AppliedPill(text: String) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(50))
            .background(FameColors.PaperTonal)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            tint = FameColors.InkSecondary,
            modifier = Modifier.size(14.dp)
        )
        Text(text = text, style = FameTypography.chip, color = FameColors.InkSecondary, maxLines = 1)
    }
}

@Composable
private fun CoralButton(
    text: String,
    onClick: () -> Unit,
    height: androidx.compose.ui.unit.Dp = 36.dp
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = FameColors.AccentCoral,
            contentColor = FameColors.PaperSurface
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        modifier = Modifier.height(height)
    ) {
        Text(text = text, style = FameTypography.chip.copy(fontSize = 13.sp), maxLines = 1)
    }
}

@Composable
private fun OutlinedPillButton(
    text: String,
    onClick: () -> Unit,
    color: Color = FameColors.InkPrimary
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (color == FameColors.InkPrimary) FameColors.PaperOutline else color),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        modifier = Modifier.height(36.dp)
    ) {
        Text(text = text, style = FameTypography.chip, maxLines = 1)
    }
}

@Composable
private fun FameTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    error: String?,
    counter: String,
    capitalization: KeyboardCapitalization,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        isError = error != null,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        supportingText = { Text(text = error ?: counter, style = FameMono.caption) },
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(capitalization = capitalization),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = FameColors.InkPrimary,
            unfocusedTextColor = FameColors.InkPrimary,
            focusedContainerColor = FameColors.PaperSurface,
            unfocusedContainerColor = FameColors.PaperSurface,
            errorContainerColor = FameColors.PaperSurface,
            cursorColor = FameColors.AccentCoral,
            errorCursorColor = FameColors.DangerRed,
            focusedBorderColor = FameColors.AccentCoral,
            unfocusedBorderColor = FameColors.PaperOutline,
            errorBorderColor = FameColors.DangerRed,
            focusedLabelColor = FameColors.AccentCoralStrong,
            unfocusedLabelColor = FameColors.InkMuted,
            errorLabelColor = FameColors.DangerRed,
            focusedPlaceholderColor = FameColors.PaperOutline,
            unfocusedPlaceholderColor = FameColors.PaperOutline,
            focusedSupportingTextColor = FameColors.InkMuted,
            unfocusedSupportingTextColor = FameColors.InkMuted,
            errorSupportingTextColor = FameColors.DangerRed
        )
    )
}
