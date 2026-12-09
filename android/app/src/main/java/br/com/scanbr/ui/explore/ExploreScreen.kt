package br.com.scanbr.ui.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.scanbr.appContainer
import br.com.scanbr.data.MangaRepository
import br.com.scanbr.data.model.ContentType
import br.com.scanbr.data.model.Genre
import br.com.scanbr.data.model.Manga
import br.com.scanbr.data.model.MangaFilter
import br.com.scanbr.data.model.PubStatus
import br.com.scanbr.data.model.SortOrder
import br.com.scanbr.ui.components.EmptyBox
import br.com.scanbr.ui.components.ErrorBox
import br.com.scanbr.ui.components.LoadMoreEffect
import br.com.scanbr.ui.components.Loading
import br.com.scanbr.ui.components.MangaCard
import br.com.scanbr.ui.components.UiState
import br.com.scanbr.ui.components.friendly
import br.com.scanbr.ui.theme.ScanColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ExploreViewModel(private val repo: MangaRepository) : ViewModel() {
    var filter by mutableStateOf(MangaFilter())
        private set
    var state by mutableStateOf<UiState<List<Manga>>>(UiState.Loading)
        private set
    var hasMore by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var genres by mutableStateOf<List<Genre>>(emptyList())
        private set
    private var job: Job? = null

    init {
        search(debounce = false)
        viewModelScope.launch { genres = runCatching { repo.genres() }.getOrDefault(emptyList()) }
    }

    fun onQuery(q: String) { filter = filter.copy(query = q); search() }
    fun onType(t: ContentType?) { filter = filter.copy(type = t); search(false) }
    fun apply(f: MangaFilter) { filter = f; search(false) }
    fun clearFilters() = apply(filter.copy(genres = emptySet(), status = emptySet(), sort = SortOrder.POPULAR))

    fun search(debounce: Boolean = true) {
        job?.cancel()
        job = viewModelScope.launch {
            if (debounce) delay(400)
            state = UiState.Loading
            state = try {
                val page = repo.search(filter)
                hasMore = page.hasMore
                UiState.Ready(page.items)
            } catch (e: Exception) { UiState.Error(e.friendly()) }
        }
    }

    fun loadMore() {
        val current = (state as? UiState.Ready)?.data ?: return
        if (loadingMore || !hasMore) return
        loadingMore = true
        viewModelScope.launch {
            try {
                val page = repo.search(filter, offset = current.size)
                state = UiState.Ready((current + page.items).distinctBy { it.id })
                hasMore = page.hasMore
            } catch (_: Exception) { hasMore = false } finally { loadingMore = false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(onOpenManga: (String) -> Unit) {
    val repo = appContainer().repository
    val vm: ExploreViewModel = viewModel { ExploreViewModel(repo) }
    var showFilters by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    LoadMoreEffect(grid, enabled = vm.state is UiState.Ready) { vm.loadMore() }

    Column(Modifier.fillMaxSize()) {
        Text("Explorar", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 20.dp, top = 16.dp))
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = vm.filter.query,
                onValueChange = vm::onQuery,
                placeholder = { Text("Buscar pelo título original…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (vm.filter.query.isNotEmpty()) IconButton(onClick = { vm.onQuery("") }) { Icon(Icons.Outlined.Close, "Limpar busca") }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search(debounce = false) }),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { showFilters = true }) {
                BadgedBox(badge = { if (vm.filter.activeCount > 0) Badge { Text("${vm.filter.activeCount}") } }) {
                    Icon(Icons.Outlined.FilterList, "Filtros")
                }
            }
        }
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = vm.filter.type == null, onClick = { vm.onType(null) }, label = { Text("Todos") })
            listOf(ContentType.MANGA, ContentType.MANHWA, ContentType.HQ).forEach { t ->
                FilterChip(selected = vm.filter.type == t, onClick = { vm.onType(t) }, label = { Text(t.label) })
            }
        }
        when (val s = vm.state) {
            UiState.Loading -> Loading()
            is UiState.Error -> ErrorBox(s.message, { vm.search(false) })
            is UiState.Ready ->
                if (s.data.isEmpty()) EmptyBox("Nenhuma obra com tradução em PT-BR encontrada com esses filtros.")
                else LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(s.data, key = { it.id }) { m -> MangaCard(m, onClick = { onOpenManga(m.id) }) }
                    if (vm.loadingMore) item(span = { GridItemSpan(3) }) {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
        }
    }

    if (showFilters) {
        ModalBottomSheet(
            onDismissRequest = { showFilters = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = ScanColors.Surface,
        ) {
            FilterSheet(
                initial = vm.filter,
                genres = vm.genres,
                onApply = { vm.apply(it); showFilters = false },
                onClear = { vm.clearFilters(); showFilters = false },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(initial: MangaFilter, genres: List<Genre>, onApply: (MangaFilter) -> Unit, onClear: () -> Unit) {
    var f by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Filtros", style = MaterialTheme.typography.titleLarge)

            Text("Ordenar por", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SortOrder.entries.forEach { o ->
                    FilterChip(selected = f.sort == o, onClick = { f = f.copy(sort = o) }, label = { Text(o.label) })
                }
            }

            Text("Situação", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PubStatus.entries.forEach { st ->
                    FilterChip(
                        selected = st in f.status,
                        onClick = { f = f.copy(status = if (st in f.status) f.status - st else f.status + st) },
                        label = { Text(st.label) },
                    )
                }
            }

            Text("Gêneros", style = MaterialTheme.typography.titleMedium)
            if (genres.isEmpty()) Text("Carregando gêneros…", color = ScanColors.TextMuted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                genres.forEach { g ->
                    FilterChip(
                        selected = g.id in f.genres,
                        onClick = { f = f.copy(genres = if (g.id in f.genres) f.genres - g.id else f.genres + g.id) },
                        label = { Text(g.name) },
                    )
                }
            }
            Text(
                "Todos os resultados já são filtrados para obras com capítulos em PT-BR.",
                style = MaterialTheme.typography.bodySmall,
                color = ScanColors.TextMuted,
            )
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onClear, modifier = Modifier.weight(1f)) { Text("Limpar") }
            Button(onClick = { onApply(f) }, modifier = Modifier.weight(1f)) { Text("Aplicar") }
        }
    }
}
