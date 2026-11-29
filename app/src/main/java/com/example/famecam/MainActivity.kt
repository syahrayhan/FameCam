package com.example.famecam

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.famecam.presentation.FameCamApp
import com.example.famecam.presentation.FameCamIntent
import com.example.famecam.presentation.FameCamScreen
import com.example.famecam.presentation.FameCamViewModel

class MainActivity : ComponentActivity() {

    private val fameCamViewModel: FameCamViewModel by viewModels {
        (application as FameCamApplication).container.fameCamViewModelFactory()
    }

    /** Last chrome style applied, so system bars are only restyled when it actually changes. */
    private var isDarkChrome: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySystemBars(isDark = true)
        setContent {
            FameCamApp(
                viewModel = fameCamViewModel,
                onChromeChanged = ::applySystemBars
            )
        }
    }

    /**
     * Dark viewfinder chrome → light bar icons on transparent bars; warm editorial chrome → dark
     * bar icons so the status / navigation bars stay legible over the paper canvas.
     */
    private fun applySystemBars(isDark: Boolean) {
        if (isDarkChrome == isDark) return
        isDarkChrome = isDark
        val style = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    /**
     * Hardware Volume Up / Down act as a shutter or zoom control while the viewfinder is showing;
     * elsewhere they keep their normal system volume behaviour.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val isVolumeKey = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (!isVolumeKey || fameCamViewModel.uiState.value.screen != FameCamScreen.CAMERA) {
            return super.onKeyDown(keyCode, event)
        }
        if (event?.repeatCount == 0) {
            fameCamViewModel.onIntent(
                FameCamIntent.OnVolumeKey(isUp = keyCode == KeyEvent.KEYCODE_VOLUME_UP)
            )
        }
        return true
    }
}
