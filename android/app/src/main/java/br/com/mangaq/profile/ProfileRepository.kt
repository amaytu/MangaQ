package br.com.mangaq.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import br.com.mangaq.data.prefs.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min

/** Uma das 4 obras favoritas do perfil. */
@Serializable
data class FavoriteWork(val mangaId: String, val title: String, val coverUrl: String? = null)

data class Profile(
    val nick: String = "",
    val bio: String = "",
    /** Foto local (arquivo do app). */
    val photoPath: String? = null,
    val top4: List<FavoriteWork> = emptyList(),
    val updatedAt: Long = 0,
) {
    val isEmpty get() = nick.isBlank() && bio.isBlank() && photoPath == null && top4.isEmpty()
}

/** Perfil do usuário: nick, descrição (100 caracteres), foto e as 4 favoritas. */
class ProfileRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val top4Serializer = ListSerializer(FavoriteWork.serializer())
    private val photoFile get() = File(context.filesDir, "profile_photo.jpg")

    private object Keys {
        val nick = stringPreferencesKey("profile_nick")
        val bio = stringPreferencesKey("profile_bio")
        val photo = stringPreferencesKey("profile_photo")
        val top4 = stringPreferencesKey("profile_top4")
        val updated = longPreferencesKey("profile_updated")
    }

    val profile: Flow<Profile> = context.dataStore.data.map { p ->
        Profile(
            nick = p[Keys.nick].orEmpty(),
            bio = p[Keys.bio].orEmpty(),
            photoPath = p[Keys.photo]?.takeIf { File(it).exists() },
            top4 = p[Keys.top4]?.let { runCatching { json.decodeFromString(top4Serializer, it) }.getOrNull() }.orEmpty(),
            updatedAt = p[Keys.updated] ?: 0,
        )
    }

    suspend fun setNickAndBio(nick: String, bio: String) = edit {
        it[Keys.nick] = nick.trim().take(NICK_MAX)
        it[Keys.bio] = bio.trim().take(BIO_MAX)
    }

    /** Coloca a obra no espaço [slot] (0..3); se já estiver em outro espaço, move. */
    suspend fun setFavorite(slot: Int, work: FavoriteWork) = edit { p ->
        val cur = current(p).filterNot { it.mangaId == work.mangaId }.toMutableList()
        val index = slot.coerceIn(0, cur.size.coerceAtMost(3))
        if (index < cur.size) cur[index] = work else cur += work
        p[Keys.top4] = json.encodeToString(top4Serializer, cur.take(4))
    }

    suspend fun removeFavorite(mangaId: String) = edit { p ->
        p[Keys.top4] = json.encodeToString(top4Serializer, current(p).filterNot { it.mangaId == mangaId })
    }

    /** Copia a imagem escolhida, recortada em quadrado e reduzida para 512 px. */
    suspend fun setPhoto(uri: Uri) {
        val bmp = withContext(Dispatchers.IO) { decodeSquare(uri, 512) } ?: return
        withContext(Dispatchers.IO) { photoFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
        edit { it[Keys.photo] = photoFile.absolutePath }
    }

    suspend fun removePhoto() {
        photoFile.delete()
        edit { it.remove(Keys.photo) }
    }

    /** Atualiza título/capa das 4 favoritas, sem mexer na data de edição do perfil. */
    suspend fun refreshTop4Info(info: Map<String, Pair<String, String?>>) {
        context.dataStore.edit { p ->
            val cur = current(p)
            if (cur.none { it.mangaId in info }) return@edit
            p[Keys.top4] = json.encodeToString(top4Serializer, cur.map { w ->
                info[w.mangaId]?.let { (title, cover) -> w.copy(title = title, coverUrl = cover ?: w.coverUrl) } ?: w
            })
        }
    }

    // --- Sincronização -------------------------------------------------------------

    /** Foto pequena (256 px) em Base64, para caber no documento da nuvem. */
    suspend fun photoBase64(): String? = withContext(Dispatchers.IO) {
        if (!photoFile.exists()) return@withContext null
        val bmp = BitmapFactory.decodeFile(photoFile.path) ?: return@withContext null
        val small = Bitmap.createScaledBitmap(bmp, 256, 256, true)
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 80, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun top4Json(list: List<FavoriteWork>): String = json.encodeToString(top4Serializer, list)

    /** Aplica o perfil da nuvem (usado quando o remoto é mais novo). */
    suspend fun applyRemote(nick: String, bio: String, top4Json: String?, photoBase64: String?, updatedAt: Long) {
        if (photoBase64 != null) withContext(Dispatchers.IO) {
            runCatching { photoFile.writeBytes(Base64.decode(photoBase64, Base64.NO_WRAP)) }
        }
        context.dataStore.edit { p ->
            p[Keys.nick] = nick.take(NICK_MAX)
            p[Keys.bio] = bio.take(BIO_MAX)
            if (top4Json != null) p[Keys.top4] = top4Json
            if (photoBase64 != null) p[Keys.photo] = photoFile.absolutePath
            p[Keys.updated] = updatedAt
        }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { p ->
            block(p)
            p[Keys.updated] = System.currentTimeMillis()
        }
    }

    private fun current(p: androidx.datastore.preferences.core.Preferences): List<FavoriteWork> =
        p[Keys.top4]?.let { runCatching { json.decodeFromString(top4Serializer, it) }.getOrNull() }.orEmpty()

    private fun decodeSquare(uri: Uri, size: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (min(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
        val bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val side = min(bmp.width, bmp.height)
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        return Bitmap.createScaledBitmap(square, size, size, true)
    }

    companion object {
        const val NICK_MAX = 24
        const val BIO_MAX = 100
    }
}
