package app.rustcord.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rustcord.android.ui.LoginScreen
import app.rustcord.android.ui.MainScreen
import app.rustcord.android.ui.RustCordTheme
import app.rustcord.android.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            val vm: RustCordViewModel = viewModel()
            val uiState by vm.state.collectAsState()
            var showSettings by remember { mutableStateOf(false) }

            RustCordTheme(
                themeMode = uiState.themeMode,
                accentColor = uiState.accentColor,
                gradientThemeId = uiState.gradientThemeId,
                uiTheme = uiState.uiTheme,
                saturation = uiState.saturation,
                highContrast = uiState.highContrast
            ) {
                when {
                    !uiState.isLoggedIn -> {
                        showSettings = false
                        LoginScreen(
                            isConnecting = uiState.isConnecting,
                            hasSavedToken = uiState.hasSavedToken,
                            errorMessage = uiState.errorMessage,
                            onLogin = { vm.login(it) },
                            onRetrySavedLogin = { vm.retrySavedLogin() }
                        )
                    }
                    showSettings -> {
                        BackHandler { showSettings = false }
                        SettingsScreen(
                            state = uiState,
                            viewModel = vm,
                            onBack = { showSettings = false }
                        )
                    }
                    else -> {
                        MainScreen(
                            state = uiState,
                            viewModel = vm,
                            onOpenSettings = { showSettings = true }
                        )
                    }
                }
            }
        }
    }
}
