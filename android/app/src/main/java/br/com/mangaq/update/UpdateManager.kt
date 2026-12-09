package br.com.mangaq.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import br.com.mangaq.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** Versão publicada nas Releases do GitHub. */
data class AppRelease(val version: String, val apkUrl: String, val sizeBytes: Long, val notes: String)

/**
 * Atualização pelo próprio app (sem a Play Store):
 * 1. consulta as Releases do repositório e pega a versão mais nova que tenha APK;
 * 2. baixa o APK para o cache;
 * 3. abre o instalador do Android (o usuário só confirma "Atualizar").
 *
 * Instalação silenciosa não é permitida pelo Android para apps fora da loja.
 * As versões precisam ser assinadas com a mesma chave (ver signingConfigs no Gradle).
 */
class UpdateManager(private val context: Context, private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }
    private val dir get() = File(context.cacheDir, "updates").apply { mkdirs() }

    val currentVersion: String = BuildConfig.VERSION_NAME

    /** Retorna a release mais nova se for maior que a instalada; null se já está atualizado. */
    suspend fun check(): AppRelease? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=15")
            .header("Accept", "application/vnd.github+json")
            .build()
        val body = http.newCall(req).execute().use { res ->
            when {
                res.code == 404 -> throw UpdateException("Não foi possível ver as versões publicadas. O repositório precisa ser público.")
                res.code == 403 -> throw UpdateException("O GitHub limitou as consultas. Tente de novo em alguns minutos.")
                !res.isSuccessful -> throw UpdateException("Falha ao consultar atualizações (HTTP ${res.code}).")
                else -> res.body?.string().orEmpty()
            }
        }
        val latest = json.decodeFromString<List<GhRelease>>(body)
            .filter { !it.draft }
            .mapNotNull { r ->
                val apk = r.assets.firstOrNull { it.name.endsWith(".apk") } ?: return@mapNotNull null
                AppRelease(r.tagName.removePrefix("v"), apk.downloadUrl, apk.size, r.body.orEmpty())
            }
            .maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
        latest?.takeIf { compareVersions(it.version, currentVersion) > 0 }
    }

    /** Baixa o APK reportando o progresso (0..1). */
    suspend fun download(release: AppRelease, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() } // limpa downloads antigos
        val out = File(dir, "MangaQ-${release.version}.apk")
        val req = Request.Builder().url(release.apkUrl).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw UpdateException("Falha ao baixar a atualização (HTTP ${res.code}).")
            val body = res.body ?: throw UpdateException("Download vazio.")
            val total = body.contentLength().takeIf { it > 0 } ?: release.sizeBytes
            body.byteStream().use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        out
    }

    /** O Android exige que o usuário autorize o app a instalar outros apps (uma vez). */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings() {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Abre o instalador do sistema com o APK baixado. */
    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    companion object {
        /** Compara "0.2.10" com "0.2.9" numericamente. */
        fun compareVersions(a: String, b: String): Int {
            val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(pa.size, pb.size)) {
                val d = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
                if (d != 0) return d
            }
            return 0
        }
    }

    @Serializable
    private data class GhRelease(
        @SerialName("tag_name") val tagName: String,
        val draft: Boolean = false,
        val body: String? = null,
        val assets: List<GhAsset> = emptyList(),
    )

    @Serializable
    private data class GhAsset(
        val name: String,
        val size: Long = 0,
        @SerialName("browser_download_url") val downloadUrl: String,
    )
}

class UpdateException(message: String) : IOException(message)
