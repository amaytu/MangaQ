package br.com.mangaq.reader

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class TapZone { LEFT, CENTER, RIGHT }

/** Fração mínima da largura arrastada para virar a página (~1,5%). */
private const val MIN_DRAG = 0.015f

/** Papel que cada página exerce durante a troca. */
enum class PageRole { CURRENT, UNDER, TURNING }

/**
 * Estado do leitor paginado.
 * progress:  0 = parado;  0..1 = virando para a PRÓXIMA;  0..-1 = voltando para a ANTERIOR.
 */
@Stable
class FlipState(initialPage: Int, private val pageCount: () -> Int) {
    var page by mutableIntStateOf(initialPage)
        internal set
    var progress by mutableFloatStateOf(0f)
        internal set

    val isTurning get() = progress != 0f
    val canNext get() = page < pageCount() - 1
    val canPrev get() = page > 0

    suspend fun next(durationMs: Int = 520) { if (canNext) settle(1f, durationMs) }
    suspend fun prev(durationMs: Int = 520) { if (canPrev) settle(-1f, durationMs) }

    suspend fun jumpTo(index: Int) {
        Snapshot.withMutableSnapshot { page = index.coerceIn(0, maxOf(0, pageCount() - 1)); progress = 0f }
    }

    internal suspend fun settle(target: Float, durationMs: Int = 380) {
        val remaining = abs(target - progress).coerceAtLeast(0.15f)
        animate(progress, target, animationSpec = tween((durationMs * remaining).toInt(), easing = FastOutSlowInEasing)) { v, _ ->
            progress = v
        }
        // Troca de página e reset do progresso no MESMO snapshot: sem frame piscando.
        Snapshot.withMutableSnapshot {
            when {
                target > 0f -> page++
                target < 0f -> page--
            }
            progress = 0f
        }
    }
}

@Composable
fun rememberFlipState(initialPage: Int = 0, pageCount: () -> Int) =
    remember { FlipState(initialPage, pageCount) }

/**
 * Leitor paginado com animação de folhear.
 *
 * - flipEnabled = true: a página vira em 3D em torno da lombada (esquerda em HQ, direita em mangá),
 *   revelando a próxima por baixo com sombra.
 * - flipEnabled = false: a página desliza por cima da próxima.
 * - Toques são repassados por [onTap] para o leitor decidir (balões, UI, troca de página).
 */
@Composable
fun FlipPager(
    state: FlipState,
    pageCount: Int,
    flipEnabled: Boolean,
    rightToLeft: Boolean,
    dragEnabled: Boolean,
    onTap: (TapZone) -> Unit,
    modifier: Modifier = Modifier,
    /** Deslize vertical: true = para cima, false = para baixo. null desativa. */
    onVerticalSwipe: ((up: Boolean) -> Unit)? = null,
    /** Arrasto além da última (forward = true) ou da primeira página (false): troca de capítulo. */
    onEdgeDrag: ((forward: Boolean) -> Unit)? = null,
    pageContent: @Composable (index: Int, role: PageRole) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val tap by rememberUpdatedState(onTap)
    val swipe by rememberUpdatedState(onVerticalSwipe)
    val edge by rememberUpdatedState(onEdgeDrag)
    val forwardSign = if (rightToLeft) 1f else -1f // arrastar p/ esquerda avança em HQ; p/ direita em mangá

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .background(br.com.mangaq.ui.theme.AppColors.ReaderBackground)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    val f = pos.x / size.width
                    tap(if (f < 0.3f) TapZone.LEFT else if (f > 0.7f) TapZone.RIGHT else TapZone.CENTER)
                }
            }
            .pointerInput(Unit) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onVerticalDrag = { change, amount ->
                        if (swipe != null) change.consume()
                        dy += amount
                    },
                    onDragEnd = {
                        val threshold = 48.dp.toPx()
                        when {
                            dy < -threshold -> swipe?.invoke(true)
                            dy > threshold -> swipe?.invoke(false)
                        }
                    },
                )
            }
            .pointerInput(dragEnabled, rightToLeft, pageCount) {
                if (!dragEnabled) return@pointerInput
                var total = 0f // arrasto acumulado no sentido de leitura (fração da largura)
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { change, dx ->
                        change.consume()
                        total += forwardSign * dx / size.width
                        var p = state.progress + forwardSign * dx / size.width
                        if (!state.canNext) p = p.coerceAtMost(0f)
                        if (!state.canPrev) p = p.coerceAtLeast(0f)
                        state.progress = p.coerceIn(-1f, 1f)
                    },
                    onDragEnd = {
                        // Na última/primeira página: o arrasto troca de capítulo
                        if (!state.canNext && total > MIN_DRAG) edge?.invoke(true)
                        if (!state.canPrev && total < -MIN_DRAG) edge?.invoke(false)
                        val p = state.progress
                        val target = when {
                            // Qualquer arrasto lateral (além do "touch slop") já vira a página.
                            p > MIN_DRAG -> 1f
                            p < -MIN_DRAG -> -1f
                            else -> 0f
                        }
                        scope.launch { state.settle(target) }
                    },
                    onDragCancel = { scope.launch { state.settle(0f) } },
                )
            },
    ) {
        val p = state.progress
        val current = state.page

        // Camadas de baixo para cima. Estrutura fixa + key(index) = imagens não recarregam.
        val layers: List<Pair<Int, PageRole>> = when {
            p > 0f && current + 1 < pageCount -> listOf(current + 1 to PageRole.UNDER, current to PageRole.TURNING)
            p < 0f && current - 1 >= 0 -> listOf(current to PageRole.UNDER, current - 1 to PageRole.TURNING)
            else -> listOf(current to PageRole.CURRENT)
        }
        // Quanto a página de cima já "saiu": 0 = plana, 1 = virada.
        val turned = if (p >= 0f) p else 1f + p

        for ((index, role) in layers) {
            key(index) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (role != PageRole.TURNING) return@graphicsLayer
                            if (flipEnabled) {
                                cameraDistance = 14f * density
                                transformOrigin = if (rightToLeft) TransformOrigin(1f, 0.5f) else TransformOrigin(0f, 0.5f)
                                rotationY = (if (rightToLeft) 90f else -90f) * turned
                            } else {
                                translationX = (if (rightToLeft) 1f else -1f) * turned * size.width
                            }
                        }
                        .drawWithContent {
                            drawContent()
                            // Sombra: escurece a página de baixo e o verso da página que vira.
                            val shade = when (role) {
                                PageRole.UNDER -> (1f - turned) * 0.55f
                                PageRole.TURNING -> if (flipEnabled) turned * 0.45f else 0f
                                PageRole.CURRENT -> 0f
                            }
                            if (shade > 0f) drawRect(Color.Black.copy(alpha = shade))
                        },
                ) {
                    pageContent(index, role)
                }
            }
        }
    }
}
