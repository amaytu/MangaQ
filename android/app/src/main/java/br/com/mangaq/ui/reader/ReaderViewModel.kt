package br.com.mangaq.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.mangaq.AppContainer
import br.com.mangaq.data.model.Chapter
import br.com.mangaq.data.model.ContentType
import br.com.mangaq.data.model.Manga
import br.com.mangaq.data.model.ReadingDirection
import br.com.mangaq.data.model.defaultDirection
import br.com.mangaq.data.prefs.HistoryEntry
import br.com.mangaq.data.prefs.ReaderSettings
import br.com.mangaq.ui.components.UiState
import br.com.mangaq.ui.components.friendly
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReaderData(
    val manga: Manga,
    val chapter: Chapter,
    val pages: List<String>,
    val prevChapter: Chapter?,
    val nextChapter: Chapter?,
    val initialPage: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    private val app: Context,
    private val container: AppContainer,
    private val mangaId: String,
    private val chapterId: String,
) : ViewModel() {

    private val repo = container.repository
    private val settings = container.settings

    /** A IA não é thread-safe e é pesada: uma página por vez, fora da main thread. */
    private val detectorDispatcher = Dispatchers.Default.limitedParallelism(1)

    var state by mutableStateOf<UiState<ReaderData>>(UiState.Loading)
        private set

    /** Pode ser trocado pelo usuário na barra superior. */
    var direction by mutableStateOf(ReadingDirection.LEFT_TO_RIGHT)

    /** Balões já detectados, por página (para a UI). */
    val balloons = mutableStateMapOf<Int, List<Rect>>()
    private val jobs = mutableMapOf<Int, Deferred<List<Rect>>>()

    init { load() }

    fun load() {
        state = UiState.Loading
        viewModelScope.launch {
            state = try { coroutineScope {
                val prefs = settings.settings.first()
                val manga = async { repo.manga(mangaId) }
                val chapter = async { repo.chapter(chapterId) }
                val all = async { repo.chapters(mangaId) }
                val pages = async { repo.pageUrls(chapterId, prefs.dataSaver) }
                val m = manga.await()
                val c = chapter.await()
                val (prev, next) = neighbours(c, all.await())
                val saved = settings.progress(mangaId).first()
                direction = if (m.type == ContentType.MANGA) prefs.mangaDirection else m.type.defaultDirection()
                UiState.Ready(
                    ReaderData(
                        manga = m, chapter = c, pages = pages.await(),
                        prevChapter = prev, nextChapter = next,
                        initialPage = if (saved?.chapterId == c.id) saved.page else 0,
                    ),
                )
            } } catch (e: Exception) { UiState.Error(e.friendly()) }
        }
    }

    /** Anterior/próximo por número; prefere a mesma scan quando há mais de uma versão. */
    private fun neighbours(current: Chapter, all: List<Chapter>): Pair<Chapter?, Chapter?> {
        val n = current.number?.toFloatOrNull() ?: return null to null
        fun pick(list: List<Chapter>) = list.firstOrNull { it.scanGroup == current.scanGroup } ?: list.firstOrNull()
        val byNumber = all.filter { it.number?.toFloatOrNull() != null }.groupBy { it.number!!.toFloat() }
        val prevNum = byNumber.keys.filter { it < n }.maxOrNull()
        val nextNum = byNumber.keys.filter { it > n }.minOrNull()
        return prevNum?.let { pick(byNumber.getValue(it)) } to nextNum?.let { pick(byNumber.getValue(it)) }
    }

    fun onPageShown(page: Int) {
        val data = (state as? UiState.Ready)?.data ?: return
        viewModelScope.launch {
            settings.saveHistory(
                HistoryEntry(
                    mangaId = mangaId, mangaTitle = data.manga.title, coverUrl = data.manga.coverUrl,
                    chapterId = data.chapter.id, chapterLabel = data.chapter.label,
                    page = page, totalPages = data.pages.size, updatedAt = System.currentTimeMillis(),
                    type = data.manga.type.name,
                ),
            )
            if (page >= data.pages.lastIndex) settings.setRead(listOf(data.chapter.id), true)
        }
    }

    // --- Balões ---------------------------------------------------------------

    fun guidedAvailable(type: ContentType, s: ReaderSettings) =
        s.balloonZoom && type == ContentType.MANGA // manhwa é vertical, sem página para ampliar

    /** Agenda a detecção (página atual e as próximas). Usa o cache de imagens do Coil. */
    fun prepare(page: Int) {
        val pages = (state as? UiState.Ready)?.data?.pages ?: return
        if (page !in pages.indices || jobs.containsKey(page)) return
        val rtl = direction == ReadingDirection.RIGHT_TO_LEFT
        jobs[page] = viewModelScope.async(start = CoroutineStart.DEFAULT) {
            val bitmap = loadBitmap(pages[page]) ?: return@async emptyList()
            val found = withContext(detectorDispatcher) {
                runCatching { container.balloonDetector.detect(bitmap, rtl) }.getOrDefault(emptyList())
            }
            balloons[page] = found
            found
        }
    }

    /** Aguarda a detecção da página (usado quando o leitor toca antes de terminar). */
    suspend fun balloonsFor(page: Int): List<Rect> {
        prepare(page)
        return runCatching { jobs[page]?.await() }.getOrNull() ?: emptyList()
    }

    fun isAnalyzing(page: Int) = jobs[page]?.isCompleted == false

    private suspend fun loadBitmap(url: String): Bitmap? {
        val req = ImageRequest.Builder(app).data(url).allowHardware(false).size(Size.ORIGINAL).build()
        val result = container.imageLoader.execute(req) as? SuccessResult ?: return null
        return (result.drawable as? BitmapDrawable)?.bitmap
    }

    /** Ao trocar o sentido, a ordem dos balões muda: refaz. */
    fun resetBalloons() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        balloons.clear()
    }
}
