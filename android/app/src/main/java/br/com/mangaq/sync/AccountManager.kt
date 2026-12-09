package br.com.mangaq.sync

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/** Conta Google vinculada (via Firebase Auth). */
data class Account(val uid: String, val name: String?, val email: String?, val photoUrl: String?)

class AccountException(message: String) : Exception(message)

/**
 * Login com Google usando o Credential Manager + Firebase Auth.
 *
 * Só funciona quando o projeto tem `app/google-services.json` (Firebase configurado).
 * Sem ele, [isConfigured] é false e o perfil funciona apenas localmente.
 */
class AccountManager(private val context: Context) {

    /** O Firebase é inicializado automaticamente pelo plugin google-services quando o JSON existe. */
    val isConfigured: Boolean =
        FirebaseApp.getApps(context).isNotEmpty() && webClientId() != null

    private val auth: FirebaseAuth? = if (isConfigured) FirebaseAuth.getInstance() else null

    private val _account = MutableStateFlow(auth?.currentUser?.toAccount())
    val account: StateFlow<Account?> = _account.asStateFlow()

    init {
        auth?.addAuthStateListener { _account.value = it.currentUser?.toAccount() }
    }

    /** Abre o seletor de contas Google do Android e entra no Firebase com a conta escolhida. */
    suspend fun signIn(activity: Activity) {
        val auth = auth ?: throw AccountException("Login com Google ainda não configurado neste build.")
        val clientId = webClientId() ?: throw AccountException("Login com Google ainda não configurado neste build.")
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, request)
        } catch (e: GetCredentialCancellationException) {
            return // usuário fechou o seletor
        } catch (e: Exception) {
            throw AccountException("Não foi possível entrar com o Google: ${e.message ?: e.javaClass.simpleName}")
        }
        val credential = result.credential
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw AccountException("Resposta inesperada do login do Google.")
        }
        val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    fun signOut() {
        auth?.signOut()
    }

    /** Gerado pelo plugin google-services a partir do JSON (não existe sem ele). */
    private fun webClientId(): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id == 0) null else context.getString(id)
    }

    private fun com.google.firebase.auth.FirebaseUser.toAccount() =
        Account(uid, displayName, email, photoUrl?.toString())
}
