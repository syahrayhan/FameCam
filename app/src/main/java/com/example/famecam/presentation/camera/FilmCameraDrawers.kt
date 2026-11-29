package com.example.famecam.presentation.camera

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.famecam.domain.model.AfMode
import com.example.famecam.domain.model.AspectMaskOption
import com.example.famecam.domain.model.CompositionGuide
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.GUIDE_COLOR_DEFAULT
import com.example.famecam.domain.model.HistogramMode
import com.example.famecam.domain.model.ISO_STEPS
import com.example.famecam.domain.model.MeteringMode
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.domain.model.PEAK_COLORS
import com.example.famecam.domain.model.ProToolTab
import com.example.famecam.domain.model.ProToolsConfig
import com.example.famecam.domain.model.SHUTTER_STEPS
import com.example.famecam.domain.model.WB_STEPS
import com.example.famecam.domain.model.WbPreset
import com.example.famecam.presentation.ActiveDialog
import com.example.famecam.presentation.CameraDrawer
import com.example.famecam.presentation.EV_STEPS
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.presentation.ManualParamTab
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import com.example.famecam.ui.theme.FameTypography
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Drawers float over the viewfinder, so they are capped to keep the preview visible. */
private val DrawerMaxHeight: Dp = 230.dp
private val DrawerShape = RoundedCornerShape(26.dp)

/**
 * Floating frosted-obsidian drawers that sit between the HUD and the bottom dock:
 * the EV quick pill, the Films / Recipe / Dreamy / Portrait / Manual drawers and the Pro Tools panel.
 *
 * The VM keeps [FameCamUiState.activeDrawer] and [FameCamUiState.isProToolsOpen] mutually
 * exclusive; this composable simply renders whichever is open, bottom-anchored so it grows upward
 * from the dock. Empty areas do not consume touches, so the viewfinder stays tappable.
 */
@Composable
fun FilmCameraDrawers(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val drawer = uiState.activeDrawer
    // Keep the last open drawer around so its content stays visible while it animates out.
    var lastDrawer by remember { mutableStateOf(CameraDrawer.FILMS) }
    SideEffect { if (drawer != CameraDrawer.NONE) lastDrawer = drawer }
    val shownDrawer = if (drawer != CameraDrawer.NONE) drawer else lastDrawer

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(
            visible = uiState.isEvBarVisible,
            enter = fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 2 }
        ) {
            EvQuickPill(ev = uiState.ev, onIntent = onIntent)
        }

        AnimatedVisibility(
            visible = uiState.isProToolsOpen,
            enter = fadeIn(tween(180)) + slideInVertically(tween(260)) { it / 3 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(220)) { it / 3 }
        ) {
            DrawerSurface {
                ProToolsPanel(uiState = uiState, onIntent = onIntent)
            }
        }

        AnimatedVisibility(
            visible = drawer != CameraDrawer.NONE && !uiState.isProToolsOpen,
            enter = fadeIn(tween(180)) + slideInVertically(tween(260)) { it / 3 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(220)) { it / 3 }
        ) {
            DrawerSurface {
                Crossfade(targetState = shownDrawer, animationSpec = tween(160), label = "drawerContent") { d ->
                    Column {
                        when (d) {
                            CameraDrawer.FILMS -> FilmsDrawer(uiState, onIntent)
                            CameraDrawer.RECIPE -> RecipeDrawer(uiState, onIntent)
                            CameraDrawer.DREAMY -> DreamyDrawer(uiState, onIntent)
                            CameraDrawer.PORTRAIT -> PortraitDrawer(uiState, onIntent)
                            CameraDrawer.MANUAL -> ManualDrawer(uiState, onIntent)
                            CameraDrawer.NONE -> Unit
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// Shared surfaces
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun DrawerSurface(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(220))
            .heightIn(max = DrawerMaxHeight)
            .filmGlass(shape = DrawerShape)
            .padding(top = 10.dp, bottom = 8.dp),
        content = content
    )
}

@Composable
private fun CtaButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Box(
        modifier = modifier
            .heightIn(min = FilmMinTouch)
            .filmPressable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(FameColors.SunsetCtaBrush)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Text(text = label, style = FameTypography.chip, color = Color.White, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun DrawerHeaderRow(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

private fun signed(value: Int): String = if (value > 0) "+$value" else value.toString()

// ─────────────────────────────────────────────────────────────────────────────────────────────
// EV quick pill
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun EvQuickPill(ev: Float, onIntent: (FameCamIntent) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .filmGlass(shape = RoundedCornerShape(26.dp))
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.WbSunny,
            contentDescription = null,
            tint = FameColors.SunsetEnd,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text("EV", style = FameMono.badge, color = FameColors.InkInverseMuted, maxLines = 1)
        FilmSlider(
            value = ev,
            onValueChange = { onIntent(FameCamIntent.SetEv(((it * 3f).roundToInt() / 3f))) },
            valueRange = -3f..3f,
            steps = 18,
            description = "Exposure compensation",
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        )
        Text(
            text = if (abs(ev) < 0.01f) "0.0" else String.format(Locale.US, "%+.1f", ev),
            style = FameMono.readout,
            color = if (abs(ev) < 0.01f) FameColors.InkInverseMuted else FameColors.SunsetEnd,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(42.dp)
        )
        FilmChip(
            label = "0",
            selected = abs(ev) < 0.01f,
            onClick = { onIntent(FameCamIntent.ResetEv) },
            mono = true,
            horizontalPadding = 8.dp
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// FILMS
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.FilmsDrawer(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val active = uiState.activeSimulation
    val sims = uiState.allFilmSimulations

    DrawerHeaderRow {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = FameColors.InkInverseSubtle, letterSpacing = 1.2.sp)) { append("FILM & LUT") }
                withStyle(SpanStyle(color = FameColors.InkInverseSubtle)) { append("  ·  ") }
                withStyle(SpanStyle(color = FameColors.InkInverse, fontWeight = FontWeight.SemiBold)) { append(active.label) }
            },
            style = FameTypography.chip.copy(fontSize = 11.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        FilmChip(
            label = "Recipe Book (${uiState.customRecipes.size})",
            selected = false,
            onClick = { onIntent(FameCamIntent.OpenDialog(ActiveDialog.RECIPE_BOOK)) },
            textStyle = FameTypography.chip.copy(fontSize = 11.sp)
        )
    }

    val listState = rememberLazyListState()
    val activeIndex = sims.indexOfFirst { it.id == active.id }
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp)
    ) {
        items(sims, key = { it.id }) { sim ->
            FilmStockCard(
                sim = sim,
                selected = sim.id == active.id,
                onClick = { onIntent(FameCamIntent.SelectFilmSimulation(sim.id)) }
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilmSectionLabel("Glass")
        OpticalGlass.entries.forEach { glass ->
            FilmChip(
                label = glass.label,
                selected = uiState.activeOptics == glass,
                onClick = { onIntent(FameCamIntent.SelectOptics(glass)) }
            )
        }
    }
}

/** Film canister card: 2-letter code, gradient swatch dot, stock label and a "Custom" tag. */
@Composable
private fun FilmStockCard(sim: FilmSimulation, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val swatch = Brush.linearGradient(listOf(Color(sim.swatchStartHex), Color(sim.swatchEndHex)))
    Column(
        modifier = Modifier
            .width(86.dp)
            .filmPressable(pressedScale = 0.96f, onClick = onClick)
            .clip(shape)
            .background(if (selected) FameColors.AmberTint else Color(0x14FFFFFF))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) FameColors.PeachActiveBg else FameColors.GlassBorder,
                shape = shape
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) FameColors.PeachActiveBg else Color(0x24FFFFFF))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = sim.code,
                    style = FameMono.badge.copy(fontSize = 12.sp),
                    color = if (selected) FameColors.PeachActiveInk else FameColors.InkInverse,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(1.dp, Color(0x66FFFFFF), CircleShape)
            )
        }
        // Film-strip swatch; hosts the "Custom" tag for user recipes.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(swatch),
            contentAlignment = Alignment.Center
        ) {
            if (sim.isCustom) {
                Text(
                    text = "CUSTOM",
                    style = FameMono.badge.copy(fontSize = 7.5.sp, letterSpacing = 0.6.sp),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x99000000))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Text(
            text = sim.label,
            style = FameTypography.chip.copy(fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = 0.1.sp),
            color = if (selected) FameColors.PeachActiveBg else FameColors.InkInverseMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.heightIn(min = 24.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// RECIPE
// ─────────────────────────────────────────────────────────────────────────────────────────────

private class RecipeSlider(
    val label: String,
    val value: Int,
    val min: Int,
    val max: Int,
    val showSign: Boolean,
    val apply: (FilmRecipe, Int) -> FilmRecipe
)

@Composable
private fun ColumnScope.RecipeDrawer(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val sim = uiState.activeSimulation
    val r = uiState.activeRecipe

    DrawerHeaderRow {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(FameColors.PeachActiveBg)
                .padding(horizontal = 7.dp, vertical = 4.dp)
        ) {
            Text(
                text = sim.code,
                style = FameMono.badge.copy(fontSize = 12.sp),
                color = FameColors.PeachActiveInk,
                maxLines = 1,
                softWrap = false
            )
        }
        Text(
            text = sim.label,
            style = FameTypography.chip.copy(fontSize = 13.sp),
            color = FameColors.InkInverse,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        FilmChip(
            label = "Reset",
            selected = false,
            onClick = { onIntent(FameCamIntent.ResetCameraRecipe) },
            textStyle = FameTypography.chip.copy(fontSize = 11.sp)
        )
        CtaButton(
            label = "Save",
            icon = Icons.Rounded.BookmarkAdd,
            onClick = { onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_RECIPE, fromViewfinder = true)) }
        )
    }

    val specs = listOf(
        RecipeSlider("LUT", r.lut, 0, 100, false) { c, v -> c.copy(lut = v) },
        RecipeSlider("Bloom", r.bloom, 0, 100, false) { c, v -> c.copy(bloom = v) },
        RecipeSlider("Grain", r.grain, 0, 100, false) { c, v -> c.copy(grain = v) },
        RecipeSlider("Fade", r.fade, 0, 100, false) { c, v -> c.copy(fade = v) },
        RecipeSlider("Vignette", r.vignette, 0, 100, false) { c, v -> c.copy(vignette = v) },
        RecipeSlider("Exposure", r.exposure, -50, 50, true) { c, v -> c.copy(exposure = v) },
        RecipeSlider("Contrast", r.contrast, -50, 50, true) { c, v -> c.copy(contrast = v) },
        RecipeSlider("Warmth", r.warmth, -50, 50, true) { c, v -> c.copy(warmth = v) },
        RecipeSlider("Saturation", r.saturation, -100, 50, true) { c, v -> c.copy(saturation = v) }
    )

    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .padding(top = 2.dp)
    ) {
        specs.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                pair.forEach { spec ->
                    FilmLabeledSlider(
                        label = spec.label,
                        valueText = if (spec.showSign) signed(spec.value) else "${spec.value}%",
                        value = spec.value.toFloat(),
                        onValueChange = { f ->
                            val v = f.roundToInt().coerceIn(spec.min, spec.max)
                            if (v != spec.value) {
                                onIntent(FameCamIntent.UpdateCameraRecipe { current -> spec.apply(current, v) })
                            }
                        },
                        valueRange = spec.min.toFloat()..spec.max.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// DREAMY
// ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.DreamyDrawer(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        FilmLabeledSlider(
            label = "Dreamy optical render",
            valueText = "${uiState.dreamyIntensity}%",
            value = uiState.dreamyIntensity.toFloat(),
            onValueChange = { onIntent(FameCamIntent.SetDreamyIntensity(it.roundToInt())) },
            valueRange = 0f..100f
        )
        Text(
            text = "Soft-focus diffusion and warm highlight bloom on every frame. Pair with Warm Halation glass for a golden-hour glow.",
            style = FameTypography.chip.copy(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal),
            color = FameColors.InkInverseSubtle,
            modifier = Modifier.padding(bottom = 4.dp)
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// PORTRAIT
// ─────────────────────────────────────────────────────────────────────────────────────────────

private val PortraitApertures = listOf(1.4f, 2.0f, 2.8f, 4.0f, 5.6f, 8.0f)

@Composable
private fun ColumnScope.PortraitDrawer(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val f = uiState.aperture
    val bokeh = when {
        f <= 2.2f -> "Creamy bokeh"
        f <= 4.2f -> "Soft bokeh"
        else -> "Natural depth"
    }
    Column(
        modifier = Modifier.padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        FilmLabeledSlider(
            label = "Aperture depth · $bokeh",
            valueText = "f/${String.format(Locale.US, "%.1f", f)}",
            value = f.coerceIn(1.4f, 8f),
            onValueChange = { onIntent(FameCamIntent.SetAperture((it * 10f).roundToInt() / 10f)) },
            valueRange = 1.4f..8f
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PortraitApertures.forEach { stop ->
            FilmChip(
                label = "f/" + (if (stop % 1f == 0f) stop.toInt().toString() else stop.toString()),
                selected = abs(f - stop) < 0.05f,
                onClick = { onIntent(FameCamIntent.SetAperture(stop)) },
                mono = true
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// MANUAL
// ─────────────────────────────────────────────────────────────────────────────────────────────

private class ManualParam(val index: Int, val lastIndex: Int, val label: String, val isAuto: Boolean, val low: String, val high: String)

private fun manualParamFor(uiState: FameCamUiState): ManualParam {
    val pro = uiState.proTools
    return when (uiState.manualTab) {
        ManualParamTab.ISO -> {
            val i = uiState.isoIdx.coerceIn(ISO_STEPS.indices)
            ManualParam(i, ISO_STEPS.lastIndex, if (pro.isoAuto) "ISO Auto" else "ISO ${ISO_STEPS[i]}", pro.isoAuto, "${ISO_STEPS.first()}", "${ISO_STEPS.last()}")
        }
        ManualParamTab.SHUTTER -> {
            val i = uiState.shutterIdx.coerceIn(SHUTTER_STEPS.indices)
            ManualParam(i, SHUTTER_STEPS.lastIndex, if (pro.shutterAuto) "Shutter Auto" else SHUTTER_STEPS[i], pro.shutterAuto, SHUTTER_STEPS.first(), SHUTTER_STEPS.last())
        }
        ManualParamTab.WB -> {
            val i = uiState.wbIdx.coerceIn(WB_STEPS.indices)
            ManualParam(i, WB_STEPS.lastIndex, "${WB_STEPS[i]}K", pro.wbPreset == WbPreset.AUTO, "${WB_STEPS.first()}K", "${WB_STEPS.last()}K")
        }
        ManualParamTab.EV -> {
            val i = EV_STEPS.indices.minByOrNull { abs(EV_STEPS[it] - uiState.ev) } ?: 0
            val v = EV_STEPS[i]
            ManualParam(i, EV_STEPS.lastIndex, if (abs(v) < 0.01f) "0.0 EV" else String.format(Locale.US, "%+.1f EV", v), abs(uiState.ev) < 0.01f, "-2.0", "+2.0")
        }
    }
}

@Composable
private fun ColumnScope.ManualDrawer(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val param = manualParamFor(uiState)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ManualParamTab.entries.forEach { tab ->
            FilmChip(
                label = tab.label,
                selected = uiState.manualTab == tab,
                onClick = { onIntent(FameCamIntent.SelectManualTab(tab)) }
            )
        }
    }

    DrawerHeaderRow {
        Text(
            text = param.label,
            style = FameMono.readout,
            color = FameColors.SunsetEnd,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f)
        )
        FilmChip(
            label = "Auto",
            selected = param.isAuto,
            onClick = { onIntent(FameCamIntent.ResetManualParamAuto) }
        )
    }
    Column(modifier = Modifier.padding(horizontal = 14.dp)) {
        FilmSlider(
            value = param.index.toFloat(),
            onValueChange = { onIntent(FameCamIntent.UpdateManualParamValue(it.roundToInt())) },
            valueRange = 0f..param.lastIndex.toFloat(),
            steps = param.lastIndex,
            description = uiState.manualTab.label,
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(param.low, style = FameMono.caption, color = FameColors.InkInverseSubtle, maxLines = 1, modifier = Modifier.weight(1f))
            Text(param.high, style = FameMono.caption, color = FameColors.InkInverseSubtle, maxLines = 1)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────
// PRO TOOLS
// ─────────────────────────────────────────────────────────────────────────────────────────────

private val GuideColors: List<Long> = listOf(
    GUIDE_COLOR_DEFAULT, 0xFFFFFFFFL, 0xFF60A5FAL, 0xFF4ADE80L, 0xFFFF5F5FL, 0xFFFF7E5FL
)

@Composable
private fun ColumnScope.ProToolsPanel(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val tab = uiState.proToolTab
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(ProToolTab.entries, key = { it.name }) { t ->
            FilmChip(
                label = t.label,
                selected = t == tab,
                onClick = { onIntent(FameCamIntent.SelectProToolTab(t)) }
            )
        }
    }

    Box(modifier = Modifier.weight(1f, fill = false)) {
        Crossfade(targetState = tab, animationSpec = tween(160), label = "proTab") { current ->
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp)
            ) {
                when (current) {
                    ProToolTab.COMPOSE -> ComposeTab(uiState.proTools, onIntent)
                    ProToolTab.EXPOSURE -> ExposureTab(uiState, onIntent)
                    ProToolTab.FOCUS -> FocusTab(uiState, onIntent)
                    ProToolTab.LIGHT -> LightTab(uiState.proTools, onIntent)
                    ProToolTab.LEVEL -> LevelTab(uiState, onIntent)
                    ProToolTab.CAPTURE -> CaptureTab(uiState.proTools, onIntent)
                    ProToolTab.SETUPS -> SetupsTab(uiState, onIntent)
                }
            }
        }
    }
}

private fun pro(onIntent: (FameCamIntent) -> Unit, transform: (ProToolsConfig) -> ProToolsConfig) =
    onIntent(FameCamIntent.UpdateProTools(transform))

@Composable
private fun ProGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        FilmSectionLabel(title)
        content()
    }
}

@Composable
private fun ChipScroller(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun ColorSwatches(colors: List<Long>, selected: Long, onSelect: (Long) -> Unit) {
    ChipScroller {
        colors.forEach { hex ->
            val isSelected = hex == selected
            Box(
                modifier = Modifier
                    .size(FilmMinTouch)
                    .filmPressable(onClick = { onSelect(hex) }),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(hex))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) FameColors.PeachActiveBg else FameColors.GlassBorderHighlight,
                            shape = CircleShape
                        )
                )
            }
        }
    }
}

// ── Compose ──────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.ComposeTab(p: ProToolsConfig, onIntent: (FameCamIntent) -> Unit) {
    ProGroup("Composition guide") {
        ChipScroller {
            CompositionGuide.entries.forEach { g ->
                FilmChip(g.label, p.guide == g, { pro(onIntent) { it.copy(guide = g) } })
            }
        }
        ChipScroller {
            FilmChip("Flip H", p.guideFlipH, { pro(onIntent) { it.copy(guideFlipH = !it.guideFlipH) } })
            FilmChip("Flip V", p.guideFlipV, { pro(onIntent) { it.copy(guideFlipV = !it.guideFlipV) } })
            FilmChip("Flip ◢", p.guideFlipDiag, { pro(onIntent) { it.copy(guideFlipDiag = !it.guideFlipDiag) } })
        }
    }
    ProGroup("Guide color") {
        ColorSwatches(GuideColors, p.guideColorHex) { hex -> pro(onIntent) { it.copy(guideColorHex = hex) } }
        FilmLabeledSlider(
            label = "Opacity",
            valueText = "${(p.guideOpacity * 100).roundToInt()}%",
            value = p.guideOpacity,
            onValueChange = { v -> pro(onIntent) { it.copy(guideOpacity = (v * 100).roundToInt() / 100f) } },
            valueRange = 0.2f..1f
        )
    }
    ProGroup("Aspect mask") {
        ChipScroller {
            AspectMaskOption.entries.forEach { m ->
                FilmChip(m.label, p.aspectMask == m, { pro(onIntent) { it.copy(aspectMask = m) } }, mono = true)
            }
        }
    }
}

// ── Exposure ─────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.ExposureTab(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val p = uiState.proTools
    val caps = uiState.capabilities
    if (!caps.supportsManualSensor) {
        Text(
            text = "Device camera uses auto-exposure hardware · manual ISO/Shutter simulated in grade.",
            style = MaterialTheme.typography.bodySmall,
            color = FameColors.WarningAmber
        )
    }
    FilmToggleRow("Auto ISO", p.isoAuto, { v -> pro(onIntent) { it.copy(isoAuto = v) } }, caption = "Sensor picks sensitivity")
    FilmToggleRow("Auto shutter", p.shutterAuto, { v -> pro(onIntent) { it.copy(shutterAuto = v) } }, caption = "Camera picks shutter speed")
    FilmToggleRow("AE / AF lock", p.aeAfLock, { v -> pro(onIntent) { it.copy(aeAfLock = v) } }, caption = "Hold exposure and focus")
    ProGroup("Metering") {
        ChipScroller {
            MeteringMode.entries.forEach { m ->
                FilmChip(m.label, p.metering == m, { pro(onIntent) { it.copy(metering = m) } })
            }
        }
    }
    FilmToggleRow("Split metering", p.splitMetering, { v -> pro(onIntent) { it.copy(splitMetering = v) } }, caption = "Drag F (focus) and M (meter) independently")
    ProGroup(if (caps.isHistogramSupported) "Histogram" else "Histogram (unavailable on this camera)") {
        ChipScroller {
            HistogramMode.entries.forEach { m ->
                FilmChip(m.label, p.histogramMode == m, { pro(onIntent) { it.copy(histogramMode = m) } }, mono = true)
            }
        }
    }
}

// ── Focus ────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.FocusTab(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val p = uiState.proTools
    val supportsMf = uiState.capabilities.supportsManualFocus
    if (!supportsMf) {
        Text(
            text = "Fixed-focus lens · hardware manual focus distance unavailable.",
            style = MaterialTheme.typography.bodySmall,
            color = FameColors.WarningAmber
        )
    }
    ProGroup("Autofocus") {
        ChipScroller {
            AfMode.entries.forEach { m ->
                FilmChip(m.label, p.afMode == m, { pro(onIntent) { it.copy(afMode = m) } }, mono = true)
            }
        }
    }
    FilmLabeledSlider(
        label = when {
            !supportsMf -> "Manual focus (unsupported on lens)"
            p.afMode == AfMode.MF -> "Manual focus"
            else -> "Manual focus (select MF)"
        },
        valueText = "${p.manualFocus}",
        value = p.manualFocus.toFloat(),
        onValueChange = { v -> pro(onIntent) { it.copy(manualFocus = v.roundToInt()) } },
        valueRange = 0f..100f,
        enabled = supportsMf && p.afMode == AfMode.MF
    )
    FilmToggleRow("Focus peaking", p.focusPeaking, { v -> pro(onIntent) { it.copy(focusPeaking = v) } }, caption = "Highlight in-focus edges")
    if (p.focusPeaking) {
        FilmLabeledSlider(
            label = "Peak strength",
            valueText = "${p.peakStrength}",
            value = p.peakStrength.toFloat(),
            onValueChange = { v -> pro(onIntent) { it.copy(peakStrength = v.roundToInt()) } },
            valueRange = 0f..100f
        )
        ColorSwatches(PEAK_COLORS, p.peakColorHex) { hex -> pro(onIntent) { it.copy(peakColorHex = hex) } }
    }
    ProGroup("Focus loupe") {
        ChipScroller {
            listOf(1, 2, 3, 4).forEach { x ->
                FilmChip(if (x == 1) "Off" else "${x}×", p.focusLoupe == x, { pro(onIntent) { it.copy(focusLoupe = x) } }, mono = true)
            }
        }
    }
}

// ── Light ────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.LightTab(p: ProToolsConfig, onIntent: (FameCamIntent) -> Unit) {
    ProGroup("White balance") {
        ChipScroller {
            WbPreset.ALL.forEach { preset ->
                FilmChip(
                    label = preset.label,
                    selected = p.wbPreset.id == preset.id,
                    onClick = {
                        pro(onIntent) { it.copy(wbPreset = preset, wbKelvin = preset.kelvin, wbTint = preset.tint) }
                    }
                )
            }
        }
    }
    FilmLabeledSlider(
        label = "Temperature",
        valueText = "${p.wbKelvin}K",
        value = p.wbKelvin.toFloat(),
        onValueChange = { v ->
            val k = ((v / 50f).roundToInt() * 50).coerceIn(2500, 9000)
            pro(onIntent) { it.copy(wbPreset = WbPreset.CUSTOM, wbKelvin = k) }
        },
        valueRange = 2500f..9000f
    )
    FilmLabeledSlider(
        label = "Tint",
        valueText = signed(p.wbTint),
        value = p.wbTint.toFloat(),
        onValueChange = { v -> pro(onIntent) { it.copy(wbPreset = WbPreset.CUSTOM, wbTint = v.roundToInt()) } },
        valueRange = -20f..20f
    )
    FilmToggleRow("Zebra stripes", p.zebra, { v -> pro(onIntent) { it.copy(zebra = v) } }, caption = "Warn on clipped highlights")
    FilmToggleRow("Shadow clipping", p.shadowClip, { v -> pro(onIntent) { it.copy(shadowClip = v) } }, caption = "Tint crushed blacks")
}

// ── Level ────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.LevelTab(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    val p = uiState.proTools
    if (!uiState.hasOrientationSensor) {
        Text(
            text = "Orientation sensor unavailable on this device · using manual trim.",
            style = MaterialTheme.typography.bodySmall,
            color = FameColors.WarningAmber
        )
    }
    FilmToggleRow("Virtual horizon", p.virtualHorizon, { v -> pro(onIntent) { it.copy(virtualHorizon = v) } }, caption = "2-axis roll + pitch level")
    FilmToggleRow("Flat-lay level", p.flatLevel, { v -> pro(onIntent) { it.copy(flatLevel = v) } }, caption = "Crosshair for top-down shots")
    FilmLabeledSlider(
        label = "Roll offset",
        valueText = String.format(Locale.US, "%+.1f°", p.rollOffset),
        value = p.rollOffset,
        onValueChange = { v -> pro(onIntent) { it.copy(rollOffset = (v * 10f).roundToInt() / 10f) } },
        valueRange = -5f..5f
    )
    FilmLabeledSlider(
        label = "Pitch offset",
        valueText = String.format(Locale.US, "%+.1f°", p.pitchOffset),
        value = p.pitchOffset,
        onValueChange = { v -> pro(onIntent) { it.copy(pitchOffset = (v * 10f).roundToInt() / 10f) } },
        valueRange = -5f..5f
    )
    ChipScroller {
        CtaButton(
            label = "Calibrate level",
            onClick = {
                val roll = (-uiState.orientation.rollDegrees).coerceIn(-5f, 5f)
                val pitch = (-uiState.orientation.pitchDegrees).coerceIn(-5f, 5f)
                pro(onIntent) { it.copy(rollOffset = roll, pitchOffset = pitch) }
            }
        )
        FilmChip("Reset offsets", false, { pro(onIntent) { it.copy(rollOffset = 0f, pitchOffset = 0f) } })
    }
}

// ── Capture ──────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.CaptureTab(p: ProToolsConfig, onIntent: (FameCamIntent) -> Unit) {
    ProGroup("Exposure bracketing (AEB)") {
        ChipScroller {
            listOf(0 to "Off", 3 to "3 shots", 5 to "5 shots").forEach { (n, label) ->
                FilmChip(label, p.aebShots == n, { pro(onIntent) { it.copy(aebShots = n) } })
            }
        }
    }
    FilmToggleRow(
        label = "Intervalometer",
        checked = p.intervalOn,
        onCheckedChange = { onIntent(FameCamIntent.ToggleIntervalometer) },
        caption = "Shutter starts a timed burst"
    )
    FilmLabeledSlider(
        label = "Interval",
        valueText = "${p.intervalSec}s",
        value = p.intervalSec.toFloat(),
        onValueChange = { v -> pro(onIntent) { it.copy(intervalSec = v.roundToInt().coerceIn(1, 10)) } },
        valueRange = 1f..10f,
        steps = 9
    )
}

// ── Setups ───────────────────────────────────────────────────────────────────────────────────

@Composable
private fun ColumnScope.SetupsTab(uiState: FameCamUiState, onIntent: (FameCamIntent) -> Unit) {
    if (uiState.proSetups.isEmpty()) {
        Text(
            text = "No saved setups yet. Dial in your pro tools, then save them here.",
            style = FameTypography.chip.copy(fontSize = 11.sp, fontWeight = FontWeight.Normal),
            color = FameColors.InkInverseSubtle,
            modifier = Modifier.padding(vertical = 6.dp)
        )
    }
    uiState.proSetups.forEach { setup ->
        val selected = setup.id == uiState.activeProSetupId
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = FilmMinTouch),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = FilmMinTouch)
                    .filmPressable(pressedScale = 0.98f, onClick = { onIntent(FameCamIntent.ApplyProSetup(setup.id)) }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(if (selected) FameColors.SunsetEnd else Color(0x33FFFFFF), CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = setup.label,
                        style = FameTypography.chip,
                        color = if (selected) FameColors.PeachActiveBg else FameColors.InkInverse,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = setup.description,
                        style = FameMono.caption,
                        color = FameColors.InkInverseSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selected) {
                    Text("ACTIVE", style = FameMono.badge.copy(fontSize = 9.sp), color = FameColors.SunsetEnd, maxLines = 1)
                }
            }
            if (!setup.builtIn) {
                FilmIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Delete setup ${setup.label}",
                    onClick = { onIntent(FameCamIntent.RequestDeleteProSetup(setup.id)) },
                    tint = FameColors.InkInverseSubtle,
                    iconSize = 16.dp
                )
            }
        }
    }
    CtaButton(
        label = "Save current setup",
        icon = Icons.Rounded.BookmarkAdd,
        onClick = { onIntent(FameCamIntent.OpenDialog(ActiveDialog.SAVE_PRO_SETUP)) }
    )
}
