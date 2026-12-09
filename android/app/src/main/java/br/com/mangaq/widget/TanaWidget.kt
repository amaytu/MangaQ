package br.com.mangaq.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.text.TextAlign
import androidx.glance.layout.width
import androidx.glance.layout.Row
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.LocalSize
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import br.com.mangaq.MainActivity
import br.com.mangaq.MangaQApp
import br.com.mangaq.R
import br.com.mangaq.data.prefs.HistoryEntry
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Widget "Continuar lendo" na tela inicial do Android.
 * Mostra a capa do volume que está sendo lido, o nome e o capítulo;
 * o toque abre o leitor exatamente onde parou.
 */
class TanaWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact // recalcula a capa para cada tamanho do widget

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as MangaQApp).container
        val history = container.settings.history.first()
        runCatching { preload(context) } // capas antes de compor (o widget não carrega imagens sozinho)

        provideContent {
            val chosen = currentState(MANGA_KEY)
            val entry = when (chosen) {
                null, LAST -> history.firstOrNull()
                else -> history.firstOrNull { it.mangaId == chosen }
            }
            Content(context, entry, entry?.let { loaded[it.coverUrl] })
        }
    }

    /** Capas já baixadas (por URL), preenchidas antes de compor. */
    private val loaded = HashMap<String?, Bitmap?>()

    @Composable
    private fun Content(context: Context, entry: HistoryEntry?, coverBitmap: Bitmap?) {
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (entry != null) {
                putExtra(MainActivity.EXTRA_MANGA, entry.mangaId)
                putExtra(MainActivity.EXTRA_CHAPTER, entry.chapterId)
            }
        }
        val root = GlanceModifier.fillMaxSize().background(INK).cornerRadius(18.dp).padding(PAD).clickable(actionStartActivity(open))
        if (entry == null) {
            Box(root, contentAlignment = Alignment.Center) {
                Text("Comece a ler algo no Tana para aparecer aqui", style = TextStyle(color = ColorProvider(PAPER_MUTED), fontSize = 12.sp))
            }
            return
        }

        // A capa nunca é cortada: o tamanho dela é calculado a partir do espaço do widget
        // e da proporção real da imagem; o que sobra vira borda e espaço para o texto.
        val size = LocalSize.current
        val w = size.width - PAD * 2
        val h = size.height - PAD * 2
        val ratio = coverBitmap?.let { it.width.toFloat() / it.height } ?: (2f / 3f) // largura/altura
        val sideBySide = w - h * ratio >= SIDE_TEXT_MIN

        if (sideBySide) {
            // largo ou quadrado (3x3, 4x2…): capa inteira à esquerda, texto à direita
            Row(root, verticalAlignment = Alignment.CenterVertically) {
                Cover(entry, coverBitmap, DpSize(h * ratio, h))
                Column(GlanceModifier.defaultWeight().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Info(entry, titleLines = if (h >= 140.dp) 3 else 2, big = h >= 140.dp)
                }
            }
        } else {
            // estreito (2x3…): capa inteira em cima, centralizada, texto embaixo
            val coverH = minOf(h - BOTTOM_TEXT, w / ratio).coerceAtLeast(40.dp)
            Column(root, horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                Cover(entry, coverBitmap, DpSize(coverH * ratio, coverH))
                Spacer(GlanceModifier.height(6.dp))
                Info(entry, titleLines = 1, big = false, centered = true)
            }
        }
    }

    @Composable
    private fun Cover(entry: HistoryEntry, bitmap: Bitmap?, size: DpSize) {
        Box(
            GlanceModifier.width(size.width).height(size.height).cornerRadius(10.dp).background(CHARCOAL),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(ImageProvider(bitmap), contentDescription = entry.mangaTitle, contentScale = ContentScale.Fit,
                    modifier = GlanceModifier.fillMaxSize().cornerRadius(10.dp))
            } else {
                Image(ImageProvider(R.drawable.tana_logo), contentDescription = null, modifier = GlanceModifier.height(40.dp))
            }
        }
    }

    @Composable
    private fun Info(entry: HistoryEntry, titleLines: Int, big: Boolean, centered: Boolean = false) {
        val align = if (centered) TextAlign.Center else TextAlign.Start
        Text(entry.mangaTitle, maxLines = titleLines,
            style = TextStyle(color = ColorProvider(PAPER), fontSize = if (big) 15.sp else 13.sp, fontWeight = FontWeight.Bold, textAlign = align))
        Spacer(GlanceModifier.height(4.dp))
        val cap = entry.chapterLabel.substringBefore(" · ")
        val page = "pág. ${entry.page + 1}/${entry.totalPages}"
        if (big) {
            Text(cap, maxLines = 1, style = TextStyle(color = ColorProvider(BLUE), fontSize = 13.sp, fontWeight = FontWeight.Medium))
            Text(page, maxLines = 1, style = TextStyle(color = ColorProvider(PAPER_MUTED), fontSize = 12.sp))
            Spacer(GlanceModifier.height(8.dp))
            LinearProgressIndicator(
                progress = if (entry.totalPages > 0) (entry.page + 1f) / entry.totalPages else 0f,
                modifier = GlanceModifier.fillMaxWidth().height(4.dp),
                color = ColorProvider(BLUE), backgroundColor = ColorProvider(CHARCOAL),
            )
            Spacer(GlanceModifier.height(8.dp))
            Text("Toque para continuar", maxLines = 1, style = TextStyle(color = ColorProvider(PAPER_MUTED), fontSize = 11.sp))
        } else {
            Text("$cap · $page", maxLines = 1, style = TextStyle(color = ColorProvider(BLUE), fontSize = 11.sp, textAlign = align))
        }
    }

    /** Baixa (com cache do Coil) as capas das obras que algum widget pode mostrar. */
    internal suspend fun preload(context: Context) {
        val container = (context.applicationContext as MangaQApp).container
        for (h in container.settings.history.first().take(30)) {
            val url = h.coverUrl ?: continue
            if (loaded.containsKey(url)) continue
            val req = ImageRequest.Builder(context).data(url).size(360, 540).allowHardware(false).build()
            loaded[url] = (container.imageLoader.execute(req) as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
        }
    }

    companion object {
        /** Obra escolhida para este widget (ou [LAST] = sempre a última lida). */
        val MANGA_KEY: Preferences.Key<String> = stringPreferencesKey("widget_manga")
        const val LAST = "__last__"

        private val PAD = 10.dp
        /** Largura mínima que sobra ao lado da capa para pôr o texto à direita. */
        private val SIDE_TEXT_MIN = 72.dp
        /** Altura reservada para título + capítulo quando o texto fica embaixo. */
        private val BOTTOM_TEXT = 40.dp

        private val INK = Color(0xFF14171E)
        private val CHARCOAL = Color(0xFF212733)
        private val PAPER = Color(0xFFE9E4DE)
        private val PAPER_MUTED = Color(0xFFADA8A1)
        private val BLUE = Color(0xFF5B7BF6)

        private val instance = TanaWidget()

        /** Atualiza todos os widgets (chamado ao ler, trocar de capítulo e ao configurar). */
        fun refreshAll(context: Context) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching {
                    instance.preload(context)
                    instance.updateAll(context)
                }
            }
        }

        internal val shared get() = instance
    }
}

class TanaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TanaWidget.shared

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        TanaWidget.refreshAll(context)
    }
}
