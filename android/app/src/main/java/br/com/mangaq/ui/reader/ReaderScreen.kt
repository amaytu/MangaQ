package br.com.mangaq.ui.reader

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.mangaq.appContainer
import br.com.mangaq.data.model.ReadingDirection
import br.com.mangaq.data.prefs.ReaderSettings
import br.com.mangaq.data.prefs.SettingsRepository
import br.com.mangaq.reader.FlipPager
import br.com.mangaq.reader.PageRole
import br.com.mangaq.reader.TapZone
import br.com.mangaq.reader.rememberFlipState
import br.com.mangaq.ui.components.ErrorBox
import br.com.mangaq.ui.components.Loading
import br.com.mangaq.ui.components.UiState
import br.com.mangaq.ui.theme.AppColors
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

private val FULL = Rect(0f, 0f, 1f, 1f)

/** Margem em volta do balão para não cortar o contorno nem o rabicho. */
private fun Rect.padded(): Rect {
    val px = width * 0.18f + 0.02f
    val py = height * 0.18f + 0.02f
    return Rect((left - px).coerceAtLeast(0f), (top - py).coerceAtLeast(0f), (right + px).coerceAtMost(1f), (bottom + py).coerceAtMost(1f))
}

@Composable
fun ReaderScreen(mangaId: String, chapterId: String, onBack: () -> Unit, onOpenChapter: (String) -> Unit) {
    val container = appContainer()
    val context = LocalContext.current.applicationContext
    val vm: ReaderViewModel = viewModel(key = chapterId) { ReaderViewModel(context, container, mangaId, chapterId) }
    val settings by container.settings.settings.collectAsState(initial = ReaderSettings())

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (val s = vm.state) {
            UiState.Loading -> Loading()
            is UiState.Error -> ErrorBox(s.message, vm::load)
            is UiState.Ready -> ReaderContent(vm, s.data, settings, container.settings, onBack, onOpenChapter)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderContent(
    vm: ReaderViewModel,
    data: ReaderData,
    settings: ReaderSettings,
    settingsRepo: SettingsRepository,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    var showUi by remember { mutableStateOf(settings.showReaderControls) }
    var showSheet by remember { mutableStateOf(false) }
    var showEnd by remember { mutableStateOf(false) }

    val vertical = vm.direction == ReadingDirection.VERTICAL
    val rtl = vm.direction == ReadingDirection.RIGHT_TO_LEFT
    val guided = vm.guidedAvailable(data.manga.type, settings) && !vertical

    val flip = rememberFlipState(data.initialPage) { data.pages.size }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = data.initialPage)
    var balloonIndex by remember { mutableIntStateOf(-1) }
    val focus = remember { Animatable(FULL, Rect.VectorConverter) }

    val currentPage = if (vertical) list.firstVisibleItemIndex else flip.page

    // --- Efeitos -----------------------------------------------------------

    LaunchedEffect(showUi) {
        val ctrl = WindowCompat.getInsetsController((view.context as Activity).window, view)
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showUi) ctrl.show(WindowInsetsCompat.Type.systemBars()) else ctrl.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(settings.keepScreenOn) {
        view.keepScreenOn = settings.keepScreenOn
        onDispose {
            view.keepScreenOn = false
            WindowCompat.getInsetsController((view.context as Activity).window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Nova página: zoom resetado, progresso salvo, próximas páginas pré-carregadas e analisadas.
    LaunchedEffect(currentPage, guided) {
        balloonIndex = -1
        showEnd = false
        focus.snapTo(FULL)
        vm.onPageShown(currentPage)
        for (i in currentPage + 1..minOf(currentPage + 2, data.pages.lastIndex)) {
            context.imageLoader.enqueue(ImageRequest.Builder(context).data(data.pages[i]).build())
        }
        if (guided) for (i in currentPage..minOf(currentPage + 2, data.pages.lastIndex)) vm.prepare(i)
    }

    LaunchedEffect(balloonIndex) {
        val target = vm.balloons[flip.page].orEmpty().getOrNull(balloonIndex)?.padded() ?: FULL
        focus.animateTo(target, tween(420, easing = FastOutSlowInEasing))
    }

    LaunchedEffect(vertical) {
        if (vertical) list.scrollToItem(flip.page) else flip.jumpTo(list.firstVisibleItemIndex)
    }

    // --- Navegação por toque -----------------------------------------------

    val flipMs = if (settings.pageFlip) 560 else 300

    fun forward() = scope.launch {
        if (flip.isTurning) return@launch
        if (showEnd) { data.nextChapter?.let { onOpenChapter(it.id) }; return@launch }
        if (guided) {
            val balloons = vm.balloonsFor(flip.page) // espera a IA se ainda estiver analisando
            if (balloonIndex < balloons.lastIndex) { balloonIndex++; return@launch }
            if (balloonIndex >= 0) {
                focus.animateTo(FULL, tween(280))
                balloonIndex = -1
            }
        }
        if (flip.canNext) flip.next(flipMs) else showEnd = true
    }

    fun backward() = scope.launch {
        if (flip.isTurning) return@launch
        if (showEnd) { showEnd = false; return@launch }
        if (guided && balloonIndex >= 0) { balloonIndex--; return@launch } // 0 -> -1 = página inteira
        when {
            flip.canPrev -> flip.prev(flipMs)
            data.prevChapter != null -> onOpenChapter(data.prevChapter.id)
        }
    }

    // --- Conteúdo -----------------------------------------------------------

    if (vertical) {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { showUi = !showUi } }) {
            itemsIndexed(data.pages, key = { _, url -> url }) { _, url -> StripPage(url) }
            item { EndCard(data, onOpenChapter, Modifier.padding(vertical = 48.dp)) }
        }
    } else Box(Modifier.fillMaxSize()) {
        FlipPager(
            state = flip,
            pageCount = data.pages.size,
            flipEnabled = settings.pageFlip,
            rightToLeft = rtl,
            dragEnabled = balloonIndex < 0 && !showEnd,
            onTap = { zone ->
                when (zone) {
                    TapZone.CENTER -> showUi = !showUi
                    TapZone.RIGHT -> if (rtl) backward() else forward()
                    TapZone.LEFT -> if (rtl) forward() else backward()
                }
            },
        ) { index, role ->
            PageImage(url = data.pages[index], focus = if (role == PageRole.CURRENT) ({ focus.value }) else ({ FULL }))
        }
        AnimatedVisibility(visible = showEnd, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0xE60F1115)), contentAlignment = Alignment.Center) {
                EndCard(data, onOpenChapter)
            }
        }
    }

    // --- Barras -------------------------------------------------------------

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = showUi,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier.fillMaxWidth().background(AppColors.Background).statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Voltar") }
                Column(Modifier.weight(1f)) {
                    Text(data.manga.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${data.chapter.label} · ${data.chapter.scanGroup} · PT-BR",
                        style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { showSheet = true }) { Icon(Icons.Outlined.Tune, "Opções de leitura") }
            }
        }

        AnimatedVisibility(
            visible = showUi,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier.fillMaxWidth().background(AppColors.Background).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (guided) {
                    val n = vm.balloons[flip.page]?.size
                    Text(
                        when {
                            n == null || vm.isAnalyzing(flip.page) -> "Analisando balões desta página…"
                            balloonIndex >= 0 -> "Balão ${balloonIndex + 1} de $n · toque na lateral para seguir"
                            n > 0 -> "$n balões nesta página · toque na lateral para ampliar"
                            else -> "Nenhum balão detectado nesta página"
                        },
                        style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${currentPage + 1}", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
                    Slider(
                        value = currentPage.toFloat(),
                        onValueChange = { v ->
                            val i = v.roundToInt()
                            scope.launch { if (vertical) list.scrollToItem(i) else flip.jumpTo(i) }
                        },
                        valueRange = 0f..maxOf(1, data.pages.lastIndex).toFloat(),
                        steps = maxOf(0, data.pages.size - 2),
                        modifier = Modifier.weight(1f).graphicsLayer { scaleX = if (rtl) -1f else 1f },
                    )
                    Text("${data.pages.size}", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { data.prevChapter?.let { onOpenChapter(it.id) } },
                        enabled = data.prevChapter != null,
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) { Text("Cap. anterior") }
                    OutlinedButton(
                        onClick = { data.nextChapter?.let { onOpenChapter(it.id) } },
                        enabled = data.nextChapter != null,
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) { Text("Próximo cap.") }
                }
            }
        }
    }

    // --- Opções rápidas -----------------------------------------------------

    if (showSheet) {
        ModalBottomSheet(onDismissRequest = { showSheet = false }, containerColor = AppColors.Surface) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
                Text("Opções de leitura", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Text("Sentido", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted, modifier = Modifier.padding(horizontal = 20.dp))
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ReadingDirection.LEFT_TO_RIGHT to "Esq → Dir",
                        ReadingDirection.RIGHT_TO_LEFT to "Dir → Esq",
                        ReadingDirection.VERTICAL to "Vertical",
                    ).forEach { (d, label) ->
                        FilterChip(selected = vm.direction == d, onClick = { vm.direction = d; vm.resetBalloons() }, label = { Text(label) })
                    }
                }
                SheetToggle("Animação de folhear", settings.pageFlip) { scope.launch { settingsRepo.setPageFlip(it) } }
                SheetToggle("Zoom nos balões (HQs)", settings.balloonZoom) { scope.launch { settingsRepo.setBalloonZoom(it) } }
                SheetToggle("Manter tela ligada", settings.keepScreenOn) { scope.launch { settingsRepo.setKeepScreenOn(it) } }
            }
        }
    }
}

@Composable
private fun SheetToggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) = ListItem(
    headlineContent = { Text(title) },
    trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
    colors = ListItemDefaults.colors(containerColor = AppColors.Surface),
)

/** Cartão de fim de capítulo. */
@Composable
private fun EndCard(data: ReaderData, onOpenChapter: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Surface)
            .border(1.dp, AppColors.Border, RoundedCornerShape(16.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Fim do ${data.chapter.label}", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        val next = data.nextChapter
        if (next != null) {
            Text("Próximo: ${next.label}\n${next.scanGroup}", color = AppColors.TextMuted, textAlign = TextAlign.Center)
            Button(onClick = { onOpenChapter(next.id) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Ler próximo capítulo") }
        } else {
            Text("Você está em dia! Não há mais capítulos em PT-BR por enquanto.", color = AppColors.TextMuted, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Página do modo paginado. A imagem ocupa o maior espaço possível mantendo a proporção,
 * e a "câmera" (focus, em coordenadas 0..1 da página) define zoom e enquadramento.
 */
@Composable
private fun PageImage(url: String, focus: () -> Rect) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val cw = constraints.maxWidth.toFloat()
        val ch = constraints.maxHeight.toFloat()
        var ratio by remember(url) { mutableStateOf<Float?>(null) }
        var failed by remember(url) { mutableStateOf(false) }
        val r = ratio

        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onSuccess = { st ->
                val size = st.painter.intrinsicSize
                if (size.isSpecified && size.height > 0f) ratio = size.width / size.height
            },
            onError = { failed = true },
            modifier = (if (r != null) Modifier.aspectRatio(r) else Modifier.fillMaxSize())
                .graphicsLayer {
                    if (r == null || size.width <= 0f || size.height <= 0f) return@graphicsLayer
                    val f = focus()
                    val bw = size.width
                    val bh = size.height
                    val s = min(cw / (f.width * bw), ch / (f.height * bh)).coerceIn(1f, 4f)
                    scaleX = s
                    scaleY = s
                    translationX = (0.5f - f.center.x) * bw * s
                    translationY = (0.5f - f.center.y) * bh * s
                },
        )
        if (r == null && !failed) CircularProgressIndicator(Modifier.size(36.dp))
        if (failed) Text("Não foi possível carregar a página.", color = AppColors.TextMuted)
    }
}

/** Página do modo vertical (manhwa / tira longa). */
@Composable
private fun StripPage(url: String) {
    var ratio by remember(url) { mutableStateOf<Float?>(null) }
    val r = ratio
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        onSuccess = { st ->
            val size = st.painter.intrinsicSize
            if (size.isSpecified && size.height > 0f) ratio = size.width / size.height
        },
        modifier = Modifier.fillMaxWidth().then(if (r != null) Modifier.aspectRatio(r) else Modifier.height(480.dp)),
    )
}
