package com.example.famecam.presentation.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.famecam.presentation.camera.components.BottomControlDeck
import com.example.famecam.presentation.camera.components.PermissionGate
import com.example.famecam.presentation.camera.components.QuickSettingsSheet
import com.example.famecam.presentation.camera.components.TopControlBar
import com.example.famecam.presentation.camera.components.ViewfinderStage
import com.example.famecam.ui.theme.CarbonSurface
import com.example.famecam.ui.theme.ChampagneGold
import com.example.famecam.ui.theme.ObsidianBlack
import com.example.famecam.ui.theme.PureWhite

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var shutterFlashTrigger by remember { mutableIntStateOf(0) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasRequestedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasRequestedOnce = true
        hasCameraPermission = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        viewModel.onIntent(CameraIntent.UpdateAudioPermission(hasAudioPermission))
    }

    LaunchedEffect(hasAudioPermission) {
        viewModel.onIntent(CameraIntent.UpdateAudioPermission(hasAudioPermission))
    }

    // Re-check permissions when returning from Android System Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                hasAudioPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(hasCameraPermission, lifecycleOwner) {
        if (hasCameraPermission) {
            viewModel.onIntent(CameraIntent.BindCamera(lifecycleOwner))
        } else if (!hasRequestedOnce) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    // Consume one-shot MVI effects (haptics, shutter flash, gallery viewer, toast messages)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                CameraEffect.ShutterFlash -> shutterFlashTrigger++
                CameraEffect.HapticTick -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                CameraEffect.HapticHeavyClick -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                is CameraEffect.OpenMediaInGallery -> {
                    val mime = if (effect.isVideo) "video/*" else "image/*"
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(Uri.parse(effect.uriString), mime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(intent) }
                }
                is CameraEffect.ShowMessage -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
            }
        }
    }

    // Surface typed domain errors via snackbar
    LaunchedEffect(uiState.error) {
        val error = uiState.error ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(error.message)
        viewModel.onIntent(CameraIntent.DismissError)
    }

    if (!hasCameraPermission) {
        PermissionGate(
            permanentlyDenied = hasRequestedOnce,
            onRequestPermission = {
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                )
            },
            onOpenSettings = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                )
                context.startActivity(intent)
            },
            modifier = modifier
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        // Layer 1: Compose-native Viewfinder & interactive gesture stage
        ViewfinderStage(
            surfaceRequest = uiState.surfaceRequest,
            aspectRatio = uiState.sessionConfig.aspectRatio,
            gridMode = uiState.gridMode,
            focusState = uiState.focusState,
            capabilities = uiState.capabilities,
            exposureIndex = uiState.exposureIndex,
            isExposureSliderVisible = uiState.isExposureSliderVisible,
            countdownSeconds = uiState.countdownRemainingSeconds,
            shutterFlashTrigger = shutterFlashTrigger,
            onTapToFocus = { uiX, uiY, surfaceX, surfaceY ->
                viewModel.onIntent(CameraIntent.TapToFocus(uiX, uiY, surfaceX, surfaceY))
            },
            onPinchZoom = { factor ->
                viewModel.onIntent(CameraIntent.ScaleZoomBy(factor))
            },
            onExposureChange = { index ->
                viewModel.onIntent(CameraIntent.SetExposureIndex(index))
            },
            modifier = Modifier.fillMaxSize()
        )

        // Layer 2: Top frosted control pill / live recording HUD
        TopControlBar(
            captureMode = uiState.sessionConfig.captureMode,
            flashMode = uiState.flashMode,
            hasFlashUnit = uiState.capabilities.hasFlashUnit,
            gridMode = uiState.gridMode,
            timerDuration = uiState.timerDuration,
            aspectRatio = uiState.sessionConfig.aspectRatio,
            videoQuality = uiState.sessionConfig.videoQuality,
            isRecording = uiState.isRecording,
            isRecordingPaused = uiState.isRecordingPaused,
            recordingElapsedMs = uiState.recordingElapsedMs,
            onCycleFlash = { viewModel.onIntent(CameraIntent.CycleFlash) },
            onCycleTimer = { viewModel.onIntent(CameraIntent.CycleTimer) },
            onCycleGrid = { viewModel.onIntent(CameraIntent.CycleGrid) },
            onToggleAspectRatio = { viewModel.onIntent(CameraIntent.ToggleAspectRatio) },
            onOpenSettings = { viewModel.onIntent(CameraIntent.SetSettingsOpen(true)) },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Layer 3: Bottom pro control deck (zoom pills, mode switcher, shutter, gallery, flip)
        BottomControlDeck(
            captureMode = uiState.sessionConfig.captureMode,
            zoomRatio = uiState.zoomRatio,
            zoomPresets = uiState.capabilities.zoomPresets,
            canSwitchLens = uiState.capabilities.canSwitchLens,
            isRecording = uiState.isRecording,
            isRecordingPaused = uiState.isRecordingPaused,
            isCountdownActive = uiState.countdownRemainingSeconds != null,
            latestMedia = uiState.latestMedia,
            onSelectZoomPreset = { ratio -> viewModel.onIntent(CameraIntent.SetZoomRatio(ratio)) },
            onSelectCaptureMode = { mode -> viewModel.onIntent(CameraIntent.SelectCaptureMode(mode)) },
            onShutterPressed = { viewModel.onIntent(CameraIntent.ShutterPressed) },
            onTogglePauseRecording = { viewModel.onIntent(CameraIntent.TogglePauseRecording) },
            onFlipCamera = { viewModel.onIntent(CameraIntent.FlipCamera) },
            onOpenGallery = { viewModel.onIntent(CameraIntent.OpenGallery) },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Layer 4: Non-intrusive feedback snackbar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 84.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = CarbonSurface,
                contentColor = PureWhite,
                actionColor = ChampagneGold
            )
        }

        // Layer 5: Pro Controls Modal Bottom Sheet
        if (uiState.isSettingsSheetOpen) {
            QuickSettingsSheet(
                aspectRatio = uiState.sessionConfig.aspectRatio,
                gridMode = uiState.gridMode,
                timerDuration = uiState.timerDuration,
                videoQuality = uiState.sessionConfig.videoQuality,
                exposureIndex = uiState.exposureIndex,
                capabilities = uiState.capabilities,
                isHapticsEnabled = uiState.isHapticsEnabled,
                onSelectAspectRatio = { viewModel.onIntent(CameraIntent.SelectAspectRatio(it)) },
                onSelectGrid = { viewModel.onIntent(CameraIntent.SelectGrid(it)) },
                onSelectTimer = { viewModel.onIntent(CameraIntent.SelectTimer(it)) },
                onSelectVideoQuality = { viewModel.onIntent(CameraIntent.SelectVideoQuality(it)) },
                onExposureChange = { viewModel.onIntent(CameraIntent.SetExposureIndex(it)) },
                onHapticsChange = { viewModel.onIntent(CameraIntent.SetHapticsEnabled(it)) },
                onDismiss = { viewModel.onIntent(CameraIntent.SetSettingsOpen(false)) }
            )
        }
    }
}
