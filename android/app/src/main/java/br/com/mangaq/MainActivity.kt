package br.com.mangaq

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.mangaq.ui.navigation.AppNav
import br.com.mangaq.ui.theme.AppColors
import br.com.mangaq.ui.theme.MangaQTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val crash = CrashReporter.lastCrash(this)
        setContent {
            MangaQTheme {
                var report by remember { mutableStateOf(crash) }
                val r = report
                if (r != null) CrashScreen(r) { CrashReporter.clear(this); report = null }
                else AppNav()
            }
        }
    }
}

/** Mostra o erro do último crash para o usuário copiar/enviar. */
@Composable
private fun CrashScreen(report: String, onContinue: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = AppColors.Background) {
        Column(Modifier.safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("O MangaQ fechou inesperadamente", style = MaterialTheme.typography.titleLarge)
            Text("Copie o erro abaixo e envie para o desenvolvedor.", color = AppColors.TextMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("Copiar erro") }
                OutlinedButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, report) }
                    context.startActivity(Intent.createChooser(send, "Enviar erro"))
                }) { Text("Compartilhar") }
                OutlinedButton(onClick = onContinue) { Text("Continuar") }
            }
            SelectionContainer(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(report, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = AppColors.TextMuted)
            }
        }
    }
}

/** Acesso ao container a partir de qualquer Composable. */
@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as MangaQApp).container
