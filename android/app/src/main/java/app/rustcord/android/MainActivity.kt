package app.rustcord.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rustcord.android.ui.LoginScreen
import app.rustcord.android.ui.MainScreen
import app.rustcord.android.ui.RustCordTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            RustCordTheme {
                val vm: RustCordViewModel = viewModel()
                val uiState by vm.state.collectAsState()

                if (uiState.isLoggedIn) {
                    MainScreen(state = uiState, viewModel = vm)
                } else {
                    LoginScreen(
                        isConnecting = uiState.isConnecting,
                        errorMessage = uiState.errorMessage,
                        onLogin = { vm.login(it) }
                    )
                }
            }
        }
    }
}
