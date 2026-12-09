package br.com.mangaq.ui.profile

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.com.mangaq.appContainer
import br.com.mangaq.data.model.MangaFilter
import br.com.mangaq.profile.FavoriteWork
import br.com.mangaq.profile.Profile
import br.com.mangaq.profile.ProfileRepository
import br.com.mangaq.sync.SyncStatus
import br.com.mangaq.ui.components.CoverImage
import br.com.mangaq.ui.theme.AppColors
import br.com.mangaq.ui.theme.AppType
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** Página inicial do app: perfil, 4 favoritas e vínculo com o Google. */
@Composable
fun ProfileScreen(onOpenManga: (String) -> Unit) {
    val container = appContainer()
    val profile by container.profiles.profile.collectAsState(initial = Profile())
    val read by container.settings.readChapters.collectAsState(initial = emptySet())
    val history by container.settings.history.collectAsState(initial = emptyList())
    val favorites by container.settings.favorites.collectAsState(initial = emptySet())
    val scope = rememberCoroutineScope()

    var editing by remember { mutableStateOf(false) }
    var pickingSlot by remember { mutableStateOf<Int?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { container.profiles.setPhoto(uri) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        // --- Cabeçalho ---------------------------------------------------------
        Column(
            Modifier.fillMaxWidth().padding(top = 32.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Avatar(profile, onClick = {
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
            Text(
                profile.nick.ifBlank { "Seu nick" },
                style = MaterialTheme.typography.headlineMedium,
                color = if (profile.nick.isBlank()) AppColors.TextFaint else AppColors.Text,
            )
            Text(
                profile.bio.ifBlank { "Escreva algo sobre você (até ${ProfileRepository.BIO_MAX} caracteres)." },
                style = MaterialTheme.typography.bodyMedium,
                color = AppColors.TextMuted,
                textAlign = TextAlign.Center,
            )
            OutlinedButton(onClick = { editing = true }) { Text("Editar perfil") }
        }

        // --- Números ------------------------------------------------------------
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("${read.size}", "capítulos lidos")
            Stat("${history.size}", "obras iniciadas")
            Stat("${favorites.size}", "na biblioteca")
        }

        // --- 4 favoritas --------------------------------------------------------
        Text("Minhas 4 favoritas", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
        Text(
            "Toque num espaço vazio para escolher. Segure uma obra para trocar ou remover.",
            style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (slot in 0 until 4) {
                val work = profile.top4.getOrNull(slot)
                FavoriteSlot(
                    work = work,
                    modifier = Modifier.weight(1f),
                    onOpen = { work?.let { onOpenManga(it.mangaId) } },
                    onPick = { pickingSlot = if (work == null) profile.top4.size.coerceAtMost(3) else slot },
                    onRemove = { work?.let { w -> scope.launch { container.profiles.removeFavorite(w.mangaId) } } },
                )
            }
        }

        // --- Conta Google -------------------------------------------------------
        GoogleCard(Modifier.padding(20.dp))
    }

    if (editing) EditProfileDialog(profile, onDismiss = { editing = false }) { nick, bio ->
        scope.launch { container.profiles.setNickAndBio(nick, bio) }
        editing = false
    }

    pickingSlot?.let { slot ->
        PickFavoriteSheet(onDismiss = { pickingSlot = null }) { work ->
            scope.launch { container.profiles.setFavorite(slot, work) }
            pickingSlot = null
        }
    }
}

@Composable
private fun Avatar(profile: Profile, onClick: () -> Unit) {
    val context = LocalContext.current
    Box(contentAlignment = Alignment.BottomEnd) {
        Box(
            Modifier.size(112.dp).clip(CircleShape).background(AppColors.SurfaceHigh).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (profile.photoPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(File(profile.photoPath))
                        .memoryCacheKey("profile-${profile.updatedAt}")
                        .diskCachePolicy(CachePolicy.DISABLED)
                        .build(),
                    contentDescription = "Foto do perfil",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Outlined.Person, contentDescription = "Escolher foto", tint = AppColors.TextFaint, modifier = Modifier.size(56.dp))
            }
        }
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.CameraAlt, contentDescription = "Trocar foto", tint = AppColors.OnAccent, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = AppType.monoLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = AppColors.TextMuted)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteSlot(work: FavoriteWork?, modifier: Modifier, onOpen: () -> Unit, onPick: () -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box {
            if (work == null) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp))
                        .border(1.5.dp, AppColors.Border, RoundedCornerShape(10.dp))
                        .clickable(onClick = onPick),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Add, contentDescription = "Escolher favorita", tint = AppColors.TextMuted) }
            } else {
                CoverImage(
                    work.coverUrl,
                    Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                        .combinedClickable(onClick = onOpen, onLongClick = { menu = true }, onLongClickLabel = "Trocar ou remover"),
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Trocar") }, onClick = { menu = false; onPick() })
                DropdownMenuItem(text = { Text("Remover") }, onClick = { menu = false; onRemove() })
            }
        }
        Text(
            work?.title ?: "",
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 28.dp),
        )
    }
}

@Composable
private fun EditProfileDialog(profile: Profile, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var nick by remember { mutableStateOf(profile.nick) }
    var bio by remember { mutableStateOf(profile.bio) }
    val nickOk = nick.trim().length in 3..ProfileRepository.NICK_MAX
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar perfil") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = nick,
                    onValueChange = { nick = it.take(ProfileRepository.NICK_MAX) },
                    label = { Text("Nick") },
                    singleLine = true,
                    isError = nick.isNotEmpty() && !nickOk,
                    supportingText = { Text("3 a ${ProfileRepository.NICK_MAX} caracteres") },
                )
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.replace("\n", " ").take(ProfileRepository.BIO_MAX) },
                    label = { Text("Descrição") },
                    minLines = 2,
                    supportingText = { Text("${bio.length}/${ProfileRepository.BIO_MAX}") },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(nick, bio) }, enabled = nickOk || nick.isEmpty()) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Escolher favorita: obras do histórico ou busca na MangaDex. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickFavoriteSheet(onDismiss: () -> Unit, onPick: (FavoriteWork) -> Unit) {
    val container = appContainer()
    val history by container.settings.history.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<FavoriteWork>?>(null) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(400)
        loading = true
        results = runCatching {
            container.repository.search(MangaFilter(query = query)).items.map { FavoriteWork(it.id, it.title, it.coverUrl) }
        }.getOrDefault(emptyList())
        loading = false
    }

    val works = results ?: history.map { FavoriteWork(it.mangaId, it.mangaTitle, it.coverUrl) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = AppColors.Surface) {
        Column(Modifier.fillMaxWidth().heightIn(min = 400.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Buscar obra…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
            Text(
                if (results == null) "Do seu histórico" else "Resultados",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                works.isEmpty() -> Text(
                    if (results == null) "Você ainda não leu nada. Busque uma obra acima." else "Nada encontrado.",
                    color = AppColors.TextMuted, modifier = Modifier.padding(20.dp),
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(works, key = { it.mangaId }) { w ->
                        Column(Modifier.clickable { onPick(w) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            CoverImage(w.coverUrl, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
                            Text(w.title, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Vínculo com o Google para salvar o progresso na nuvem. */
@Composable
private fun GoogleCard(modifier: Modifier) {
    val container = appContainer()
    val accounts = container.accounts
    val account by accounts.account.collectAsState()
    val status by container.sync.status.collectAsState()
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppColors.Surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Conta Google", style = MaterialTheme.typography.titleMedium)
        val acc = account
        when {
            !accounts.isConfigured -> Text(
                "O login com Google ainda não está ativo nesta versão. Por enquanto seu perfil e progresso ficam salvos só neste celular.",
                style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
            )
            acc == null -> {
                Text(
                    "Vincule sua conta para salvar perfil, histórico e capítulos lidos na nuvem e continuar em outro celular.",
                    style = MaterialTheme.typography.bodySmall, color = AppColors.TextMuted,
                )
                Button(
                    enabled = !busy && activity != null,
                    onClick = {
                        busy = true
                        error = null
                        scope.launch {
                            try { accounts.signIn(activity!!) } catch (e: Exception) { error = e.message }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy) "Entrando…" else "Vincular com Google") }
            }
            else -> {
                Text("${acc.name ?: "Conta Google"}\n${acc.email.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    when (val s = status) {
                        SyncStatus.Off -> "Sincronização desligada"
                        SyncStatus.Syncing -> "Sincronizando…"
                        is SyncStatus.Synced -> "Progresso salvo na nuvem"
                        is SyncStatus.Failed -> "Falha ao sincronizar: ${s.message}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status is SyncStatus.Failed) MaterialTheme.colorScheme.error else AppColors.TextMuted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { container.sync.syncNowAsync() }, modifier = Modifier.weight(1f)) { Text("Sincronizar") }
                    OutlinedButton(onClick = { accounts.signOut() }, modifier = Modifier.weight(1f)) { Text("Desvincular") }
                }
            }
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}
