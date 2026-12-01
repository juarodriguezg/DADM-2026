package com.example.chatlocal.reto12.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.chatlocal.reto12.auth.AuthState
import com.example.chatlocal.reto12.auth.GitHubAuth
import com.example.chatlocal.reto12.auth.GitHubUser

/** Pantalla de inicio de sesión: delega la autenticación en GitHub. */
@Composable
fun LoginScreen(state: AuthState, configured: Boolean, onSignIn: () -> Unit) {
    val busy = state is AuthState.InBrowser || state is AuthState.Verifying
    val failure = (state as? AuthState.SignedOut)?.failure

    CenteredColumn {
        HeroIcon(Icons.Outlined.Forum)
        Spacer(Modifier.height(20.dp))
        Text("Chat Local", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Inicia sesión con tu cuenta de GitHub para usar el asistente que corre dentro de tu teléfono.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))

        if (failure != null) {
            FailureCard(failure)
            Spacer(Modifier.height(16.dp))
        }

        Button(
            onClick = onSignIn,
            enabled = configured && !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GitHubBlack, contentColor = Color.White),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(if (state is AuthState.Verifying) "Verificando con GitHub…" else "Esperando a GitHub…")
            } else {
                Icon(Icons.AutoMirrored.Outlined.Login, null, Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (failure != null) "Intentar de nuevo con GitHub" else "Continuar con GitHub")
            }
        }

        Spacer(Modifier.height(20.dp))
        if (configured) {
            InfoNote(
                Icons.Outlined.VerifiedUser,
                "Tu contraseña se escribe en la página de GitHub, no en esta app. " +
                    "La app solo recibe un permiso para leer tu perfil público y nunca guarda contraseñas.",
            )
        } else {
            SetupNote()
        }
    }
}

@Composable
private fun FailureCard(message: String) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.errorContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp)) {
            Icon(Icons.Outlined.ErrorOutline, null, tint = colors.onErrorContainer)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Autenticación fallida", style = MaterialTheme.typography.titleSmall, color = colors.onErrorContainer)
                Spacer(Modifier.height(2.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium, color = colors.onErrorContainer)
            }
        }
    }
}

@Composable
private fun InfoNote(icon: ImageVector, text: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Se muestra si el APK se compiló sin las credenciales de la OAuth App. */
@Composable
private fun SetupNote() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Settings, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text("Falta configurar la OAuth App", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Registra una OAuth App en GitHub con esta URL de callback y pon su client ID y " +
                    "client secret en local.properties (github.clientId / github.clientSecret). Luego recompila.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(GitHubAuth.REDIRECT_URI, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/** Mensaje de autenticación exitosa. */
@Composable
fun WelcomeDialog(user: GitHubUser, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Avatar(user, 72.dp) },
        title = { Text("¡Autenticación exitosa!", textAlign = TextAlign.Center) },
        text = {
            Text(
                "Hola, ${user.displayName} (@${user.login}). GitHub confirmó tu identidad.",
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Empezar a chatear") } },
    )
}

private val GitHubBlack = Color(0xFF24292F)
