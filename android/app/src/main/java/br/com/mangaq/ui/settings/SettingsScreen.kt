package br.com.mangaq.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.com.mangaq.appContainer
import br.com.mangaq.data.model.ReadingDirection
import br.com.mangaq.data.prefs.ReaderSettings
import br.com.mangaq.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val container = appContainer()
    val repo = container.settings
    val s by repo.settings.collectAsState(initial = ReaderSettings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var cacheMb by remember { mutableStateOf<Long?>(null) }
    var confirmHistory by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        cacheMb = withContext(Dispatchers.IO) { (container.imageLoader.diskCache?.size ?: 0L) / (1024 * 1024) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Ajustes", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp))

        Section("Leitor")
        Toggle("Animação de folhear", "A página vira como num livro. Desligado: a página desliza.", s.pageFlip) {
            scope.launch { repo.setPageFlip(it) }
        }
        Toggle(
            "Aumentar textos",
            "Deslize para cima na página: balões e textos aumentam no lugar. Deslize para baixo para voltar. Só no modo paginado (no vertical, deslizar rola a página).",
            s.textEnlarge,
        ) { scope.launch { repo.setTextEnlarge(it) } }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tamanho do aumento", color = if (s.textEnlarge) AppColors.Text else AppColors.TextFaint)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1.5f to "1,5×", 1.8f to "1,8×", 2.2f to "2,2×").forEach { (v, label) ->
                    FilterChip(
                        selected = kotlin.math.abs(s.textScale - v) < 0.01f,
                        enabled = s.textEnlarge,
                        onClick = { scope.launch { repo.setTextScale(v) } },
                        label = { Text(label) },
                    )
                }
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sentido de leitura dos mangás")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ReadingDirection.RIGHT_TO_LEFT to "Direita → esquerda",
                    ReadingDirection.LEFT_TO_RIGHT to "Esquerda → direita",
                    ReadingDirection.VERTICAL to "Vertical",
                ).forEach { (d, label) ->
                    FilterChip(selected = s.mangaDirection == d, onClick = { scope.launch { repo.setMangaDirection(d) } }, label = { Text(label) })
                }
            }
            Text("Manhwas abrem na vertical.", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
        }
        Toggle("Mostrar controles ao abrir", "Barras do leitor visíveis ao abrir um capítulo. Desligado: toque no centro da página para mostrar.", s.showReaderControls) {
            scope.launch { repo.setShowReaderControls(it) }
        }
        Toggle("Manter tela ligada", "Evita que a tela apague durante a leitura.", s.keepScreenOn) {
            scope.launch { repo.setKeepScreenOn(it) }
        }

        Section("Dados e armazenamento")
        Toggle("Economia de dados", "Baixa as páginas em qualidade reduzida (menos MB por capítulo).", s.dataSaver) {
            scope.launch { repo.setDataSaver(it) }
        }
        Action("Limpar cache de imagens", cacheMb?.let { "$it MB em uso" } ?: "Calculando…") {
            scope.launch {
                withContext(Dispatchers.IO) {
                    container.imageLoader.memoryCache?.clear()
                    container.imageLoader.diskCache?.clear()
                }
                cacheMb = 0
                message = "Cache limpo."
            }
        }
        Action("Limpar histórico de leitura", "Remove o histórico e as marcações de capítulos lidos.") { confirmHistory = true }

        Section("Conteúdo")
        Info("Idioma dos capítulos", "Português (Brasil) — fixo")
        Info("Títulos", "Sempre no original (romanizado). O restante do app é em português.")

        Section("Sobre")
        Action("Dados fornecidos pela MangaDex", "mangadex.org — as traduções são feitas por grupos de scan.") {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://mangadex.org")))
        }
        Info("Reconhecimento de texto", "Google ML Kit Text Recognition (no aparelho, offline)")
        Info("Versão", "MangaQ 0.2.0")
    }

    if (confirmHistory) {
        AlertDialog(
            onDismissRequest = { confirmHistory = false },
            title = { Text("Limpar histórico?") },
            text = { Text("O progresso de leitura e as marcações de lidos serão apagados. Os favoritos continuam.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmHistory = false
                    scope.launch { repo.clearHistory(); message = "Histórico apagado." }
                }) { Text("Limpar") }
            },
            dismissButton = { TextButton(onClick = { confirmHistory = false }) { Text("Cancelar") } },
        )
    }
    message?.let { msg ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(color = AppColors.Border, modifier = Modifier.padding(top = 8.dp))
    Text(
        title.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Toggle(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title, color = if (enabled) AppColors.Text else AppColors.TextFaint) },
        supportingContent = { Text(subtitle, color = AppColors.TextMuted) },
        trailingContent = { Switch(checked = checked && enabled, onCheckedChange = onChange, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = AppColors.Background),
        modifier = Modifier.clickable(enabled = enabled) { onChange(!checked) },
    )
}

@Composable
private fun Info(title: String, subtitle: String) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = { Text(subtitle, color = AppColors.TextMuted) },
    colors = ListItemDefaults.colors(containerColor = AppColors.Background),
)

@Composable
private fun Action(title: String, subtitle: String, onClick: () -> Unit) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = { Text(subtitle, color = AppColors.TextMuted) },
    colors = ListItemDefaults.colors(containerColor = AppColors.Background),
    modifier = Modifier.clickable(onClick = onClick),
)
