package com.example.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val activityContext = context.findActivity() ?: context
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val response = withTimeoutOrNull(4_000L) {
                credentialManager.getCredential(activityContext, request)
            }
            val cred = response?.credential
            if (cred != null && signInWithGoogleCredential(cred)) {
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Configuración de Google Sign-In faltante: default_web_client_id no encontrado en google-services.json.")
        return
    }
    val activityContext = context.findActivity()
    if (activityContext == null) {
        onAuthError("No se encontró la ventana activa (Activity) para mostrar el selector de cuentas de Google.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = try {
                credentialManager.getCredential(activityContext, primaryRequest).credential
            } catch (primaryError: GetCredentialException) {
                if (primaryError is NoCredentialException ||
                    primaryError is GetCredentialUnsupportedException
                ) {
                    Log.w("Auth", "Primary GetSignInWithGoogleOption failed (${primaryError.javaClass.simpleName}), trying GetGoogleIdOption fallback", primaryError)
                    val fallbackOption = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(clientId)
                        .setAutoSelectEnabled(false)
                        .build()
                    val fallbackRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(fallbackOption)
                        .build()
                    credentialManager.getCredential(activityContext, fallbackRequest).credential
                } else {
                    throw primaryError
                }
            }

            if (signInWithGoogleCredential(cred)) {
                onAuthSuccess()
            } else {
                onAuthError("Tipo de credencial inesperado devuelto por Google.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            val msg = e.message.orEmpty()
            if (msg.contains("developer", ignoreCase = true) ||
                msg.contains("10") ||
                msg.contains("16") ||
                msg.contains("28444") ||
                msg.contains("matching credential", ignoreCase = true)
            ) {
                onAuthError(formatAuthExceptionMessage(e))
            } else {
                onAuthCancelled()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(formatAuthExceptionMessage(e))
        }
    }
}

private suspend fun signInWithGoogleCredential(cred: Credential): Boolean {
    if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        return Firebase.auth.currentUser != null
    }
    return false
}

private fun formatAuthExceptionMessage(e: Exception): String {
    val raw = e.localizedMessage ?: e.message.orEmpty()
    return when {
        e is NoCredentialException || raw.contains("No credentials available", ignoreCase = true) ->
            "No se encontró ninguna cuenta de Google disponible en este dispositivo o emulador. Inicia sesión con una cuenta Google en Ajustes del dispositivo e inténtalo de nuevo."
        e is GetCredentialUnsupportedException ->
            "Google Play Services no está disponible o actualizado en este dispositivo para iniciar sesión con Google."
        e is GetCredentialProviderConfigurationException ||
            raw.contains("28444") ||
            raw.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            raw.contains("Developer console", ignoreCase = true) ||
            raw.contains("10:") ->
            "Error de configuración OAuth/SHA-1 en Firebase. Verifica que el APK esté firmado con el debug.keystore correcto del proyecto."
        raw.contains("16:") || raw.contains("Cannot find a matching credential", ignoreCase = true) ->
            "Google Play Services rechazó la credencial (código 16). Verifica tener una cuenta Google activa en el dispositivo y que el SHA-1 del APK coincida con Firebase."
        raw.contains("network", ignoreCase = true) ->
            "Error de red al validar la sesión con Firebase. Verifica tu conexión a internet."
        raw.isNotBlank() ->
            "No se pudo iniciar sesión con Google: $raw"
        else ->
            "No se pudo iniciar sesión con Google. Verifica tu cuenta Google y conexión."
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
