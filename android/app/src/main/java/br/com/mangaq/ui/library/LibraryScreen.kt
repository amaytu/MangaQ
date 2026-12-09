package br.com.mangaq.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.com.mangaq.appContainer
import br.com.mangaq.data.model.Manga
import br.com.mangaq.data.prefs.HistoryEntry
import br.com.mangaq.ui.components.CoverImage
import br.com.mangaq.ui.components.EmptyBox
import br.com.mangaq.ui.components.ErrorBox
import br.com.mangaq.ui.components.Loading
import br.com.mangaq.ui.components.MangaCard
import br.com.mangaq.ui.components.ProgressLine
import br.com.mangaq.ui.components.UiState
import br.com.mangaq.ui.components.friendly
import br.com.mangaq.ui.theme.AppColors
import br.com.mangaq.ui.theme.AppType
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(onOpenManga: (String) -> Unit, onOpenChapter: (String, String) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        Text("Biblioteca", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp))
        PrimaryTabRow(selectedTabIndex = tab, containerColor = AppColors.Background) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Lendo") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Favoritos") })
        }
        when (tab) {
            0 -> HistoryTab(onOpenManga, onOpenChapter)
            else -> FavoritesTab(onOpenManga)
        }
    }
}

@Composable
private fun HistoryTab(onOpenManga: (String) -> Unit, onOpenChapter: (String, String) -> Unit) {
    val settings = appContainer().settings
    val history by settings.history.collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    val list = history ?: return Loading()
    if (list.isEmpty()) return EmptyBox("Sua estante ainda está vazia.\nO que você começar a ler aparece aqui.")

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list, key = { it.mangaId }) { h ->
            HistoryRow(
                h,
                onClick = { onOpenChapter(h.mangaId, h.chapterId) },
                onCover = { onOpenManga(h.mangaId) },
                onRemove = { scope.launch { settings.removeHistory(h.mangaId) } },
            )
        }
    }
}

@Composable
private fun HistoryRow(h: HistoryEntry, onClick: () -> Unit, onCover: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverImage(h.coverUrl, Modifier.size(width = 56.dp, height = 80.dp).clickable(onClick = onCover))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(h.mangaTitle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${h.chapterLabel} · pág. ${h.page + 1}/${h.totalPages}",
                style = AppType.monoSmall, color = AppColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(ago(h.updatedAt), style = AppType.monoSmall, color = AppColors.TextFaint)
            ProgressLine(h.fraction)
        }
        IconButton(onClick = onRemove) { Icon(Icons.Outlined.Close, "Remover do histórico", tint = AppColors.TextFaint) }
    }
}

private fun ago(millis: Long): String {
    val mins = (System.currentTimeMillis() - millis) / 60_000
    return when {
        mins < 1 -> "agora"
        mins < 60 -> "há $mins min"
        mins < 60 * 24 -> "há ${mins / 60} h"
        else -> "há ${mins / (60 * 24)} d"
    }
}

@Composable
private fun FavoritesTab(onOpenManga: (String) -> Unit) {
    val container = appContainer()
    val favorites by container.settings.favorites.collectAsState(initial = null)
    var state by remember { mutableStateOf<UiState<List<Manga>>>(UiState.Loading) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(favorites, reload) {
        val ids = favorites ?: return@LaunchedEffect
        if (state !is UiState.Ready) state = UiState.Loading
        state = try {
            UiState.Ready(container.repository.byIds(ids.toList()).sortedBy { it.title.lowercase() })
        } catch (e: Exception) { UiState.Error(e.friendly()) }
    }

    when (val s = state) {
        UiState.Loading -> Loading()
        is UiState.Error -> ErrorBox(s.message, { reload++ })
        is UiState.Ready ->
            if (s.data.isEmpty()) EmptyBox("Nenhum favorito.\nToque no marcador na página de uma obra para salvá-la aqui.")
            else LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(s.data, key = { it.id }) { m -> MangaCard(m, onClick = { onOpenManga(m.id) }) }
            }
    }
}
