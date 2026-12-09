package br.com.mangaq.ui.reader

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.mutableIntStateOf
import br.com.mangaq.reader.TextRegionDetector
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

/** Mesma requisição usada para exibir e pré-carregar: resolução original (o trecho ampliado fica nítido). */
private fun pageRequest(context: android.content.Context, url: String) =
    ImageRequest.Builder(context).data(url).allowHardware(false).size(coil.size.Size.ORIGINAL).build()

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
    val enlargeAvailable = vm.textEnlargeAvailable(settings)

    val flip = rememberFlipState(data.initialPage) { data.pages.size }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = data.initialPage)

    // Balão ampliado, um por vez, em ordem de leitura:
    //  - deslizar para cima: amplia o próximo (ou volta ao último que estava ampliado);
    //  - deslizar para baixo: tira o aumento, mas lembra qual era.
    var selected by remember { mutableIntStateOf(-1) }   // índice do balão atual na página (-1 = nenhum ainda)
    var showing by remember { mutableStateOf(false) }    // o balão selecionado está ampliado agora?
    val pop = remember { Animatable(0f) }
    LaunchedEffect(showing, selected) {
        if (showing) { pop.snapTo(0f); pop.animateTo(1f, tween(220)) } else pop.animateTo(0f, tween(160))
    }
    val ordered = remember(vm.textRegions[flip.page], rtl) {
        vm.textRegions[flip.page]?.let { TextRegionDetector.readingOrder(it, rtl) }
    }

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

    // Nova página: progresso salvo, próximas páginas pré-carregadas (e com OCR, se o modo estiver ligado).
    LaunchedEffect(currentPage) {
        selected = -1
        showing = false
        showEnd = false
        vm.onPageShown(currentPage)
        for (i in currentPage + 1..minOf(currentPage + 2, data.pages.lastIndex)) {
            context.imageLoader.enqueue(pageRequest(context, data.pages[i]))
        }
        if (enlargeAvailable) for (i in currentPage..minOf(currentPage + 2, data.pages.lastIndex)) vm.prepareText(i)
    }

    LaunchedEffect(vertical) {
        if (vertical) list.scrollToItem(flip.page) else flip.jumpTo(list.firstVisibleItemIndex)
    }

    // --- Navegação por toque -----------------------------------------------

    val flipMs = if (settings.pageFlip) 560 else 300

    fun forward() = scope.launch {
        if (flip.isTurning) return@launch
        if (showEnd) { data.nextChapter?.let { onOpenChapter(it.id) }; return@launch }
        if (flip.canNext) flip.next(flipMs) else showEnd = true
    }

    fun backward() = scope.launch {
        if (flip.isTurning) return@launch
        if (showEnd) { showEnd = false; return@launch }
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
            dragEnabled = !showEnd,
            onVerticalSwipe = if (enlargeAvailable) ({ up ->
                if (!up) showing = false
                else scope.launch {
                    val regions = TextRegionDetector.readingOrder(vm.textFor(flip.page), rtl) // espera o OCR se preciso
                    if (regions.isEmpty()) return@launch
                    selected = when {
                        !showing && selected >= 0 -> selected.coerceAtMost(regions.lastIndex) // volta ao que estava
                        else -> (selected + 1).coerceAtMost(regions.lastIndex)              // próximo
                    }
                    showing = true
                }
            }) else null,
            onTap = { zone ->
                when (zone) {
                    TapZone.CENTER -> showUi = !showUi
                    TapZone.RIGHT -> if (rtl) backward() else forward()
                    TapZone.LEFT -> if (rtl) forward() else backward()
                }
            },
        ) { index, role ->
            PageImage(
                url = data.pages[index],
                region = if (role == PageRole.CURRENT) ordered?.getOrNull(selected) else null,
                scale = settings.textScale,
                amount = { if (role == PageRole.CURRENT) pop.value else 0f },
            )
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
                if (enlargeAvailable) {
                    Text(
                        when {
                            ordered == null -> "Lendo os textos desta página…"
                            ordered.isEmpty() -> "Nenhum balão de fala encontrado nesta página"
                            showing -> "Balão ${selected + 1} de ${ordered.size} · ↑ próximo · ↓ fechar"
                            else -> "${ordered.size} balões · deslize para cima para ampliar"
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
                        FilterChip(selected = vm.direction == d, onClick = { vm.direction = d }, label = { Text(label) })
                    }
                }
                SheetToggle("Animação de folhear", settings.pageFlip) { scope.launch { settingsRepo.setPageFlip(it) } }
                SheetToggle("Aumentar textos ao deslizar para cima", settings.textEnlarge) { scope.launch { settingsRepo.setTextEnlarge(it) } }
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
 * Página do modo paginado: a imagem ocupa o maior espaço possível mantendo a proporção.
 * Com o modo "textos ampliados" ([amount] > 0), cada região de texto encontrada pelo OCR
 * é redesenhada maior, centralizada no mesmo lugar, por cima do desenho.
 */
@Composable
private fun PageImage(url: String, region: Rect?, scale: Float, amount: () -> Float) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        var ratio by remember(url) { mutableStateOf<Float?>(null) }
        var image by remember(url) { mutableStateOf<ImageBitmap?>(null) }
        var failed by remember(url) { mutableStateOf(false) }
        val r = ratio

        AsyncImage(
            model = remember(url) { pageRequest(context, url) },
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onSuccess = { st ->
                val size = st.painter.intrinsicSize
                if (size.isSpecified && size.height > 0f) ratio = size.width / size.height
                image = (st.result.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
            },
            onError = { failed = true },
            modifier = (if (r != null) Modifier.aspectRatio(r) else Modifier.fillMaxSize())
                .drawWithContent {
                    drawContent()
                    val a = amount()
                    val img = image
                    if (a <= 0f || img == null || region == null) return@drawWithContent
                    drawEnlargedText(img, listOf(region), 1f + (scale - 1f) * a, a)
                },
        )
        if (r == null && !failed) CircularProgressIndicator(Modifier.size(36.dp))
        if (failed) Text("Não foi possível carregar a página.", color = AppColors.TextMuted)
    }
}

/** Desenha cada trecho de texto ampliado no mesmo lugar, limitado às bordas da página. */
private fun DrawScope.drawEnlargedText(img: ImageBitmap, regions: List<Rect>, factor: Float, alpha: Float) {
    val radius = CornerRadius(10.dp.toPx())
    for (reg in regions) {
        val src = IntRect(
            (reg.left * img.width).toInt(), (reg.top * img.height).toInt(),
            (reg.right * img.width).toInt().coerceAtMost(img.width), (reg.bottom * img.height).toInt().coerceAtMost(img.height),
        )
        if (src.width <= 0 || src.height <= 0) continue
        var dw = reg.width * size.width * factor
        var dh = reg.height * size.height * factor
        val fit = min(1f, min(size.width * 0.98f / dw, size.height * 0.98f / dh))
        dw *= fit
        dh *= fit
        val left = (reg.center.x * size.width - dw / 2).coerceIn(0f, size.width - dw)
        val top = (reg.center.y * size.height - dh / 2).coerceIn(0f, size.height - dh)

        // sombra suave para destacar o trecho ampliado do desenho de trás
        drawRoundRect(Color.Black.copy(alpha = 0.35f * alpha), Offset(left + 3f, top + 4f), Size(dw, dh), radius)
        drawImage(
            img,
            srcOffset = IntOffset(src.left, src.top), srcSize = IntSize(src.width, src.height),
            dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(dw.toInt(), dh.toInt()),
            filterQuality = FilterQuality.High,
        )
        drawRoundRect(Color.Black.copy(alpha = 0.5f * alpha), Offset(left, top), Size(dw, dh), radius, style = Stroke(1.5.dp.toPx()))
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
