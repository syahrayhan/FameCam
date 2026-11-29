@file:OptIn(ExperimentalLayoutApi::class)

package com.example.famecam.presentation.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.famecam.core.util.Formatters
import com.example.famecam.data.imaging.FilmImageProcessor
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.presentation.ActiveDialog
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import com.example.famecam.ui.theme.FameTypography
import java.io.File
import kotlin.math.roundToInt

/** Non-destructive darkroom: framed photo, optical metadata and a live film/LUT recipe editor. */
@Composable
fun PhotoDetailScreen(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val photo = uiState.activePhoto

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FameColors.PaperCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (photo == null) {
            // Transient state while navigating away (or if the frame was removed).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                DetailIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    description = "Back to Film Roll",
                    onClick = { onIntent(FameCamIntent.BackToFilmRoll) }
                )
            }
        } else {
            DetailHeader(photo = photo, onIntent = onIntent)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                DarkroomPhotoCard(photo = photo, uiState = uiState, onIntent = onIntent)
                OpticalMetadataCard(photo = photo, uiState = uiState)
                RecipeEditorCard(uiState = uiState, onIntent = onIntent)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Header
// ---------------------------------------------------------------------------------------------

@Composable
private fun DetailHeader(
    photo: FilmPhoto,
    onIntent: (FameCamIntent) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DetailIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            description = "Back to Film Roll",
            onClick = { onIntent(FameCamIntent.BackToFilmRoll) }
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = photo.title,
                style = FameTypography.titleSerif.copy(fontSize = 20.sp, lineHeight = 24.sp),
                color = FameColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = Formatters.formatTimestamp(photo.timestampMillis),
                style = FameMono.telemetry,
                color = FameColors.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        DetailIconButton(
            icon = if (photo.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            description = if (photo.favorite) "Remove from favorites" else "Add to favorites",
            tint = if (photo.favorite) FameColors.AccentCoral else FameColors.InkPrimary,
            size = 40.dp,
            onClick = { onIntent(FameCamIntent.TogglePhotoFavorite(photo.id)) }
        )
        DetailIconButton(
            icon = Icons.Rounded.Share,
            description = "Share",
            size = 40.dp,
            onClick = { onIntent(FameCamIntent.ShareActivePhoto) }
        )
        DetailIconButton(
            icon = Icons.Rounded.Info,
            description = "Photo info",
            size = 40.dp,
            onClick = { onIntent(FameCamIntent.OpenDialog(ActiveDialog.EXIF)) }
        )
        DetailIconButton(
            icon = Icons.Rounded.Delete,
            description = "Delete",
            tint = FameColors.DangerRed,
            size = 40.dp,
            onClick = { onIntent(FameCamIntent.RequestDeleteActivePhoto) }
        )
    }
}

@Composable
private fun DetailIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color = FameColors.InkPrimary,
    size: androidx.compose.ui.unit.Dp = 44.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(FameColors.PaperSurface)
            .border(1.dp, FameColors.PaperBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Framed darkroom photo card
// ---------------------------------------------------------------------------------------------

private val FrostedScrim = Color(0xB3141418)

@Composable
private fun DarkroomPhotoCard(
    photo: FilmPhoto,
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit
) {
    val currentOnIntent by rememberUpdatedState(onIntent)
    val grade = uiState.draftGrade
    val comparing = uiState.isComparingOriginal
    val originalPath = photo.originalPath

    // Live preview grades the *ungraded original*; without one we can only show the rendered JPEG.
    val hasOriginal = originalPath != null
    val liveGrade = if (hasOriginal && !comparing) grade else null
    val showLivePreview = liveGrade != null
    val model: Any = if (hasOriginal && (comparing || grade != null)) File(originalPath) else photo.renderedUri

    val colorFilter = remember(liveGrade) {
        liveGrade?.let {
            ColorFilter.colorMatrix(ColorMatrix(FilmImageProcessor.buildColorMatrixValues(it)))
        }
    }

    val frameRatio = if (photo.width > 0 && photo.height > 0) {
        (photo.width.toFloat() / photo.height.toFloat()).coerceIn(0.5f, 2f)
    } else {
        0.78f
    }

    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FameColors.PaperSurface)
            .border(1.dp, FameColors.PaperBorder, shape)
            .padding(10.dp)
    ) {
        val photoShape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(frameRatio)
                .clip(photoShape)
                .background(FameColors.PaperTonal)
        ) {
            AsyncImage(
                model = model,
                contentDescription = photo.title,
                contentScale = ContentScale.Crop,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )

            // Live vignette so the Vignette slider reads on the preview too.
            if (liveGrade != null && liveGrade.vignetteAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                0.55f to Color.Transparent,
                                1f to Color.Black.copy(alpha = (liveGrade.vignetteAlpha * 1.4f).coerceAtMost(0.85f))
                            )
                        )
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(FrostedScrim)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = when {
                        comparing -> "ORIGINAL"
                        showLivePreview -> "LIVE PREVIEW"
                        else -> "${photo.code} · DEVELOPED"
                    },
                    style = FameMono.badge,
                    color = FameColors.InkInverse
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (comparing) FameColors.AccentCoral else FrostedScrim)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                currentOnIntent(FameCamIntent.SetCompareOriginal(true))
                                tryAwaitRelease()
                                currentOnIntent(FameCamIntent.SetCompareOriginal(false))
                            }
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    text = if (comparing) "Showing original" else "Hold to compare original",
                    style = FameTypography.chip,
                    color = FameColors.InkInverse,
                    maxLines = 1
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Optical metadata
// ---------------------------------------------------------------------------------------------

@Composable
private fun OpticalMetadataCard(
    photo: FilmPhoto,
    uiState: FameCamUiState
) {
    val simLabel = uiState.allFilmSimulations
        .firstOrNull { it.id == (photo.presetId ?: photo.filmId) }?.label
        ?: uiState.allFilmSimulations.firstOrNull { it.id == photo.filmId }?.label
        ?: "Film"

    EditorialCard {
        SectionLabel("OPTICAL METADATA")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetaCell("Lens", photo.lensLabel, Modifier.weight(1f))
            MetaCell("Aperture", photo.aperture, Modifier.weight(1f))
            MetaCell("Shutter", photo.shutter, Modifier.weight(1f))
            MetaCell("ISO", photo.iso, Modifier.weight(1f))
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfoPill("${photo.code} $simLabel", highlighted = true)
            InfoPill(photo.optics.label)
            InfoPill("${photo.mode.label} mode")
            InfoPill(Formatters.recipeSummary(photo.recipe))
        }
    }
}

@Composable
private fun MetaCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(FameColors.PaperWarm)
            .border(1.dp, FameColors.PaperBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = FameMono.caption,
            color = FameColors.InkMuted,
            maxLines = 1
        )
        Text(
            text = value,
            style = FameMono.readout.copy(fontSize = 13.sp, lineHeight = 16.sp),
            color = FameColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InfoPill(text: String, highlighted: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (highlighted) FameColors.AccentCoralSoft else FameColors.PaperTonal)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = FameMono.telemetry,
            color = if (highlighted) FameColors.AccentCoralStrong else FameColors.InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Film & LUT recipe editor
// ---------------------------------------------------------------------------------------------

private class RecipeSlider(
    val label: String,
    val min: Int,
    val max: Int,
    val signed: Boolean,
    val get: (FilmRecipe) -> Int,
    val set: (FilmRecipe, Int) -> FilmRecipe
)

private val RECIPE_SLIDERS: List<RecipeSlider> = listOf(
    RecipeSlider("LUT Strength", 0, 100, false, { it.lut }, { r, v -> r.copy(lut = v) }),
    RecipeSlider("Dreamy Bloom", 0, 100, false, { it.bloom }, { r, v -> r.copy(bloom = v) }),
    RecipeSlider("Film Grain", 0, 100, false, { it.grain }, { r, v -> r.copy(grain = v) }),
    RecipeSlider("Shadow Fade", 0, 100, false, { it.fade }, { r, v -> r.copy(fade = v) }),
    RecipeSlider("Vignette", 0, 100, false, { it.vignette }, { r, v -> r.copy(vignette = v) }),
    RecipeSlider("Exposure", -50, 50, true, { it.exposure }, { r, v -> r.copy(exposure = v) }),
    RecipeSlider("Contrast", -50, 50, true, { it.contrast }, { r, v -> r.copy(contrast = v) }),
    RecipeSlider("Warmth (WB)", -50, 50, true, { it.warmth }, { r, v -> r.copy(warmth = v) }),
    RecipeSlider("Saturation", -50, 50, true, { it.saturation }, { r, v -> r.copy(saturation = v) })
)

@Composable
private fun RecipeEditorCard(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit
) {
    val draft = uiState.draftRecipe
    val selectedId = uiState.draftPresetId ?: uiState.draftFilmId
    val isDirty = uiState.isDraftDirty
    val isSaving = uiState.isSavingEdit

    EditorialCard {
        // Title + status
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Film & LUT Recipe",
                    style = FameTypography.titleSerif.copy(fontSize = 22.sp, lineHeight = 28.sp),
                    color = FameColors.InkPrimary
                )
                Text(
                    text = "Non-destructive · original kept",
                    style = FameMono.caption,
                    color = FameColors.InkMuted
                )
            }
            StatusBadge(isDirty = isDirty)
        }

        // Base film strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SectionLabel("BASE FILM")
            TextButton(
                onClick = { onIntent(FameCamIntent.OpenDialog(ActiveDialog.RECIPE_BOOK)) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text(
                    text = "Recipe Book",
                    style = FameTypography.chip,
                    color = FameColors.AccentCoralStrong
                )
            }
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
        ) {
            items(items = uiState.allFilmSimulations, key = { it.id }) { sim ->
                FilmTile(
                    sim = sim,
                    selected = sim.id == selectedId,
                    onClick = { onIntent(FameCamIntent.SelectDraftFilmSimulation(sim.id)) }
                )
            }
        }

        if (draft != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RECIPE_SLIDERS.forEach { spec ->
                    RecipeSliderRow(
                        spec = spec,
                        recipe = draft,
                        onChange = { value ->
                            if (value != spec.get(draft)) {
                                onIntent(FameCamIntent.UpdateDraftRecipe { spec.set(it, value) })
                            }
                        }
                    )
                }
            }
        }

        // Reset / Save
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onIntent(FameCamIntent.ResetDraftRecipe) },
                enabled = isDirty && !isSaving,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, FameColors.PaperOutline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = FameColors.InkPrimary),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(text = "Reset", style = FameTypography.button)
            }
            Button(
                onClick = { onIntent(FameCamIntent.SaveDraftToPhoto) },
                enabled = isDirty && !isSaving,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FameColors.AccentCoral,
                    contentColor = FameColors.PaperSurface,
                    disabledContainerColor = FameColors.PaperTonal,
                    disabledContentColor = FameColors.InkMuted
                ),
                modifier = Modifier
                    .weight(1.6f)
                    .height(48.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = FameColors.PaperSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "Developing…", style = FameTypography.button)
                } else {
                    Text(text = "Save Changes", style = FameTypography.button)
                }
            }
        }

        // Reuse in viewfinder
        val reuseShape = RoundedCornerShape(14.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(reuseShape)
                .background(FameColors.PaperWarm)
                .border(1.dp, FameColors.PaperBorder, reuseShape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Reuse in Viewfinder",
                        style = MaterialTheme.typography.titleSmall,
                        color = FameColors.InkPrimary
                    )
                    Text(
                        text = Formatters.recipeSummary(draft, uiState.draftSimulation?.code),
                        style = FameMono.caption,
                        color = FameColors.InkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE, fromViewfinder = false))
                    },
                    enabled = draft != null,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, FameColors.AccentCoral),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = FameColors.AccentCoralStrong),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text(text = "Save Recipe", style = FameTypography.chip)
                }
            }

            if (uiState.draftPresetId != null) {
                TextButton(
                    onClick = { onIntent(FameCamIntent.UpdateActiveCustomRecipeFromDraft) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = "Update current saved recipe",
                        style = FameTypography.chip,
                        color = FameColors.AccentCoralStrong
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(isDirty: Boolean) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (isDirty) FameColors.AccentCoralSoft else FameColors.PaperTonal)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = if (isDirty) "Unsaved edits" else "Saved",
            style = FameMono.badge,
            color = if (isDirty) FameColors.AccentCoralStrong else FameColors.InkSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun FilmTile(
    sim: FilmSimulation,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .width(86.dp)
            .clip(shape)
            .background(if (selected) FameColors.AccentCoralSoft else FameColors.PaperSurface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) FameColors.AccentCoral else FameColors.PaperBorder,
                shape = shape
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 70.dp, height = 44.dp)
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
        Text(
            text = sim.label,
            style = FameTypography.chip.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = FameColors.InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecipeSliderRow(
    spec: RecipeSlider,
    recipe: FilmRecipe,
    onChange: (Int) -> Unit
) {
    val value = spec.get(recipe)
    // Mono stocks ship with Saturation -100; widen the range so the thumb never clamps.
    val min = minOf(spec.min, value)
    val max = maxOf(spec.max, value)

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = spec.label,
                style = MaterialTheme.typography.bodyMedium,
                color = FameColors.InkSecondary
            )
            Text(
                text = if (spec.signed) Formatters.signed(value) else value.toString(),
                style = FameMono.readout.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                color = FameColors.InkPrimary
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = min.toFloat()..max.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = FameColors.AccentCoral,
                activeTrackColor = FameColors.AccentCoral,
                inactiveTrackColor = FameColors.PaperBorder
            )
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Shared editorial primitives
// ---------------------------------------------------------------------------------------------

@Composable
private fun EditorialCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FameColors.PaperSurface)
            .border(1.dp, FameColors.PaperBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        content()
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = FameTypography.sectionLabel,
        color = FameColors.InkMuted
    )
}
