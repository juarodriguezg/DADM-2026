package com.example.chatlocal.reto11

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatlocal.reto11.ui.ChatScreen
import com.example.chatlocal.reto11.ui.ChatViewModel
import com.example.chatlocal.reto11.ui.FailedScreen
import com.example.chatlocal.reto11.ui.LoadingScreen
import com.example.chatlocal.reto11.ui.ModelSetupScreen
import com.example.chatlocal.reto11.ui.Phase
import com.example.chatlocal.reto11.ui.theme.Reto11Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Reto11Theme {
                val vm: ChatViewModel = viewModel()
                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(Unit) {
                    vm.notices.collect { snackbar.showSnackbar(it) }
                }
                // Evita que la pantalla se apague mientras el modelo carga o responde
                val busy = vm.generating || vm.phase is Phase.Loading ||
                    (vm.phase as? Phase.NeedsModel)?.transfer != null
                val view = LocalView.current
                DisposableEffect(busy) {
                    view.keepScreenOn = busy
                    onDispose { view.keepScreenOn = false }
                }
                when (val phase = vm.phase) {
                    is Phase.NeedsModel -> ModelSetupScreen(
                        state = phase,
                        modelDir = vm.modelDir,
                        onDownload = vm::download,
                        onImport = vm::import,
                        onRetry = vm::start,
                    )
                    is Phase.Loading -> LoadingScreen(phase)
                    is Phase.Failed -> FailedScreen(phase, onRetry = vm::start)
                    Phase.Ready -> ChatScreen(vm, snackbar)
                }
            }
        }
    }
}
