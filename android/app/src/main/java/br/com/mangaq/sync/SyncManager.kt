package br.com.mangaq.sync

import br.com.mangaq.data.prefs.HistoryEntry
import br.com.mangaq.data.prefs.SettingsRepository
import br.com.mangaq.profile.ProfileRepository
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

sealed interface SyncStatus {
    data object Off : SyncStatus
    data object Syncing : SyncStatus
    data class Synced(val at: Long) : SyncStatus
    data class Failed(val message: String) : SyncStatus
}

/**
 * Sincroniza perfil, histórico ("Continuar lendo"), capítulos lidos e favoritos com o
 * Firestore, no documento `users/{uid}` (regras em firestore.rules: só o dono lê/escreve).
 *
 * - Ao entrar: baixa da nuvem, junta com o local (o mais recente vence) e envia de volta.
 * - Depois: qualquer mudança local é enviada alguns segundos depois (debounce).
 */
@OptIn(FlowPreview::class)
class SyncManager(
    private val accounts: AccountManager,
    private val settings: SettingsRepository,
    private val profiles: ProfileRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val historySerializer = ListSerializer(HistoryEntry.serializer())

    private val _status = MutableStateFlow<SyncStatus>(SyncStatus.Off)
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    fun start() {
        if (!accounts.isConfigured) return
        scope.launch {
            accounts.account.collectLatest { account ->
                if (account == null) { _status.value = SyncStatus.Off; return@collectLatest }
                syncNow()
                // envia mudanças locais (com atraso para agrupar várias páginas lidas)
                combine(settings.history, settings.readChapters, settings.favorites, profiles.profile) { _, _, _, _ -> Unit }
                    .drop(1)
                    .debounce(4_000)
                    .collect { push(account.uid) }
            }
        }
    }

    fun syncNowAsync() = scope.launch { syncNow() }

    private suspend fun syncNow() {
        val uid = accounts.account.value?.uid ?: return
        mutex.withLock {
            _status.value = SyncStatus.Syncing
            try {
                pullAndMerge(uid)
                pushLocked(uid)
                _status.value = SyncStatus.Synced(System.currentTimeMillis())
            } catch (e: Exception) {
                _status.value = SyncStatus.Failed(e.message ?: "Falha ao sincronizar.")
            }
        }
    }

    private suspend fun push(uid: String) = mutex.withLock {
        try {
            pushLocked(uid)
            _status.value = SyncStatus.Synced(System.currentTimeMillis())
        } catch (e: Exception) {
            _status.value = SyncStatus.Failed(e.message ?: "Falha ao sincronizar.")
        }
    }

    private fun doc(uid: String) = FirebaseFirestore.getInstance().collection("users").document(uid)

    private suspend fun pullAndMerge(uid: String) {
        val snap = doc(uid).get().await()
        if (!snap.exists()) return
        val history = snap.getString("history")?.let { runCatching { json.decodeFromString(historySerializer, it) }.getOrNull() }.orEmpty()
        @Suppress("UNCHECKED_CAST")
        val read = (snap.get("read") as? List<String>).orEmpty().toSet()
        @Suppress("UNCHECKED_CAST")
        val favorites = (snap.get("favorites") as? List<String>).orEmpty().toSet()
        settings.mergeRemote(history, read, favorites)

        // Perfil: vale o mais recente
        val remoteUpdated = snap.getLong("profileUpdatedAt") ?: 0
        val local = profiles.profile.first()
        if (remoteUpdated > local.updatedAt) {
            profiles.applyRemote(
                nick = snap.getString("nick").orEmpty(),
                bio = snap.getString("bio").orEmpty(),
                top4Json = snap.getString("top4"),
                photoBase64 = snap.getString("photo"),
                updatedAt = remoteUpdated,
            )
        }
    }

    private suspend fun pushLocked(uid: String) {
        val profile = profiles.profile.first()
        val data = mapOf(
            "history" to json.encodeToString(historySerializer, settings.history.first()),
            "read" to settings.readChapters.first().toList().takeLast(8000), // limite de 1 MB do documento
            "favorites" to settings.favorites.first().toList(),
            "nick" to profile.nick,
            "bio" to profile.bio,
            "top4" to profiles.top4Json(profile.top4),
            "photo" to profiles.photoBase64(),
            "profileUpdatedAt" to profile.updatedAt,
            "updatedAt" to System.currentTimeMillis(),
        )
        doc(uid).set(data, SetOptions.merge()).await()
    }
}
