package br.com.mangaq.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.com.mangaq.data.model.Manga
import br.com.mangaq.ui.theme.AppColors
import coil.compose.AsyncImage

/** Estado genérico de carregamento das telas. */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Error(val message: String) : UiState<Nothing>
    data class Ready<T>(val data: T) : UiState<T>
}

fun Throwable.friendly(): String = when {
    isDnsBlocked() -> "A MangaDex está bloqueada pela sua rede (o DNS respondeu 0.0.0.0). " +
        "Verifique o DNS privado, bloqueadores de anúncios ou VPN do aparelho, ou tente outra rede."
    else -> friendlyBase()
}

/** Bloqueadores de DNS respondem 0.0.0.0/127.0.0.1 para domínios bloqueados. */
private fun Throwable.isDnsBlocked(): Boolean =
    generateSequence(this) { it.cause }.any { e ->
        e is java.net.ConnectException && (e.message?.contains("/0.0.0.0") == true || e.message?.contains("localhost/127.0.0.1") == true)
    }

private fun Throwable.friendlyBase(): String = when (this) {
    is java.net.UnknownHostException -> "Sem conexão com a internet."
    is java.net.SocketTimeoutException -> "A MangaDex demorou para responder."
    is java.net.ConnectException -> "Não foi possível conectar à MangaDex."
    is retrofit2.HttpException -> if (code() == 429) "Muitas requisições. Aguarde alguns segundos." else "Erro do servidor (${code()})."
    else -> message ?: "Erro inesperado."
}

@Composable
fun CoverImage(url: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.SurfaceHigh),
    )
}

/** Card de capa + título original (grades). */
@Composable
fun MangaCard(manga: Manga, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CoverImage(manga.coverUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
        Text(
            manga.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Tela carregando: o livro de mangá sendo folheado (assets/loading_book.gif), pequeno e centralizado. */
@Composable
fun Loading(modifier: Modifier = Modifier, text: String? = "Folheando a estante…") =
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AsyncImage(
                model = "file:///android_asset/loading_book.gif",
                contentDescription = "Carregando",
                modifier = Modifier.width(120.dp).aspectRatio(200f / 157f),
            )
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted)
        }
    }

@Composable
fun ErrorBox(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(message, textAlign = TextAlign.Center, color = AppColors.TextMuted)
            Button(onClick = onRetry) { Text("Tentar novamente") }
        }
    }

@Composable
fun EmptyBox(message: String, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(message, textAlign = TextAlign.Center, color = AppColors.TextMuted)
    }

@Composable
fun Chip(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = AppColors.TextMuted,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(AppColors.SurfaceHigh)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )

/** Chama [onLoadMore] quando faltam poucos itens para o fim da grade (rolagem infinita). */
@Composable
fun LoadMoreEffect(state: androidx.compose.foundation.lazy.grid.LazyGridState, enabled: Boolean, onLoadMore: () -> Unit) {
    val shouldLoad by androidx.compose.runtime.remember(state) {
        androidx.compose.runtime.derivedStateOf {
            val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= state.layoutInfo.totalItemsCount - 6
        }
    }
    androidx.compose.runtime.LaunchedEffect(shouldLoad, enabled) { if (shouldLoad && enabled) onLoadMore() }
}

/** Barrinha de progresso fina. */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(AppColors.SurfaceHigh)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(4.dp).background(MaterialTheme.colorScheme.primary))
    }
