package com.example.chatlocal.reto12.auth

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed interface AuthState {
    /** No hay sesión. [failure] explica por qué falló el último intento, si falló. */
    data class SignedOut(val failure: String? = null) : AuthState

    /** El usuario está en la página de GitHub. */
    data object InBrowser : AuthState

    /** GitHub ya respondió; se está pidiendo el token y el perfil. */
    data object Verifying : AuthState

    data class SignedIn(val user: GitHubUser) : AuthState
}

class AuthViewModel(app: Application) : AndroidViewModel(app) {

    private val auth = GitHubAuth(app)

    val isConfigured: Boolean get() = auth.isConfigured

    var state by mutableStateOf<AuthState>(AuthState.SignedOut())
        private set

    /** Usuario recién autenticado: se muestra el aviso de éxito hasta que lo cierre. */
    var welcome by mutableStateOf<GitHubUser?>(null)
        private set

    init {
        auth.savedUser()?.let { user ->
            state = AuthState.SignedIn(user)
            revalidate()
        }
    }

    /** Devuelve la URL de GitHub que hay que abrir en el navegador. */
    fun begin(): Uri {
        state = AuthState.InBrowser
        return auth.startAuthorization()
    }

    /** No se pudo abrir el navegador. */
    fun browserUnavailable() {
        state = AuthState.SignedOut("No hay un navegador instalado para abrir la página de GitHub.")
    }

    /** Procesa un intent entrante si es la redirección de GitHub. Devuelve true si lo era. */
    fun handleRedirect(uri: Uri?): Boolean {
        if (!auth.isRedirect(uri)) return false
        state = AuthState.Verifying
        viewModelScope.launch {
            state = try {
                val user = auth.completeAuthorization(uri!!)
                welcome = user
                AuthState.SignedIn(user)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthException) {
                AuthState.SignedOut(e.message)
            } catch (e: IOException) {
                val offline = e is UnknownHostException || e is SocketTimeoutException || e is ConnectException
                AuthState.SignedOut(
                    if (offline || e.message == null) "No se pudo conectar con GitHub. Revisa la conexión a internet."
                    else e.message
                )
            } catch (e: Exception) {
                AuthState.SignedOut(e.message ?: "Error inesperado al verificar con GitHub.")
            }
        }
        return true
    }

    /**
     * La app volvió al frente. Si seguíamos esperando a GitHub y no llegó la
     * redirección, el usuario cerró la página sin terminar.
     */
    fun onResumed() {
        if (state == AuthState.InBrowser) {
            state = AuthState.SignedOut("Cerraste la página de GitHub antes de terminar.")
        }
    }

    fun dismissWelcome() {
        welcome = null
    }

    fun signOut() {
        auth.signOut()
        welcome = null
        state = AuthState.SignedOut()
    }

    /**
     * Comprueba en segundo plano que la sesión guardada siga vigente (renovando el
     * token si venció). Sin internet se confía en la sesión guardada: el chat
     * funciona sin conexión.
     */
    private fun revalidate() {
        viewModelScope.launch {
            try {
                val user = auth.refreshSession()
                if (state is AuthState.SignedIn) state = AuthState.SignedIn(user)
            } catch (e: CancellationException) {
                throw e
            } catch (_: TokenRevokedException) {
                signOut()
                state = AuthState.SignedOut("Tu sesión de GitHub ya no es válida (¿revocaste el acceso?). Vuelve a iniciar sesión.")
            } catch (_: Exception) {
                // Sin conexión: se mantiene la sesión guardada
            }
        }
    }
}
