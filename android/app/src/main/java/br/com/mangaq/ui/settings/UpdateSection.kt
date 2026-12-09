package br.com.mangaq.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.com.mangaq.appContainer
import br.com.mangaq.update.AppRelease
import br.com.mangaq.ui.theme.AppColors
import kotlinx.coroutines.launch
import java.io.File

private sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data object UpToDate : UpdateUi
    data class Available(val release: AppRelease) : UpdateUi
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateUi
    data class Ready(val release: AppRelease, val apk: File) : UpdateUi
    data class Failed(val message: String) : UpdateUi
}

/** Seção "Atualizações" em Ajustes: verifica, baixa e abre o instalador do Android. */
@Composable
fun UpdateSection() {
    val updates = appContainer().updates
    val scope = rememberCoroutineScope()
    var ui by remember { mutableStateOf<UpdateUi>(UpdateUi.Idle) }

    fun check() = scope.launch {
        ui = UpdateUi.Checking
        ui = try {
            updates.check()?.let { UpdateUi.Available(it) } ?: UpdateUi.UpToDate
        } catch (e: Exception) {
            UpdateUi.Failed(e.message ?: "Falha ao verificar.")
        }
    }

    fun install(release: AppRelease, apk: File) {
        if (!updates.canInstall()) {
            // Primeira vez: o Android pede para liberar "instalar apps desconhecidos" para o MangaQ.
            updates.openInstallPermissionSettings()
            ui = UpdateUi.Ready(release, apk)
        } else {
            updates.install(apk)
        }
    }

    fun download(release: AppRelease) = scope.launch {
        ui = UpdateUi.Downloading(release, 0f)
        ui = try {
            val apk = updates.download(release) { p -> ui = UpdateUi.Downloading(release, p) }
            install(release, apk)
            UpdateUi.Ready(release, apk)
        } catch (e: Exception) {
            UpdateUi.Failed(e.message ?: "Falha no download.")
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AppColors.Surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Atualizações", style = MaterialTheme.typography.titleMedium)
        Text("Versão instalada: ${updates.currentVersion}", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)

        when (val s = ui) {
            UpdateUi.Idle -> Button(onClick = { check() }, modifier = Modifier.fillMaxWidth()) { Text("Verificar atualizações") }
            UpdateUi.Checking -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Procurando versão nova…", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
            }
            UpdateUi.UpToDate -> {
                Text("Você já está na versão mais nova.", color = AppColors.TextMuted)
                OutlinedButton(onClick = { check() }, modifier = Modifier.fillMaxWidth()) { Text("Verificar de novo") }
            }
            is UpdateUi.Available -> {
                Text("Versão ${s.release.version} disponível", color = MaterialTheme.colorScheme.primary)
                if (s.release.notes.isNotBlank()) {
                    Text(s.release.notes, style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted, maxLines = 8, overflow = TextOverflow.Ellipsis)
                }
                Button(onClick = { download(s.release) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Baixar e atualizar (%.0f MB)".format(s.release.sizeBytes / 1_048_576f))
                }
            }
            is UpdateUi.Downloading -> {
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                Text("Baixando ${s.release.version}… ${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
            }
            is UpdateUi.Ready -> {
                Text(
                    if (updates.canInstall()) "Download concluído. Confirme a atualização na tela do Android."
                    else "Libere \"Instalar apps desconhecidos\" para o MangaQ e toque em Instalar.",
                    style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
                )
                Button(onClick = { install(s.release, s.apk) }, modifier = Modifier.fillMaxWidth()) { Text("Instalar ${s.release.version}") }
            }
            is UpdateUi.Failed -> {
                Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { check() }, modifier = Modifier.fillMaxWidth()) { Text("Tentar novamente") }
            }
        }
    }
}
