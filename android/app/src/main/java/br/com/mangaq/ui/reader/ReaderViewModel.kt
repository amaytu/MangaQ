package br.com.mangaq.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import br.com.mangaq.reader.TextRegionDetector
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

/** Um capítulo dentro da rolagem contínua (modo vertical). */
data class Segment(val chapter: Chapter, val pages: List<String>)

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModel(
    private val app: Context,
    private val container: AppContainer,
    private val mangaId: String,
    private val chapterId: String,
) : ViewModel() {

    private val repo = container.repository
    private val settings = container.settings

    /** OCR é pesado: uma página por vez, fora da main thread. */
    private val detectorDispatcher = Dispatchers.Default.limitedParallelism(1)

    var state by mutableStateOf<UiState<ReaderData>>(UiState.Loading)
        private set

    /** Pode ser trocado pelo usuário na barra superior. */
    var direction by mutableStateOf(ReadingDirection.LEFT_TO_RIGHT)

    /** Barras do leitor visíveis (fica no VM para não resetar ao trocar de capítulo). */
    var showUi by mutableStateOf<Boolean?>(null)

    /** Regiões de texto já detectadas, por página do capítulo atual (para a UI). */
    val textRegions = mutableStateMapOf<Int, List<Rect>>()
    private val jobs = mutableMapOf<Int, Deferred<List<Rect>>>()

    // --- Capítulos: lista completa, pré-carga e rolagem contínua -------------------

    private var allChapters: List<Chapter> = emptyList()

    /** Capas por volume ("1" -> url), para o "Continuar lendo" e o widget. */
    private var volumeCovers: Map<String, String> = emptyMap()
    private var lastWidgetChapter: String? = null
    private var dataSaver = false

    /** URLs de páginas já pedidas, por capítulo (pré-carga do próximo). */
    private val pageCache = mutableMapOf<String, Deferred<List<String>>>()

    /** Modo vertical: capítulos emendados numa rolagem só. */
    val segments = mutableStateListOf<Segment>()
    var loadingNextSegment by mutableStateOf(false)
        private set
    var noMoreSegments by mutableStateOf(false)
        private set

    init { load() }

    fun load() {
        state = UiState.Loading
        viewModelScope.launch {
            state = try { coroutineScope {
                val prefs = settings.settings.first()
                dataSaver = prefs.dataSaver
                val manga = async { repo.manga(mangaId) }
                val chapter = async { repo.chapter(chapterId) }
                val all = async { repo.chapters(mangaId) }
                val pages = async { repo.pageUrls(chapterId, dataSaver) }
                val m = manga.await()
                // capas dos volumes: em paralelo e opcional (sem elas, usa a capa principal)
                viewModelScope.launch {
                    volumeCovers = runCatching { repo.volumeCovers(mangaId, m.type.originalLanguages.first()) }.getOrDefault(emptyMap())
                }
                val c = chapter.await()
                allChapters = all.await()
                val (prev, next) = neighbours(c)
                val saved = settings.progress(mangaId).first()
                direction = if (m.type == ContentType.MANGA) prefs.mangaDirection else m.type.defaultDirection()
                val p = pages.await()
                segments.clear()
                segments += Segment(c, p)
                UiState.Ready(
                    ReaderData(
                        manga = m, chapter = c, pages = p,
                        prevChapter = prev, nextChapter = next,
                        initialPage = if (saved?.chapterId == c.id) saved.page.coerceIn(0, p.lastIndex.coerceAtLeast(0)) else 0,
                    ),
                )
            } } catch (e: Exception) { UiState.Error(e.friendly()) }
        }
    }

    /** Anterior/próximo por número; prefere a mesma scan quando há mais de uma versão. */
    fun neighbours(current: Chapter): Pair<Chapter?, Chapter?> {
        val n = current.number?.toFloatOrNull() ?: return null to null
        fun pick(list: List<Chapter>) = list.firstOrNull { it.scanGroup == current.scanGroup } ?: list.firstOrNull()
        val byNumber = allChapters.filter { it.number?.toFloatOrNull() != null }.groupBy { it.number!!.toFloat() }
        val prevNum = byNumber.keys.filter { it < n }.maxOrNull()
        val nextNum = byNumber.keys.filter { it > n }.minOrNull()
        return prevNum?.let { pick(byNumber.getValue(it)) } to nextNum?.let { pick(byNumber.getValue(it)) }
    }

    private fun pagesAsync(chapter: Chapter): Deferred<List<String>> =
        pageCache.getOrPut(chapter.id) {
            viewModelScope.async(start = CoroutineStart.DEFAULT) { repo.pageUrls(chapter.id, dataSaver) }
        }.let { d ->
            // se a tentativa anterior falhou, tenta de novo
            if (d.isCompleted && d.getCompletionExceptionOrNull() != null) {
                pageCache.remove(chapter.id)
                pagesAsync(chapter)
            } else d
        }

    /** Pré-carrega o próximo capítulo: URLs + primeiras imagens no cache do Coil. */
    fun preloadNext() {
        val next = (state as? UiState.Ready)?.data?.nextChapter ?: return
        if (pageCache.containsKey(next.id)) return
        val job = pagesAsync(next)
        viewModelScope.launch {
            val urls = runCatching { job.await() }.getOrNull() ?: return@launch
            urls.take(3).forEach { container.imageLoader.enqueue(br.com.mangaq.reader.PageImages.page(app, it)) }
        }
    }

    /**
     * Troca de capítulo no mesmo leitor (sem voltar para a tela da obra).
     * Usa as páginas pré-carregadas quando existem — troca instantânea.
     */
    fun goToChapter(chapter: Chapter, atEnd: Boolean = false) {
        val data = (state as? UiState.Ready)?.data ?: return
        viewModelScope.launch {
            try {
                val pages = pagesAsync(chapter).await()
                val (prev, next) = neighbours(chapter)
                textRegions.clear()
                jobs.values.forEach { it.cancel() }
                jobs.clear()
                segments.clear()
                segments += Segment(chapter, pages)
                noMoreSegments = false
                state = UiState.Ready(
                    data.copy(
                        chapter = chapter, pages = pages, prevChapter = prev, nextChapter = next,
                        initialPage = if (atEnd) pages.lastIndex.coerceAtLeast(0) else 0,
                    ),
                )
            } catch (e: Exception) {
                state = UiState.Error(e.friendly())
            }
        }
    }

    /** Modo vertical: emenda o próximo capítulo no fim da rolagem. */
    fun appendNextSegment() {
        if (loadingNextSegment || noMoreSegments) return
        val last = segments.lastOrNull()?.chapter ?: return
        val next = neighbours(last).second
        if (next == null) { noMoreSegments = true; return }
        loadingNextSegment = true
        viewModelScope.launch {
            try {
                val pages = pagesAsync(next).await()
                if (segments.none { it.chapter.id == next.id }) segments += Segment(next, pages)
            } catch (_: Exception) {
                // tenta de novo no próximo scroll
            } finally {
                loadingNextSegment = false
            }
        }
    }

    /** Salva o progresso (qualquer capítulo, inclusive os emendados no modo vertical). */
    fun onPageShown(chapter: Chapter, page: Int, totalPages: Int) {
        val data = (state as? UiState.Ready)?.data ?: return
        viewModelScope.launch {
            settings.saveHistory(
                HistoryEntry(
                    mangaId = mangaId, mangaTitle = data.manga.title, coverUrl = coverFor(chapter) ?: data.manga.coverUrl,
                    chapterId = chapter.id, chapterLabel = chapter.label,
                    page = page, totalPages = totalPages, updatedAt = System.currentTimeMillis(),
                    type = data.manga.type.name,
                ),
            )
            if (page >= totalPages - 1) settings.setRead(listOf(chapter.id), true)
            // widget da tela inicial: atualiza quando muda o capítulo
            if (chapter.id != lastWidgetChapter) {
                lastWidgetChapter = chapter.id
                br.com.mangaq.widget.TanaWidget.refreshAll(app)
            }
        }
    }

    /**
     * Capa do volume do capítulo. Se o capítulo não informa o volume (comum em scans),
     * usa o volume do último capítulo anterior que informa (ex.: cap. 22 após o cap. 21 do vol. 2).
     */
    fun coverFor(chapter: Chapter): String? {
        if (volumeCovers.isEmpty()) return null
        val volume = chapter.volume?.trim()?.takeIf { it.isNotEmpty() } ?: run {
            val n = chapter.number?.toFloatOrNull() ?: return null
            allChapters
                .filter { !it.volume.isNullOrBlank() && (it.number?.toFloatOrNull() ?: Float.MAX_VALUE) <= n }
                .maxByOrNull { it.number!!.toFloat() }
                ?.volume?.trim()
        } ?: return null
        return volumeCovers[volume] ?: volumeCovers[volume.trimStart('0')]
    }

    override fun onCleared() {
        br.com.mangaq.widget.TanaWidget.refreshAll(app)
    }

    // --- Ampliar textos (OCR) ---------------------------------------------------

    /** Só no modo paginado: no vertical, deslizar para cima/baixo é a rolagem. */
    fun textEnlargeAvailable(s: ReaderSettings) = s.textEnlarge && direction != ReadingDirection.VERTICAL

    /** Agenda o OCR da página do capítulo atual (usa o cache de imagens do Coil). */
    fun prepareText(page: Int) {
        val pages = (state as? UiState.Ready)?.data?.pages ?: return
        if (page !in pages.indices || jobs.containsKey(page)) return
        jobs[page] = viewModelScope.async(start = CoroutineStart.DEFAULT) {
            val bitmap = loadBitmap(pages[page]) ?: return@async emptyList()
            val found = withContext(detectorDispatcher) {
                runCatching { TextRegionDetector.detect(bitmap) }.getOrDefault(emptyList())
            }
            textRegions[page] = found
            found
        }
    }

    fun isAnalyzing(page: Int) = jobs[page]?.isCompleted == false

    /** Regiões de texto da página, esperando o OCR terminar se ainda estiver rodando. */
    suspend fun textFor(page: Int): List<Rect> {
        prepareText(page)
        return runCatching { jobs[page]?.await() }.getOrNull() ?: emptyList()
    }

    private suspend fun loadBitmap(url: String): Bitmap? {
        val req = br.com.mangaq.reader.PageImages.page(app, url) // mesmo pedido da tela: reaproveita o cache
        val result = container.imageLoader.execute(req) as? SuccessResult ?: return null
        return (result.drawable as? BitmapDrawable)?.bitmap
    }
}
