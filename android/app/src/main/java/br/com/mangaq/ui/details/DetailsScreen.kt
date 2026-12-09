package br.com.mangaq.ui.details

import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RemoveDone
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.mangaq.appContainer
import br.com.mangaq.data.MangaRepository
import br.com.mangaq.data.model.Chapter
import br.com.mangaq.data.model.Manga
import br.com.mangaq.ui.components.Chip
import br.com.mangaq.ui.components.CoverImage
import br.com.mangaq.ui.components.EmptyBox
import br.com.mangaq.ui.components.ErrorBox
import br.com.mangaq.ui.components.Loading
import br.com.mangaq.ui.components.UiState
import br.com.mangaq.ui.components.friendly
import br.com.mangaq.ui.home.relativeTime
import br.com.mangaq.ui.theme.AppColors
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

data class DetailsData(val manga: Manga, val chapters: List<Chapter>)

class DetailsViewModel(private val repo: MangaRepository, private val mangaId: String) : ViewModel() {
    var state by mutableStateOf<UiState<DetailsData>>(UiState.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set
    var newestFirst by mutableStateOf(true)
        private set
    /** null = todas as scans. */
    var scanFilter by mutableStateOf<String?>(null)

    init { load() }

    fun toggleOrder() { newestFirst = !newestFirst }
    fun refresh() { refreshing = true; load(silent = true) }

    fun load(silent: Boolean = false) {
        if (!silent) state = UiState.Loading
        viewModelScope.launch {
            try {
                state = UiState.Ready(coroutineScope {
                    val m = async { repo.manga(mangaId) }
                    val c = async { repo.chapters(mangaId) }
                    DetailsData(m.await(), c.await())
                })
            } catch (e: Exception) {
                if (!silent) state = UiState.Error(e.friendly())
            } finally { refreshing = false }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DetailsScreen(mangaId: String, onBack: () -> Unit, onOpenChapter: (String, String) -> Unit) {
    val container = appContainer()
    val vm: DetailsViewModel = viewModel(key = mangaId) { DetailsViewModel(container.repository, mangaId) }
    val favorites by container.settings.favorites.collectAsState(initial = emptySet())
    val read by container.settings.readChapters.collectAsState(initial = emptySet())
    val progress by container.settings.progress(mangaId).collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    when (val s = vm.state) {
        UiState.Loading -> Loading()
        is UiState.Error -> ErrorBox(s.message, { vm.load() })
        is UiState.Ready -> {
            val m = s.data.manga
            val scans = remember(s.data.chapters) { s.data.chapters.map { it.scanGroup }.distinct() }
            val filtered = s.data.chapters.filter { vm.scanFilter == null || it.scanGroup == vm.scanFilter }
            val chapters = if (vm.newestFirst) filtered else filtered.asReversed()
            val isFav = m.id in favorites
            val continueId = progress?.chapterId ?: s.data.chapters.lastOrNull()?.id
            val continueLabel = progress?.let { "Continuar · ${it.chapterLabel}" } ?: "Começar a ler"
            var menu by remember { mutableStateOf(false) }
            var expanded by remember { mutableStateOf(false) }

            PullToRefreshBox(isRefreshing = vm.refreshing, onRefresh = vm::refresh, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize()) {
                    // --- Cabeçalho com capa desfocada ao fundo ---------------------
                    item {
                        Box(Modifier.fillMaxWidth()) {
                            AsyncImage(
                                model = m.coverUrl, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize().blur(28.dp),
                            )
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0xB30F1115), AppColors.Background))))
                            Column(Modifier.fillMaxWidth().statusBarsPadding().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Voltar") }
                                    Box(Modifier.weight(1f))
                                    IconButton(onClick = {
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, "${m.title} — https://mangadex.org/title/${m.id}")
                                        }
                                        context.startActivity(Intent.createChooser(send, "Compartilhar"))
                                    }) { Icon(Icons.Outlined.Share, "Compartilhar") }
                                    Box {
                                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Mais opções") }
                                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                            DropdownMenuItem(
                                                text = { Text("Marcar todos como lidos") },
                                                leadingIcon = { Icon(Icons.Outlined.DoneAll, null) },
                                                onClick = { menu = false; scope.launch { container.settings.setRead(s.data.chapters.map { it.id }, true) } },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Marcar todos como não lidos") },
                                                leadingIcon = { Icon(Icons.Outlined.RemoveDone, null) },
                                                onClick = { menu = false; scope.launch { container.settings.setRead(s.data.chapters.map { it.id }, false) } },
                                            )
                                        }
                                    }
                                }
                                Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    CoverImage(m.coverUrl, Modifier.size(width = 112.dp, height = 162.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(m.title, style = MaterialTheme.typography.titleLarge) // título original
                                        if (m.authors.isNotEmpty()) Text(m.authors.joinToString(), style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
                                        Text(
                                            listOfNotNull(m.type.label.dropLast(1), m.status, m.year?.toString()).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
                                        )
                                        Text("${s.data.chapters.size} capítulos em PT-BR", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
                                    }
                                }
                                Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Button(
                                        onClick = { continueId?.let { onOpenChapter(m.id, it) } },
                                        enabled = continueId != null,
                                        modifier = Modifier.weight(1f).height(48.dp),
                                    ) { Text(continueLabel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    IconButton(onClick = { scope.launch { container.settings.toggleFavorite(m.id) } }) {
                                        Icon(
                                            if (isFav) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                            contentDescription = if (isFav) "Remover da biblioteca" else "Adicionar à biblioteca",
                                            tint = if (isFav) MaterialTheme.colorScheme.primary else AppColors.Text,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // --- Sinopse e gêneros ----------------------------------------
                    item {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (m.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                m.tags.forEach { Chip(it) }
                            }
                            m.synopsis?.let { text ->
                                if (m.synopsisIsFallback) Chip("Sinopse indisponível em PT-BR · exibindo em inglês")
                                Text(
                                    text, style = MaterialTheme.typography.bodyMedium, color = AppColors.TextMuted,
                                    maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.animateContentSize().clickable { expanded = !expanded },
                                )
                                Text(if (expanded) "Mostrar menos" else "Mostrar mais", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { expanded = !expanded })
                            }
                        }
                    }

                    // --- Cabeçalho da lista ----------------------------------------
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Capítulos", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Chip("Somente PT-BR")
                            TextButton(onClick = vm::toggleOrder) { Text(if (vm.newestFirst) "Mais novos" else "Mais antigos") }
                        }
                    }
                    if (scans.size > 1) item {
                        LazyRow(
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item { FilterChip(selected = vm.scanFilter == null, onClick = { vm.scanFilter = null }, label = { Text("Todas as scans") }) }
                            items(scans) { sc -> FilterChip(selected = vm.scanFilter == sc, onClick = { vm.scanFilter = sc }, label = { Text(sc) }) }
                        }
                    }
                    if (chapters.isEmpty()) item { EmptyBox("Nenhum capítulo em PT-BR hospedado na MangaDex.") }

                    // --- Capítulos -----------------------------------------------
                    items(chapters, key = { it.id }) { c ->
                        val isRead = c.id in read
                        val isCurrent = progress?.chapterId == c.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { onOpenChapter(m.id, c.id) },
                                    onLongClick = { scope.launch { container.settings.setRead(listOf(c.id), !isRead) } },
                                    onLongClickLabel = if (isRead) "Marcar como não lido" else "Marcar como lido",
                                )
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    c.label, fontWeight = FontWeight.SemiBold,
                                    color = if (isRead && !isCurrent) AppColors.TextFaint else AppColors.Text,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text("${c.scanGroup} · ${relativeTime(c.readableAt)}", style = MaterialTheme.typography.bodySmall, color = AppColors.TextFaint)
                            }
                            when {
                                isCurrent -> Text("Lendo · pág. ${progress!!.page + 1}/${progress!!.totalPages}",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                isRead -> Text("Lido", style = MaterialTheme.typography.labelSmall, color = AppColors.TextFaint)
                            }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = AppColors.Border)
                    }
                }
            }
        }
    }
}
