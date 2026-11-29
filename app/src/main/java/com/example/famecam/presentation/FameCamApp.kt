package com.example.famecam.presentation

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.famecam.presentation.camera.FilmCameraScreen
import com.example.famecam.presentation.camera.components.PermissionGate
import com.example.famecam.presentation.detail.PhotoDetailScreen
import com.example.famecam.presentation.dialogs.FameCamDialogs
import com.example.famecam.presentation.gallery.FilmRollScreen
import com.example.famecam.ui.theme.FameCamTheme
import com.example.famecam.ui.theme.FameColors
import kotlinx.coroutines.launch

/**
 * Root composable for Fame Cam: owns permission, lifecycle, one-shot effects and navigation between
 * the viewfinder, Film Roll and Photo Detail.
 *
 * @param onChromeChanged reports whether the visible screen uses the dark viewfinder chrome so the
 *   host activity can restyle the system bars.
 */
@Composable
fun FameCamApp(
    viewModel: FameCamViewModel,
    onChromeChanged: (isDark: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var shutterFlashTrigger by remember { mutableIntStateOf(0) }

    fun toast(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    // ── Camera permission ───────────────────────────────────────────────────
    fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var cameraGranted by remember { mutableStateOf(hasCameraPermission()) }
    var hasRequestedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRequestedOnce = true
        cameraGranted = granted || hasCameraPermission()
    }

    // ── Chrome (status / navigation bar style) ──────────────────────────────
    LaunchedEffect(uiState.isDarkChrome) { onChromeChanged(uiState.isDarkChrome) }

    // ── Lifecycle forwarding + permission re-check on return from system settings ──
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    cameraGranted = hasCameraPermission()
                    viewModel.onIntent(FameCamIntent.OnResume)
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.onIntent(FameCamIntent.OnPause)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(cameraGranted, lifecycleOwner) {
        if (cameraGranted) {
            viewModel.onIntent(FameCamIntent.BindCamera(lifecycleOwner))
        } else if (!hasRequestedOnce) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // ── One-shot effects ────────────────────────────────────────────────────
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                FameCamEffect.ShutterFlash -> shutterFlashTrigger++
                FameCamEffect.HapticTick -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                FameCamEffect.HapticHeavyClick -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                is FameCamEffect.ShowToast -> toast(effect.message)
                is FameCamEffect.SharePhoto -> {
                    val uri = Uri.parse(effect.uriString)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TITLE, effect.title)
                        clipData = ClipData.newRawUri(effect.title, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(send, "Share photo")
                    runCatching { context.startActivity(chooser) }
                        .onFailure { toast("No app available to share this photo") }
                }
            }
        }
    }

    // ── Typed domain errors ─────────────────────────────────────────────────
    LaunchedEffect(uiState.error) {
        val error = uiState.error ?: return@LaunchedEffect
        toast(error.message)
        viewModel.onIntent(FameCamIntent.DismissError)
    }

    // ── System Back: PHOTO_DETAIL → FILM_ROLL → CAMERA ──────────────────────
    BackHandler(enabled = uiState.screen == FameCamScreen.PHOTO_DETAIL) {
        viewModel.onIntent(FameCamIntent.BackToFilmRoll)
    }
    BackHandler(enabled = uiState.screen == FameCamScreen.FILM_ROLL) {
        viewModel.onIntent(FameCamIntent.BackToCamera)
    }

    FameCamTheme(darkTheme = uiState.isDarkChrome) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(if (uiState.isDarkChrome) FameColors.ViewfinderBg else FameColors.PaperCanvas)
        ) {
            AnimatedContent(
                targetState = uiState.screen,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "fame-cam-screen"
            ) { screen ->
                when (screen) {
                    FameCamScreen.CAMERA -> {
                        if (cameraGranted) {
                            FilmCameraScreen(
                                uiState = uiState,
                                shutterFlashTrigger = shutterFlashTrigger,
                                onIntent = viewModel::onIntent
                            )
                        } else {
                            PermissionGate(
                                permanentlyDenied = hasRequestedOnce,
                                onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                onOpenSettings = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    runCatching { context.startActivity(intent) }
                                }
                            )
                        }
                    }

                    FameCamScreen.FILM_ROLL -> FilmRollScreen(
                        uiState = uiState,
                        onIntent = viewModel::onIntent
                    )

                    FameCamScreen.PHOTO_DETAIL -> PhotoDetailScreen(
                        uiState = uiState,
                        onIntent = viewModel::onIntent
                    )
                }
            }

            FameCamDialogs(uiState = uiState, onIntent = viewModel::onIntent)

            // Floating toast: above the controls on the camera, below the header elsewhere.
            val onCamera = uiState.screen == FameCamScreen.CAMERA
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(if (onCamera) Alignment.TopCenter else Alignment.BottomCenter)
                    .then(
                        if (onCamera) Modifier.statusBarsPadding().padding(top = 72.dp)
                        else Modifier.navigationBarsPadding().padding(bottom = 20.dp)
                    )
                    .padding(horizontal = 24.dp)
            ) { data ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(FameColors.InkPrimary.copy(alpha = 0.94f))
                        .padding(PaddingValues(horizontal = 20.dp, vertical = 12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = data.visuals.message,
                        color = FameColors.PaperCanvas,
                        textAlign = TextAlign.Center,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
