package br.com.mangaq.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.mangaq.appContainer
import br.com.mangaq.data.MangaRepository
import br.com.mangaq.data.model.ContentType
import br.com.mangaq.data.model.Manga
import br.com.mangaq.data.model.RecentChapter
import br.com.mangaq.data.prefs.HistoryEntry
import br.com.mangaq.ui.components.Chip
import br.com.mangaq.ui.components.CoverImage
import br.com.mangaq.ui.components.ErrorBox
import br.com.mangaq.ui.components.LoadMoreEffect
import br.com.mangaq.ui.components.Loading
import br.com.mangaq.ui.components.MangaCard
import br.com.mangaq.ui.components.ProgressLine
import br.com.mangaq.ui.components.UiState
import br.com.mangaq.ui.components.friendly
import br.com.mangaq.ui.theme.AppColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class HomeViewModel(private val repo: MangaRepository) : ViewModel() {
    var type by mutableStateOf(ContentType.MANGA)
        private set
    var state by mutableStateOf<UiState<Unit>>(UiState.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var recent by mutableStateOf<List<RecentChapter>>(emptyList())
        private set
    var popular by mutableStateOf<List<Manga>>(emptyList())
        private set
    /** Só na aba HQs: quadrinhos de super-herói. */
    var heroes by mutableStateOf<List<Manga>>(emptyList())
        private set
    var hasMore by mutableStateOf(true)
        private set
    var loadingMore by mutableStateOf(false)
        private set

    init { load() }

    fun select(t: ContentType) { if (t != type) { type = t; load() } }

    fun refresh() { refreshing = true; load(silent = true) }

    fun load(silent: Boolean = false) {
        if (!silent) state = UiState.Loading
        viewModelScope.launch {
            try {
                // coroutineScope: se uma busca falhar, o erro cai no catch abaixo
                // em vez de cancelar o viewModelScope e derrubar o app.
                val (rec, page, hero) = coroutineScope {
                    val r = async { repo.recent(type) }
                    val p = async { repo.popular(type) }
                    val h = async { if (type == ContentType.HQ) repo.superheroes().items else emptyList() }
                    Triple(r.await(), p.await(), h.await())
                }
                recent = rec
                heroes = hero
                popular = page.items
                hasMore = page.hasMore
                state = UiState.Ready(Unit)
            } catch (e: Exception) {
                if (!silent) state = UiState.Error(e.friendly())
            } finally {
                refreshing = false
            }
        }
    }

    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        viewModelScope.launch {
            try {
                val page = repo.popular(type, offset = popular.size)
                popular = (popular + page.items).distinctBy { it.id }
                hasMore = page.hasMore
            } catch (_: Exception) {
                hasMore = false
            } finally {
                loadingMore = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(onOpenManga: (String) -> Unit, onOpenChapter: (String, String) -> Unit) {
    val container = appContainer()
    val vm: HomeViewModel = viewModel { HomeViewModel(container.repository) }
    val history by container.settings.history.collectAsState(initial = emptyList())
    val grid = rememberLazyGridState()

    LoadMoreEffect(grid, enabled = vm.state is UiState.Ready) { vm.loadMore() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("MangaQ", style = MaterialTheme.typography.headlineMedium)
            Chip("PT-BR")
        }
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ContentType.MANGA, ContentType.MANHWA, ContentType.HQ).forEach { t ->
                FilterChip(selected = vm.type == t, onClick = { vm.select(t) }, label = { Text(t.label) })
            }
        }

        when (val s = vm.state) {
            UiState.Loading -> Loading()
            is UiState.Error -> ErrorBox(s.message, { vm.load() })
            is UiState.Ready -> PullToRefreshBox(isRefreshing = vm.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (history.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) { SectionTitle("Continuar lendo") }
                        item(span = { GridItemSpan(3) }) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(history.take(12), key = { it.mangaId }) { h ->
                                    ContinueCard(h) { onOpenChapter(h.mangaId, h.chapterId) }
                                }
                            }
                        }
                    }
                    if (vm.recent.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) { SectionTitle("Capítulos recentes em PT-BR") }
                        items(vm.recent, span = { GridItemSpan(3) }, key = { "r" + it.chapter.id }) { r ->
                            RecentRow(r, onClick = { onOpenChapter(r.mangaId, r.chapter.id) }, onCover = { onOpenManga(r.mangaId) })
                        }
                    }
                    if (vm.heroes.isNotEmpty()) {
                        item(span = { GridItemSpan(3) }) { SectionTitle("Super-heróis") }
                        item(span = { GridItemSpan(3) }) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(vm.heroes, key = { "h" + it.id }) { m ->
                                    MangaCard(m, onClick = { onOpenManga(m.id) }, modifier = Modifier.width(112.dp))
                                }
                            }
                        }
                    }
                    item(span = { GridItemSpan(3) }) { SectionTitle("Populares com tradução") }
                    items(vm.popular, key = { "p" + it.id }) { m -> MangaCard(m, onClick = { onOpenManga(m.id) }) }
                    if (vm.loadingMore) item(span = { GridItemSpan(3) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun ContinueCard(h: HistoryEntry, onClick: () -> Unit) {
    Column(Modifier.width(112.dp).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CoverImage(h.coverUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
        ProgressLine(h.fraction)
        Text(h.mangaTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(h.chapterLabel, style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RecentRow(r: RecentChapter, onClick: () -> Unit, onCover: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(r.coverUrl, Modifier.size(width = 44.dp, height = 62.dp).clickable(onClick = onCover))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(r.mangaTitle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${r.chapter.label} · ${r.chapter.scanGroup}",
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(relativeTime(r.chapter.readableAt), style = MaterialTheme.typography.labelSmall, color = AppColors.TextFaint)
    }
}

/** "12 min", "3 h", "2 d" a partir de um ISO-8601. */
fun relativeTime(iso: String?): String {
    if (iso == null) return ""
    return try {
        val then = java.time.OffsetDateTime.parse(iso).toInstant()
        val mins = java.time.Duration.between(then, java.time.Instant.now()).toMinutes()
        when {
            mins < 60 -> "$mins min"
            mins < 60 * 24 -> "${mins / 60} h"
            mins < 60 * 24 * 30 -> "${mins / (60 * 24)} d"
            mins < 60 * 24 * 365 -> "${mins / (60 * 24 * 30)} m"
            else -> "${mins / (60 * 24 * 365)} a"
        }
    } catch (_: Exception) { "" }
}
