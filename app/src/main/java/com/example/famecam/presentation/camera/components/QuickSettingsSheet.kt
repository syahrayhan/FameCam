package com.example.famecam.presentation.camera.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.famecam.core.util.Formatters
import com.example.famecam.domain.model.AspectRatioOption
import com.example.famecam.domain.model.CameraCapabilities
import com.example.famecam.domain.model.GridMode
import com.example.famecam.domain.model.TimerDuration
import com.example.famecam.domain.model.VideoQualityOption
import com.example.famecam.ui.theme.CarbonSurface
import com.example.famecam.ui.theme.ChampagneGold
import com.example.famecam.ui.theme.ChampagneGoldDim
import com.example.famecam.ui.theme.GlassSurfaceElevated
import com.example.famecam.ui.theme.HairlineBorder
import com.example.famecam.ui.theme.MutedSilver
import com.example.famecam.ui.theme.ObsidianBlack
import com.example.famecam.ui.theme.PureWhite
import com.example.famecam.ui.theme.SoftWhite
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSettingsSheet(
    aspectRatio: AspectRatioOption,
    gridMode: GridMode,
    timerDuration: TimerDuration,
    videoQuality: VideoQualityOption,
    exposureIndex: Int,
    capabilities: CameraCapabilities,
    isHapticsEnabled: Boolean,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    onSelectGrid: (GridMode) -> Unit,
    onSelectTimer: (TimerDuration) -> Unit,
    onSelectVideoQuality: (VideoQualityOption) -> Unit,
    onExposureChange: (Int) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarbonSurface,
        contentColor = PureWhite,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(HairlineBorder)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header + Hardware ZSL pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pro Controls",
                    style = MaterialTheme.typography.headlineSmall,
                    color = PureWhite
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(ChampagneGoldDim)
                        .border(1.dp, ChampagneGold.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (capabilities.isZeroShutterLagSupported) "ZSL ACTIVE" else "LOW LATENCY",
                        style = MaterialTheme.typography.labelSmall,
                        color = ChampagneGold
                    )
                }
            }

            SettingOptionGroup(
                title = "Aspect Ratio",
                options = AspectRatioOption.entries,
                selected = aspectRatio,
                labelOf = { it.label },
                onSelect = onSelectAspectRatio
            )

            SettingOptionGroup(
                title = "Composition Grid",
                options = GridMode.entries,
                selected = gridMode,
                labelOf = { it.label },
                onSelect = onSelectGrid
            )

            SettingOptionGroup(
                title = "Self-Timer",
                options = TimerDuration.entries,
                selected = timerDuration,
                labelOf = { it.label },
                onSelect = onSelectTimer
            )

            SettingOptionGroup(
                title = "Video Resolution",
                options = VideoQualityOption.entries,
                selected = videoQuality,
                labelOf = { it.badge },
                onSelect = onSelectVideoQuality
            )

            if (capabilities.supportsExposureCompensation) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Exposure Compensation",
                            style = MaterialTheme.typography.labelLarge,
                            color = SoftWhite
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (exposureIndex != 0) {
                                Text(
                                    text = "RESET",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedSilver,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onExposureChange(0) }
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = Formatters.formatExposureEv(exposureIndex, capabilities.exposureStepEv),
                                style = MaterialTheme.typography.labelMedium,
                                color = ChampagneGold
                            )
                        }
                    }
                    Slider(
                        value = exposureIndex.toFloat(),
                        onValueChange = { onExposureChange(it.roundToInt()) },
                        valueRange = capabilities.exposureIndexMin.toFloat()..capabilities.exposureIndexMax.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = ChampagneGold,
                            activeTrackColor = ChampagneGold,
                            inactiveTrackColor = HairlineBorder
                        )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GlassSurfaceElevated)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Tactile Haptics",
                        style = MaterialTheme.typography.titleMedium,
                        color = PureWhite
                    )
                    Text(
                        text = "Crisp mechanical feedback on shutter & dials",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSilver
                    )
                }
                Switch(
                    checked = isHapticsEnabled,
                    onCheckedChange = onHapticsChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBlack,
                        checkedTrackColor = ChampagneGold
                    )
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun <T> SettingOptionGroup(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = SoftWhite
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(GlassSurfaceElevated)
                .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) ChampagneGold else Color.Transparent)
                        .clickable { onSelect(option) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelOf(option),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) ObsidianBlack else PureWhite
                    )
                }
            }
        }
    }
}
