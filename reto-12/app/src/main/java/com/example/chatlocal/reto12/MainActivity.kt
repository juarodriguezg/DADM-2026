package com.example.chatlocal.reto12

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatlocal.reto12.auth.AuthState
import com.example.chatlocal.reto12.auth.AuthViewModel
import com.example.chatlocal.reto12.auth.GitHubUser
import com.example.chatlocal.reto12.ui.ChatScreen
import com.example.chatlocal.reto12.ui.ChatViewModel
import com.example.chatlocal.reto12.ui.FailedScreen
import com.example.chatlocal.reto12.ui.LoadingScreen
import com.example.chatlocal.reto12.ui.LoginScreen
import com.example.chatlocal.reto12.ui.ModelSetupScreen
import com.example.chatlocal.reto12.ui.Phase
import com.example.chatlocal.reto12.ui.WelcomeDialog
import com.example.chatlocal.reto12.ui.theme.Reto12Theme

class MainActivity : ComponentActivity() {

    private val auth: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Si Android cerró la app mientras el usuario estaba en GitHub, la respuesta llega aquí
        if (savedInstanceState == null) consumeRedirect(intent)
        setContent {
            Reto12Theme {
                val snackbar = remember { SnackbarHostState() }
                when (val state = auth.state) {
                    is AuthState.SignedIn -> SignedInContent(state.user, snackbar)
                    else -> LoginScreen(state, auth.isConfigured, onSignIn = ::openGitHub)
                }
                auth.welcome?.let { WelcomeDialog(it, onDismiss = auth::dismissWelcome) }
            }
        }
    }

    /** GitHub redirige a dadmreto12://oauth/callback y Android entrega ese intent aquí. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeRedirect(intent)
    }

    override fun onResume() {
        super.onResume()
        auth.onResumed()
    }

    private fun consumeRedirect(intent: Intent?) {
        if (auth.handleRedirect(intent?.data)) {
            // Para no procesar el mismo código dos veces si se recrea la actividad
            setIntent(Intent(intent).setData(null))
        }
    }

    /** Abre la página de autorización de GitHub en una Custom Tab (navegador del sistema). */
    private fun openGitHub() {
        val url = auth.begin()
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, url)
        } catch (_: ActivityNotFoundException) {
            auth.browserUnavailable()
        }
    }

    @Composable
    private fun SignedInContent(user: GitHubUser, snackbar: SnackbarHostState) {
        val vm: ChatViewModel = viewModel()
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
        val signOut = {
            // El siguiente usuario no debe ver la conversación del anterior
            vm.newChat()
            auth.signOut()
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
            Phase.Ready -> ChatScreen(vm, snackbar, user, onSignOut = signOut)
        }
    }
}
