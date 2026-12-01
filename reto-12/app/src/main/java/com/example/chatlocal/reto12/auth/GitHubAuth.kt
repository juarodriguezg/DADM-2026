package com.example.chatlocal.reto12.auth

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.core.content.edit
import androidx.core.net.toUri
import com.example.chatlocal.reto12.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/** Perfil público del usuario que devuelve la API de GitHub. */
data class GitHubUser(val login: String, val name: String?, val avatarUrl: String?) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: login
}

/**
 * Tokens que entrega GitHub. Con "Expire user access tokens" activado, el de acceso
 * dura ~8 h y el de renovación ~6 meses; sin esa opción no traen vencimiento.
 */
private data class Tokens(
    val access: String,
    val expiresAt: Long,
    val refresh: String?,
    val refreshExpiresAt: Long,
) {
    fun accessExpired(now: Long) = expiresAt in 1..(now + EXPIRY_MARGIN_MS)
    fun canRefresh(now: Long) = refresh != null && (refreshExpiresAt == 0L || refreshExpiresAt > now)

    private companion object {
        // Se renueva un minuto antes para no usar un token a punto de vencer
        const val EXPIRY_MARGIN_MS = 60_000L
    }
}

/** Error de autenticación con un mensaje listo para mostrar. */
class AuthException(message: String) : Exception(message)

/** El token ya no sirve (el usuario revocó el acceso o expiró). */
class TokenRevokedException : Exception("La sesión ya no es válida")

/**
 * Inicio de sesión con OAuth 2.0 (Authorization Code + PKCE) delegado en GitHub.
 *
 * 1. La app abre la página de autorización de GitHub en una Custom Tab: es GitHub
 *    quien pide usuario, contraseña y 2FA. La app nunca los ve.
 * 2. GitHub redirige a [REDIRECT_URI] con un `code` de un solo uso.
 * 3. La app cambia ese `code` por un token de acceso y con él lee el perfil.
 *
 * Solo se guardan los tokens que entrega GitHub (en las preferencias privadas de
 * la app), nunca contraseñas. Si vencen, se renuevan solos con el refresh token.
 */
class GitHubAuth(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val isConfigured: Boolean get() = CLIENT_ID.isNotEmpty() && CLIENT_SECRET.isNotEmpty()

    /** Usuario de la sesión guardada de una vez anterior, si la hay. */
    fun savedUser(): GitHubUser? {
        if (loadTokens() == null) return null
        val login = prefs.getString(KEY_LOGIN, null) ?: return null
        return GitHubUser(login, prefs.getString(KEY_NAME, null), prefs.getString(KEY_AVATAR, null))
    }

    /**
     * Comprueba con GitHub que la sesión guardada siga vigente y devuelve el perfil
     * actualizado. Si el token de acceso venció, lo renueva con el de renovación.
     * Lanza [TokenRevokedException] si ya no hay forma de seguir sin volver a entrar,
     * o [IOException] si no hay conexión.
     */
    suspend fun refreshSession(): GitHubUser {
        var tokens = loadTokens() ?: throw TokenRevokedException()
        val now = System.currentTimeMillis()
        if (tokens.accessExpired(now)) tokens = renew(tokens)
        val user = try {
            fetchUser(tokens.access)
        } catch (e: TokenRevokedException) {
            // Puede haber vencido antes de lo previsto: se intenta renovar una vez
            if (!tokens.canRefresh(now)) throw e
            fetchUser(renew(tokens).access)
        }
        saveUser(user)
        return user
    }

    /**
     * Prepara una solicitud nueva y devuelve la URL de GitHub que hay que abrir.
     * El `state` y el `code_verifier` se guardan en disco por si Android cierra la
     * app mientras el usuario está en el navegador.
     */
    fun startAuthorization(): Uri {
        val state = randomToken()
        val verifier = randomToken()
        prefs.edit {
            putString(KEY_PENDING_STATE, state)
            putString(KEY_PENDING_VERIFIER, verifier)
        }
        return AUTHORIZE_URL.toUri().buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("scope", SCOPE)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", challengeOf(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            // Siempre deja elegir cuenta en vez de entrar directo con la sesión del navegador
            .appendQueryParameter("prompt", "select_account")
            .build()
    }

    /** true si la URI es la redirección de vuelta desde GitHub. */
    fun isRedirect(uri: Uri?): Boolean =
        uri != null && uri.scheme == REDIRECT_SCHEME && uri.host == REDIRECT_HOST

    /**
     * Procesa la redirección de GitHub: valida el `state`, cambia el `code` por un
     * token y lee el perfil. Lanza [AuthException] si algo falla.
     */
    suspend fun completeAuthorization(redirect: Uri): GitHubUser {
        val expectedState = prefs.getString(KEY_PENDING_STATE, null)
        val verifier = prefs.getString(KEY_PENDING_VERIFIER, null)
        prefs.edit { remove(KEY_PENDING_STATE); remove(KEY_PENDING_VERIFIER) }

        redirect.getQueryParameter("error")?.let { error ->
            throw AuthException(
                if (error == "access_denied") "Rechazaste el acceso de la app a tu cuenta de GitHub."
                else redirect.getQueryParameter("error_description") ?: "GitHub respondió: $error"
            )
        }
        if (expectedState == null || verifier == null) {
            throw AuthException("Esta respuesta de GitHub no corresponde a ningún inicio de sesión pendiente.")
        }
        // El state evita que otra app o página inyecte una respuesta que no pedimos (CSRF)
        if (redirect.getQueryParameter("state") != expectedState) {
            throw AuthException("La respuesta de GitHub no coincide con la solicitud (state inválido).")
        }
        val code = redirect.getQueryParameter("code")
            ?: throw AuthException("GitHub no devolvió el código de autorización.")

        val tokens = requestTokens(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to REDIRECT_URI,
            "code_verifier" to verifier,
        )
        val user = try {
            fetchUser(tokens.access)
        } catch (_: TokenRevokedException) {
            throw AuthException("GitHub rechazó el token recién emitido.")
        }
        saveTokens(tokens)
        saveUser(user)
        return user
    }

    /** Lee el perfil con el token. Lanza [TokenRevokedException] si GitHub responde 401. */
    private suspend fun fetchUser(token: String): GitHubUser = withContext(Dispatchers.IO) {
        val conn = (URL(USER_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            when (conn.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    GitHubUser(
                        login = json.getString("login"),
                        name = json.optString("name").takeIf { it.isNotEmpty() && it != "null" },
                        avatarUrl = json.optString("avatar_url").takeIf { it.isNotEmpty() },
                    )
                }
                HttpURLConnection.HTTP_UNAUTHORIZED -> throw TokenRevokedException()
                else -> throw IOException("GitHub respondió ${conn.responseCode} al leer el perfil")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Cierra la sesión en este teléfono borrando el token. */
    fun signOut() {
        prefs.edit { clear() }
    }

    /**
     * Pide tokens a GitHub: con el código de autorización al entrar, o con el token
     * de renovación cuando el de acceso vence. Los tokens de renovación son de un solo
     * uso, así que siempre se guarda el nuevo.
     */
    private suspend fun renew(tokens: Tokens): Tokens {
        if (!tokens.canRefresh(System.currentTimeMillis())) throw TokenRevokedException()
        val renewed = try {
            requestTokens("grant_type" to "refresh_token", "refresh_token" to tokens.refresh!!)
        } catch (_: AuthException) {
            // bad_refresh_token: revocado, vencido o ya usado
            throw TokenRevokedException()
        }
        saveTokens(renewed)
        return renewed
    }

    private suspend fun requestTokens(vararg params: Pair<String, String>): Tokens = withContext(Dispatchers.IO) {
        val body = (listOf("client_id" to CLIENT_ID, "client_secret" to CLIENT_SECRET) + params)
            .joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

        val conn = (URL(TOKEN_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub respondió ${conn.responseCode} al emitir el token.")
            }
            // GitHub responde 200 incluso con error; el detalle viene en el JSON
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val access = json.optString("access_token").takeIf { it.isNotEmpty() } ?: throw AuthException(
                when (json.optString("error")) {
                    "incorrect_client_credentials" -> "El client ID o el client secret de la app no son válidos."
                    "redirect_uri_mismatch" -> "La URL de callback de la OAuth App no es $REDIRECT_URI."
                    "bad_verification_code" -> "El código de GitHub expiró o ya se usó. Intenta de nuevo."
                    else -> json.optString("error_description").ifEmpty { "GitHub no entregó el token." }
                }
            )
            val now = System.currentTimeMillis()
            fun expiry(key: String) = json.optLong(key, 0L).let { if (it > 0) now + it * 1000 else 0L }
            Tokens(
                access = access,
                expiresAt = expiry("expires_in"),
                refresh = json.optString("refresh_token").takeIf { it.isNotEmpty() },
                refreshExpiresAt = expiry("refresh_token_expires_in"),
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun loadTokens(): Tokens? {
        val access = prefs.getString(KEY_TOKEN, null) ?: return null
        return Tokens(
            access = access,
            expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L),
            refresh = prefs.getString(KEY_REFRESH, null),
            refreshExpiresAt = prefs.getLong(KEY_REFRESH_EXPIRES_AT, 0L),
        )
    }

    private fun saveTokens(t: Tokens) = prefs.edit(commit = true) {
        putString(KEY_TOKEN, t.access)
        putLong(KEY_EXPIRES_AT, t.expiresAt)
        putString(KEY_REFRESH, t.refresh)
        putLong(KEY_REFRESH_EXPIRES_AT, t.refreshExpiresAt)
    }

    private fun saveUser(user: GitHubUser) = prefs.edit {
        putString(KEY_LOGIN, user.login)
        putString(KEY_NAME, user.name)
        putString(KEY_AVATAR, user.avatarUrl)
    }

    private fun randomToken(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return base64Url(bytes)
    }

    private fun challengeOf(verifier: String): String =
        base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    private fun base64Url(bytes: ByteArray) =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    companion object {
        private val CLIENT_ID = BuildConfig.GITHUB_CLIENT_ID
        private val CLIENT_SECRET = BuildConfig.GITHUB_CLIENT_SECRET

        // Debe coincidir con el intent-filter del manifest y con la OAuth App en GitHub
        const val REDIRECT_SCHEME = "dadmreto12"
        const val REDIRECT_HOST = "oauth"
        const val REDIRECT_URI = "$REDIRECT_SCHEME://$REDIRECT_HOST/callback"

        private const val AUTHORIZE_URL = "https://github.com/login/oauth/authorize"
        private const val TOKEN_URL = "https://github.com/login/oauth/access_token"
        private const val USER_URL = "https://api.github.com/user"
        private const val SCOPE = "read:user"
        private const val TIMEOUT_MS = 15_000

        const val PREFS = "auth"
        private const val KEY_TOKEN = "token"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_REFRESH = "refresh_token"
        private const val KEY_REFRESH_EXPIRES_AT = "refresh_expires_at"
        private const val KEY_LOGIN = "login"
        private const val KEY_NAME = "name"
        private const val KEY_AVATAR = "avatar"
        private const val KEY_PENDING_STATE = "pending_state"
        private const val KEY_PENDING_VERIFIER = "pending_verifier"
    }
}
