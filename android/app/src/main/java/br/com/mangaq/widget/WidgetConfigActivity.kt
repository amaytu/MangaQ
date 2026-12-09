package br.com.mangaq.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import br.com.mangaq.MangaQApp
import br.com.mangaq.data.prefs.HistoryEntry
import br.com.mangaq.ui.components.CoverImage
import br.com.mangaq.ui.components.ProgressLine
import br.com.mangaq.ui.theme.AppColors
import br.com.mangaq.ui.theme.AppType
import br.com.mangaq.ui.theme.MangaQTheme
import kotlinx.coroutines.launch

/**
 * Abre ao adicionar (ou reconfigurar) o widget: o usuário escolhe qual obra ele mostra,
 * ou "a última que eu li".
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Se o usuário sair sem escolher, o widget não é adicionado.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        val container = (application as MangaQApp).container
        setContent {
            MangaQTheme {
                val history by container.settings.history.collectAsState(initial = emptyList())
                val scope = rememberCoroutineScope()

                fun choose(mangaId: String) = scope.launch {
                    val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(widgetId)
                    updateAppWidgetState(this@WidgetConfigActivity, glanceId) { it[TanaWidget.MANGA_KEY] = mangaId }
                    TanaWidget.shared.preload(this@WidgetConfigActivity)
                    TanaWidget.shared.update(this@WidgetConfigActivity, glanceId)
                    setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                    finish()
                }

                Surface(Modifier.fillMaxSize(), color = AppColors.Background) {
                    Column(Modifier.safeDrawingPadding()) {
                        Text(
                            "Escolha a obra do widget",
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp),
                        )
                        Text(
                            "Ele mostra a capa do volume que você está lendo. Toque nele para continuar de onde parou.",
                            style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { choose(TanaWidget.LAST) }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Outlined.History, contentDescription = null, tint = AppColors.Accent, modifier = Modifier.size(width = 56.dp, height = 40.dp))
                                    Column {
                                        Text("A última que eu li", fontWeight = FontWeight.SemiBold)
                                        Text("Muda sozinho conforme você lê", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
                                    }
                                }
                            }
                            if (history.isEmpty()) item {
                                Text(
                                    "Sua estante ainda está vazia. Comece a ler algo no Tana e volte aqui.",
                                    color = AppColors.TextMuted, modifier = Modifier.padding(vertical = 16.dp),
                                )
                            }
                            items(history, key = { it.mangaId }) { h -> Option(h) { choose(h.mangaId) } }
                        }
                    }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun Option(h: HistoryEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverImage(h.coverUrl, Modifier.size(width = 56.dp, height = 80.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(h.mangaTitle, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${h.chapterLabel} · pág. ${h.page + 1}/${h.totalPages}", style = AppType.monoSmall, color = AppColors.TextMuted, maxLines = 1)
            ProgressLine(h.fraction)
        }
    }
}
