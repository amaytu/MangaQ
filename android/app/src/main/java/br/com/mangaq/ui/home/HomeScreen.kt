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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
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
import br.com.mangaq.ui.theme.AppType
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Dados de uma aba (Mangás ou Manhwas). */
data class HomeTabData(val releases: List<RecentChapter>, val mostRead: List<Manga>, val hasMore: Boolean)

class HomeViewModel(private val repo: MangaRepository) : ViewModel() {
    var type by mutableStateOf(ContentType.MANGA)
        private set
    var state by mutableStateOf<UiState<HomeTabData>>(UiState.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set

    /** Cache por aba: trocar entre Mangás e Manhwas é instantâneo. */
    private val cache = mutableMapOf<ContentType, HomeTabData>()

    init { load() }

    fun select(t: ContentType) {
        if (t == type) return
        type = t
        cache[t]?.let { state = UiState.Ready(it) } ?: load()
    }

    fun refresh() { refreshing = true; load(silent = true) }

    fun load(silent: Boolean = false) {
        val t = type
        if (!silent) state = UiState.Loading
        viewModelScope.launch {
            try {
                val data = coroutineScope {
                    val releases = async { repo.weekReleases(t) }
                    val mostRead = async { repo.mostRead(t) }
                    val page = mostRead.await()
                    HomeTabData(releases.await(), page.items, page.hasMore)
                }
                cache[t] = data
                if (type == t) state = UiState.Ready(data)
            } catch (e: Exception) {
                if (!silent && type == t) state = UiState.Error(e.friendly())
            } finally {
                refreshing = false
            }
        }
    }

    fun loadMore() {
        val t = type
        val current = (state as? UiState.Ready)?.data ?: return
        if (loadingMore || !current.hasMore) return
        loadingMore = true
        viewModelScope.launch {
            try {
                val page = repo.mostRead(t, offset = current.mostRead.size)
                val updated = current.copy(mostRead = (current.mostRead + page.items).distinctBy { it.id }, hasMore = page.hasMore)
                cache[t] = updated
                if (type == t) state = UiState.Ready(updated)
            } catch (_: Exception) {
                // mantém o que já carregou; tenta de novo no próximo scroll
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

    // "Continuar lendo" separado por aba (entradas antigas sem tipo aparecem nas duas).
    val continueList = history.filter { it.type == null || it.type == vm.type.name }.take(15)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(br.com.mangaq.R.drawable.tana_logo),
                contentDescription = null,
                modifier = Modifier.height(30.dp),
            )
            Text("Tana", style = br.com.mangaq.ui.theme.AppType.brand)
            Chip("PT-BR")
        }
        val tabs = ContentType.VISIBLE
        PrimaryTabRow(selectedTabIndex = tabs.indexOf(vm.type), containerColor = AppColors.Background) {
            tabs.forEach { t -> Tab(selected = vm.type == t, onClick = { vm.select(t) }, text = { Text(t.label) }) }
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
                    // 1) Continuar lendo
                    item(span = { GridItemSpan(3) }) { SectionTitle("Continuar lendo") }
                    item(span = { GridItemSpan(3) }) {
                        if (continueList.isEmpty()) EmptyLine("Sua estante ainda está vazia. Que tal começar por um dos mais lidos aí embaixo?")
                        else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(continueList, key = { it.mangaId }) { h ->
                                ContinueCard(h) { onOpenChapter(h.mangaId, h.chapterId) }
                            }
                        }
                    }

                    // 2) Lançamentos da semana
                    item(span = { GridItemSpan(3) }) { SectionTitle("Lançamentos da semana") }
                    item(span = { GridItemSpan(3) }) {
                        if (s.data.releases.isEmpty()) EmptyLine("Semana tranquila: nenhum capítulo novo em PT-BR nos últimos 7 dias.")
                        else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(s.data.releases, key = { it.mangaId }) { r ->
                                ReleaseCard(r, onClick = { onOpenChapter(r.mangaId, r.chapter.id) }, onOpenWork = { onOpenManga(r.mangaId) })
                            }
                        }
                    }

                    // 3) Mais lidos (rolagem infinita)
                    item(span = { GridItemSpan(3) }) { SectionTitle("Mais lidos") }
                    items(s.data.mostRead, key = { "p" + it.id }) { m -> MangaCard(m, onClick = { onOpenManga(m.id) }) }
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
private fun EmptyLine(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)

@Composable
private fun ContinueCard(h: HistoryEntry, onClick: () -> Unit) {
    Column(Modifier.width(112.dp).clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CoverImage(h.coverUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
        ProgressLine(h.fraction)
        Text(h.mangaTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(h.chapterLabel, style = AppType.monoSmall, color = AppColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Card de lançamento: toque abre o capítulo novo; capa/título levam à obra. */
@Composable
private fun ReleaseCard(r: RecentChapter, onClick: () -> Unit, onOpenWork: () -> Unit) {
    Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CoverImage(r.coverUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clickable(onClick = onOpenWork))
        Text(
            r.mangaTitle, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable(onClick = onOpenWork),
        )
        Text(
            "${r.chapter.number?.let { "Cap. $it" } ?: "Oneshot"} · ${relativeTime(r.chapter.readableAt)}",
            style = AppType.monoSmall, color = MaterialTheme.colorScheme.primary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable(onClick = onClick),
        )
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
