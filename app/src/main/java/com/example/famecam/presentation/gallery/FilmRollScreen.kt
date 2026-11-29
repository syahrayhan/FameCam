package com.example.famecam.presentation.gallery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.presentation.ActiveDialog
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamUiState
import com.example.famecam.presentation.GalleryFilter
import com.example.famecam.ui.theme.FameColors
import com.example.famecam.ui.theme.FameMono
import com.example.famecam.ui.theme.FameTypography

/** Warm editorial contact-sheet of every developed frame. */
@Composable
fun FilmRollScreen(
    uiState: FameCamUiState,
    onIntent: (FameCamIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val photos = uiState.filteredPhotos

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(FameColors.PaperCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        RollHeader(
            frameCount = photos.size,
            onBack = { onIntent(FameCamIntent.BackToCamera) },
            onSettings = { onIntent(FameCamIntent.OpenDialog(ActiveDialog.SETTINGS)) }
        )

        FilterRow(
            selected = uiState.galleryFilter,
            onSelect = { onIntent(FameCamIntent.SelectGalleryFilter(it)) }
        )

        if (photos.isEmpty()) {
            EmptyRoll(
                isFiltered = uiState.galleryFilter != GalleryFilter.ALL,
                onShowAll = { onIntent(FameCamIntent.SelectGalleryFilter(GalleryFilter.ALL)) },
                onOpenCamera = { onIntent(FameCamIntent.BackToCamera) },
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(items = photos, key = { it.id }) { photo ->
                    ContactSheetCard(
                        photo = photo,
                        onClick = { onIntent(FameCamIntent.OpenPhotoDetail(photo.id)) }
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Header & filters
// ---------------------------------------------------------------------------------------------

@Composable
private fun RollHeader(
    frameCount: Int,
    onBack: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RollIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            description = "Back to camera",
            onClick = onBack
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Film Roll",
                style = FameTypography.titleSerif,
                color = FameColors.InkPrimary,
                maxLines = 1
            )
            Text(
                text = if (frameCount == 1) "1 frame" else "$frameCount frames",
                style = FameMono.telemetry,
                color = FameColors.InkMuted,
                maxLines = 1
            )
        }

        RollIconButton(
            icon = Icons.Rounded.Settings,
            description = "Settings",
            onClick = onSettings
        )
    }
}

@Composable
private fun RollIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(FameColors.PaperSurface)
            .border(1.dp, FameColors.PaperBorder, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = FameColors.InkPrimary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun FilterRow(
    selected: GalleryFilter,
    onSelect: (GalleryFilter) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(items = GalleryFilter.entries, key = { it.name }) { filter ->
            val isActive = filter == selected
            val activeColor = if (filter == GalleryFilter.FAVORITES) FameColors.AccentCoral else FameColors.InkPrimary
            val shape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(shape)
                    .background(if (isActive) activeColor else FameColors.PaperSurface)
                    .border(1.dp, if (isActive) activeColor else FameColors.PaperBorder, shape)
                    .clickable(role = Role.Tab) { onSelect(filter) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = filter.label,
                    style = FameTypography.chip,
                    color = if (isActive) FameColors.PaperSurface else FameColors.InkSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Contact-sheet card
// ---------------------------------------------------------------------------------------------

private val BadgeScrim = Color(0xB3141418)

@Composable
private fun ContactSheetCard(
    photo: FilmPhoto,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FameColors.PaperSurface)
            .border(BorderStroke(1.dp, FameColors.PaperBorder), shape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f)
                .background(FameColors.PaperTonal)
        ) {
            AsyncImage(
                model = photo.renderedUri,
                contentDescription = photo.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(BadgeScrim)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${photo.code} · ${photo.lensLabel}",
                    style = FameMono.badge,
                    color = FameColors.InkInverse,
                    maxLines = 1
                )
            }

            if (photo.favorite) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(BadgeScrim),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = "Favorite",
                        tint = FameColors.AccentCoral,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = photo.title,
                style = MaterialTheme.typography.titleSmall,
                color = FameColors.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${photo.mode.label} · ${photo.optics.label} · ${photo.format.label}",
                style = MaterialTheme.typography.bodySmall,
                color = FameColors.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${photo.lensLabel} · ${photo.aperture} · ${photo.shutter} · ISO ${photo.iso}",
                style = FameMono.caption,
                color = FameColors.InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Empty state
// ---------------------------------------------------------------------------------------------

@Composable
private fun EmptyRoll(
    isFiltered: Boolean,
    onShowAll: () -> Unit,
    onOpenCamera: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(FameColors.PaperSurface)
                .border(1.dp, FameColors.PaperBorder, shape)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(FameColors.AccentCoralSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = FameColors.AccentCoral,
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = if (isFiltered) "Nothing under this filter" else "Your roll is empty",
                style = FameTypography.titleSerif.copy(fontSize = 24.sp),
                color = FameColors.InkPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (isFiltered) {
                    "No frames match this filter yet. Show every frame or keep shooting."
                } else {
                    "Shoot your first frame and it will be developed and filed here."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = FameColors.InkMuted,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            if (isFiltered) {
                OutlinedButton(
                    onClick = onShowAll,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, FameColors.PaperOutline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = FameColors.InkPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(text = "Show All Photos", style = FameTypography.button)
                }
            }
            Button(
                onClick = onOpenCamera,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FameColors.AccentCoral,
                    contentColor = FameColors.PaperSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Open Camera", style = FameTypography.button)
            }
        }
    }
}
