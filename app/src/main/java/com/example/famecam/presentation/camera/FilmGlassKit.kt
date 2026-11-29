package com.example.famecam.presentation.camera

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import com.example.famecam.ui.theme.FameTypography
import kotlin.math.roundToInt

/**
 * Shared "frosted obsidian glass" building blocks for the Fame Cam viewfinder chrome.
 *
 * Everything here is `internal` to the camera package so the stage, HUD, drawers, dial and dock
 * speak one tactile visual language: translucent obsidian surfaces with a 1dp hairline border,
 * sunset-amber accents, warm peach active states and tabular mono telemetry.
 */

/** Minimum interactive size for every tappable control in the viewfinder chrome. */
internal val FilmMinTouch: Dp = 44.dp

/** Frosted obsidian glass surface with the standard hairline border. */
internal fun Modifier.filmGlass(
    shape: Shape = RoundedCornerShape(22.dp),
    heavy: Boolean = false
): Modifier = this
    .clip(shape)
    .background(if (heavy) FameColors.ObsidianGlassHeavy else FameColors.ObsidianGlass)
    .border(1.dp, FameColors.GlassBorder, shape)

/**
 * Tactile press feedback (spring scale) + click handling without a ripple, so glass surfaces
 * keep a clean silhouette. Callers are responsible for sizing the touch target (>= 44dp).
 */
internal fun Modifier.filmPressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.93f,
    onClick: () -> Unit
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "filmPressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick
        )
}

/** Circular 44dp+ glass icon button with an optional warm peach "active" state. */
@Composable
internal fun FilmIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    size: Dp = FilmMinTouch,
    iconSize: Dp = 20.dp,
    tint: Color = FameColors.InkInverse
) {
    val bg by animateColorAsState(
        targetValue = if (active) FameColors.PeachActiveBg else Color.Transparent,
        animationSpec = tween(180),
        label = "filmIconBg"
    )
    val ink by animateColorAsState(
        targetValue = if (active) FameColors.PeachActiveInk else tint,
        animationSpec = tween(180),
        label = "filmIconInk"
    )
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.38f)
            .filmPressable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size - 8.dp)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = ink, modifier = Modifier.size(iconSize))
        }
    }
}

/**
 * Pill-shaped selectable chip (peach when selected). The visual pill is ~32dp tall inside a
 * 44dp touch target.
 */
@Composable
internal fun FilmChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    enabled: Boolean = true,
    minPillWidth: Dp = 0.dp,
    horizontalPadding: Dp = 12.dp,
    textStyle: TextStyle? = null
) {
    val bg by animateColorAsState(
        targetValue = if (selected) FameColors.PeachActiveBg else Color(0x1AFFFFFF),
        animationSpec = tween(180),
        label = "filmChipBg"
    )
    val ink by animateColorAsState(
        targetValue = if (selected) FameColors.PeachActiveInk else FameColors.InkInverseMuted,
        animationSpec = tween(180),
        label = "filmChipInk"
    )
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = FilmMinTouch, minHeight = FilmMinTouch)
            .alpha(if (enabled) 1f else 0.38f)
            .filmPressable(enabled = enabled, pressedScale = 0.95f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = minPillWidth, minHeight = 32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bg)
                .border(
                    width = 1.dp,
                    color = if (selected) Color.Transparent else FameColors.GlassBorder,
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = horizontalPadding),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = textStyle ?: if (mono) FameMono.telemetry else FameTypography.chip,
                color = ink,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Uppercase section caption used inside drawers and the pro panel. */
@Composable
internal fun FilmSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = FameTypography.sectionLabel.copy(fontSize = 10.sp),
        color = FameColors.InkInverseSubtle,
        maxLines = 1,
        modifier = modifier
    )
}

/** Label (+ optional mono caption) with a tactile switch; the entire row is the touch target. */
@Composable
internal fun FilmToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = FilmMinTouch)
            .filmPressable(pressedScale = 0.98f) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = FameTypography.chip,
                color = FameColors.InkInverse,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (caption != null) {
                Text(
                    text = caption,
                    style = FameMono.caption,
                    color = FameColors.InkInverseSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        FilmSwitch(checked = checked)
    }
}

/** Compact tactile switch (does not own click handling; its row does). */
@Composable
internal fun FilmSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val track by animateColorAsState(
        targetValue = if (checked) FameColors.SunsetStart else Color(0x33FFFFFF),
        animationSpec = tween(180),
        label = "filmSwitchTrack"
    )
    val thumbX by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "filmSwitchThumb"
    )
    Canvas(modifier = modifier.size(width = 42.dp, height = 24.dp)) {
        drawRoundRect(color = track, cornerRadius = CornerRadius(size.height / 2f))
        val pad = 3.dp.toPx()
        val r = (size.height - pad * 2f) / 2f
        val cx = pad + r + (size.width - pad * 2f - r * 2f) * thumbX
        drawCircle(
            color = Color.Black.copy(alpha = 0.25f),
            radius = r + 1.dp.toPx(),
            center = Offset(cx, size.height / 2f + 0.5.dp.toPx())
        )
        drawCircle(
            color = if (checked) Color.White else Color(0xFFE9E9EF),
            radius = r,
            center = Offset(cx, size.height / 2f)
        )
    }
}

/**
 * Precision slider with an engraved track, sunset-amber fill and a glowing white thumb.
 * Position based (not delta based) so the thumb always lands exactly under the finger.
 *
 * @param steps number of discrete intervals between min and max (0 = continuous). A value of `n`
 *   yields `n + 1` selectable positions.
 */
@Composable
internal fun FilmSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
    description: String = "",
    onValueChangeFinished: (() -> Unit)? = null
) {
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinish by rememberUpdatedState(onValueChangeFinished)
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val fraction = ((currentValue - valueRange.start) / span).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(FilmMinTouch)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics {
                this.contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(currentValue, valueRange, 0)
            }
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                val thumbR = 9.dp.toPx()
                detectTapGestures(onTap = { pos ->
                    val usable = (size.width - thumbR * 2f).coerceAtLeast(1f)
                    var f = ((pos.x - thumbR) / usable).coerceIn(0f, 1f)
                    if (steps > 0) f = (f * steps).roundToInt() / steps.toFloat()
                    currentOnChange(valueRange.start + f * span)
                    currentOnFinish?.invoke()
                })
            }
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                val thumbR = 9.dp.toPx()
                fun commit(x: Float) {
                    val usable = (size.width - thumbR * 2f).coerceAtLeast(1f)
                    var f = ((x - thumbR) / usable).coerceIn(0f, 1f)
                    if (steps > 0) f = (f * steps).roundToInt() / steps.toFloat()
                    currentOnChange(valueRange.start + f * span)
                }
                detectHorizontalDragGestures(
                    onDragStart = { commit(it.x) },
                    onDragEnd = { currentOnFinish?.invoke() },
                    onDragCancel = { currentOnFinish?.invoke() }
                ) { change, _ ->
                    change.consume()
                    commit(change.position.x)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val thumbR = 9.dp.toPx()
            val trackH = 4.dp.toPx()
            val cy = size.height / 2f
            val x0 = thumbR
            val x1 = (size.width - thumbR).coerceAtLeast(x0 + 1f)
            val tx = x0 + (x1 - x0) * fraction

            // Engraved track: dark groove + faint highlight.
            drawLine(
                color = Color(0x66000000), start = Offset(x0, cy), end = Offset(x1, cy),
                strokeWidth = trackH + 1.dp.toPx(), cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0x26FFFFFF), start = Offset(x0, cy), end = Offset(x1, cy),
                strokeWidth = trackH, cap = StrokeCap.Round
            )
            if (steps in 1..24) {
                for (i in 0..steps) {
                    val x = x0 + (x1 - x0) * (i / steps.toFloat())
                    drawCircle(Color(0x40FFFFFF), radius = 1.2.dp.toPx(), center = Offset(x, cy))
                }
            }
            // Sunset fill.
            if (tx > x0) {
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(FameColors.SunsetStart, FameColors.SunsetEnd),
                        startX = x0,
                        endX = x1
                    ),
                    start = Offset(x0, cy), end = Offset(tx, cy),
                    strokeWidth = trackH, cap = StrokeCap.Round
                )
            }
            // Glowing thumb.
            drawCircle(
                color = FameColors.SunsetStart.copy(alpha = 0.28f),
                radius = thumbR + 3.dp.toPx(), center = Offset(tx, cy)
            )
            drawCircle(Color(0x66000000), radius = thumbR, center = Offset(tx, cy + 1.dp.toPx()))
            drawCircle(Color.White, radius = thumbR - 1.dp.toPx(), center = Offset(tx, cy))
            drawCircle(brush = FameColors.SunsetBrush, radius = 2.5.dp.toPx(), center = Offset(tx, cy))
            drawCircle(
                color = Color(0x33000000), radius = thumbR - 1.dp.toPx(), center = Offset(tx, cy),
                style = Stroke(width = 0.8.dp.toPx())
            )
        }
    }
}

/** Labelled slider row: caption + mono value on top, slider underneath. */
@Composable
internal fun FilmLabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = FameTypography.chip.copy(fontSize = 11.sp),
                color = FameColors.InkInverseMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = FameMono.telemetry,
                color = FameColors.SunsetEnd,
                maxLines = 1,
                softWrap = false
            )
        }
        FilmSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            description = label,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Centered content wrapper at a minimum 44dp touch size with tactile press feedback. */
@Composable
internal fun FilmTouchBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = FilmMinTouch, minHeight = FilmMinTouch)
            .filmPressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}
