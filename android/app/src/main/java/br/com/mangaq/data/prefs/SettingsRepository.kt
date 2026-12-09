package br.com.mangaq.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import br.com.mangaq.data.model.ReadingDirection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

internal val Context.dataStore by preferencesDataStore(name = "mangaq")

data class ReaderSettings(
    /** Animação de folhear ao trocar de página (senão, deslize simples). */
    val pageFlip: Boolean = true,
    /** Deslizar para cima aumenta os textos da página no lugar; para baixo, volta ao normal. */
    val textEnlarge: Boolean = true,
    /** Quanto os textos crescem (1.5 = 50% maior). */
    val textScale: Float = 1.8f,
    /** Usa as imagens comprimidas da MangaDex. */
    val dataSaver: Boolean = false,
    /** Mantém a tela ligada durante a leitura. */
    val keepScreenOn: Boolean = true,
    /** Mostra as barras do leitor ao abrir um capítulo (padrão: ocultas; toque no centro mostra). */
    val showReaderControls: Boolean = false,
    /** Sentido padrão para mangás (japoneses). */
    val mangaDirection: ReadingDirection = ReadingDirection.RIGHT_TO_LEFT,
)

/** Uma entrada do histórico de leitura (também serve de "continuar lendo"). */
@Serializable
data class HistoryEntry(
    val mangaId: String,
    val mangaTitle: String,
    val coverUrl: String? = null,
    val chapterId: String,
    val chapterLabel: String,
    val page: Int,
    val totalPages: Int,
    val updatedAt: Long,
    /** ContentType.name (MANGA, MANHWA...) para separar "Continuar lendo" por aba. */
    val type: String? = null,
) {
    val fraction get() = if (totalPages <= 1) 1f else (page + 1f) / totalPages
}

class SettingsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val historySerializer = ListSerializer(HistoryEntry.serializer())

    private object Keys {
        val pageFlip = booleanPreferencesKey("page_flip")
        val textEnlarge = booleanPreferencesKey("text_enlarge")
        val textScale = floatPreferencesKey("text_scale")
        val dataSaver = booleanPreferencesKey("data_saver")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val showReaderControls = booleanPreferencesKey("show_reader_controls")
        val mangaDirection = stringPreferencesKey("manga_direction")
        val favorites = stringSetPreferencesKey("favorites")
        val readChapters = stringSetPreferencesKey("read_chapters")
        val history = stringPreferencesKey("history")
    }

    // --- Ajustes ------------------------------------------------------------

    val settings: Flow<ReaderSettings> = context.dataStore.data.map { p ->
        ReaderSettings(
            pageFlip = p[Keys.pageFlip] ?: true,
            textEnlarge = p[Keys.textEnlarge] ?: true,
            textScale = p[Keys.textScale] ?: 1.8f,
            dataSaver = p[Keys.dataSaver] ?: false,
            keepScreenOn = p[Keys.keepScreenOn] ?: true,
            showReaderControls = p[Keys.showReaderControls] ?: false,
            mangaDirection = p[Keys.mangaDirection]?.let { runCatching { ReadingDirection.valueOf(it) }.getOrNull() }
                ?: ReadingDirection.RIGHT_TO_LEFT,
        )
    }

    suspend fun setPageFlip(v: Boolean) = set(Keys.pageFlip, v)
    suspend fun setTextEnlarge(v: Boolean) = set(Keys.textEnlarge, v)
    suspend fun setTextScale(v: Float) = set(Keys.textScale, v)
    suspend fun setDataSaver(v: Boolean) = set(Keys.dataSaver, v)
    suspend fun setKeepScreenOn(v: Boolean) = set(Keys.keepScreenOn, v)
    suspend fun setShowReaderControls(v: Boolean) = set(Keys.showReaderControls, v)
    suspend fun setMangaDirection(v: ReadingDirection) = set(Keys.mangaDirection, v.name)

    // --- Favoritos ----------------------------------------------------------

    val favorites: Flow<Set<String>> = context.dataStore.data.map { it[Keys.favorites] ?: emptySet() }

    suspend fun toggleFavorite(mangaId: String) {
        context.dataStore.edit { p ->
            val cur = p[Keys.favorites] ?: emptySet()
            p[Keys.favorites] = if (mangaId in cur) cur - mangaId else cur + mangaId
        }
    }

    // --- Capítulos lidos ----------------------------------------------------

    val readChapters: Flow<Set<String>> = context.dataStore.data.map { it[Keys.readChapters] ?: emptySet() }

    suspend fun setRead(chapterIds: Collection<String>, read: Boolean) {
        context.dataStore.edit { p ->
            val cur = p[Keys.readChapters] ?: emptySet()
            p[Keys.readChapters] = if (read) cur + chapterIds else cur - chapterIds.toSet()
        }
    }

    // --- Histórico ----------------------------------------------------------

    val history: Flow<List<HistoryEntry>> = context.dataStore.data.map { decode(it[Keys.history]) }

    fun progress(mangaId: String): Flow<HistoryEntry?> = history.map { list -> list.firstOrNull { it.mangaId == mangaId } }

    /** Uma entrada por obra, a mais recente primeiro, no máximo 200. */
    suspend fun saveHistory(entry: HistoryEntry) {
        context.dataStore.edit { p ->
            val list = listOf(entry) + decode(p[Keys.history]).filterNot { it.mangaId == entry.mangaId }
            p[Keys.history] = json.encodeToString(historySerializer, list.take(200))
        }
    }

    suspend fun removeHistory(mangaId: String) {
        context.dataStore.edit { p ->
            p[Keys.history] = json.encodeToString(historySerializer, decode(p[Keys.history]).filterNot { it.mangaId == mangaId })
        }
    }

    suspend fun clearHistory() {
        context.dataStore.edit {
            it.remove(Keys.history)
            it.remove(Keys.readChapters)
        }
    }

    /**
     * Junta dados vindos da nuvem com os locais (sincronização):
     * histórico = o mais recente por obra; lidos e favoritos = união.
     */
    suspend fun mergeRemote(history: List<HistoryEntry>, read: Set<String>, favorites: Set<String>) {
        context.dataStore.edit { p ->
            val merged = (decode(p[Keys.history]) + history)
                .groupBy { it.mangaId }
                .map { (_, entries) -> entries.maxBy { it.updatedAt } }
                .sortedByDescending { it.updatedAt }
                .take(200)
            p[Keys.history] = json.encodeToString(historySerializer, merged)
            p[Keys.readChapters] = (p[Keys.readChapters] ?: emptySet()) + read
            p[Keys.favorites] = (p[Keys.favorites] ?: emptySet()) + favorites
        }
    }

    /** Atualiza título/capa salvos no histórico (ex.: quando a regra de título muda). */
    suspend fun refreshHistoryInfo(info: Map<String, Pair<String, String?>>) {
        context.dataStore.edit { p ->
            val list = decode(p[Keys.history])
            if (list.none { it.mangaId in info }) return@edit
            p[Keys.history] = json.encodeToString(historySerializer, list.map { h ->
                info[h.mangaId]?.let { (title, cover) -> h.copy(mangaTitle = title, coverUrl = h.coverUrl ?: cover) } ?: h // não troca a capa do volume
            })
        }
    }

    private fun decode(raw: String?): List<HistoryEntry> =
        raw?.let { runCatching { json.decodeFromString(historySerializer, it) }.getOrNull() } ?: emptyList()

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
