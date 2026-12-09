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
    override val sizeMode = SizeMode.Responsive(setOf(DpSize(110.dp, 170.dp), DpSize(180.dp, 260.dp)))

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
        Column(
            GlanceModifier.fillMaxSize().background(INK).cornerRadius(18.dp).padding(8.dp).clickable(actionStartActivity(open)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (entry == null) {
                Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Comece a ler algo no Tana para aparecer aqui",
                        style = TextStyle(color = ColorProvider(PAPER_MUTED), fontSize = 12.sp),
                    )
                }
                return@Column
            }
            Box(GlanceModifier.defaultWeight().fillMaxWidth().cornerRadius(12.dp).background(CHARCOAL), contentAlignment = Alignment.Center) {
                if (coverBitmap != null) {
                    Image(ImageProvider(coverBitmap), contentDescription = entry.mangaTitle, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxSize().cornerRadius(12.dp))
                } else {
                    Image(ImageProvider(R.drawable.tana_logo), contentDescription = null, modifier = GlanceModifier.height(48.dp))
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Text(
                entry.mangaTitle,
                maxLines = 1,
                style = TextStyle(color = ColorProvider(PAPER), fontSize = 13.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                "${entry.chapterLabel.substringBefore(" · ")} · pág. ${entry.page + 1}/${entry.totalPages}",
                maxLines = 1,
                style = TextStyle(color = ColorProvider(BLUE), fontSize = 11.sp),
            )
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
