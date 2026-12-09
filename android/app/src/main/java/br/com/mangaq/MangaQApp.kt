package br.com.mangaq

import android.app.Application
import br.com.mangaq.data.MangaRepository
import br.com.mangaq.data.api.MangaDexApi
import br.com.mangaq.data.prefs.SettingsRepository
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Container simples de dependências (sem framework de DI). */
class AppContainer(private val app: Application) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        // A MangaDex exige um User-Agent identificável.
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "Tana-Android/0.4").build())
        }
        .build()

    val repository = MangaRepository(MangaDexApi.create(http))
    val settings = SettingsRepository(app)
    val updates = br.com.mangaq.update.UpdateManager(app, http)
    val profiles = br.com.mangaq.profile.ProfileRepository(app)
    val accounts = br.com.mangaq.sync.AccountManager(app)
    val sync = br.com.mangaq.sync.SyncManager(accounts, settings, profiles)

    val imageLoader: ImageLoader = ImageLoader.Builder(app)
        .okHttpClient(http)
        .crossfade(true)
        .components {
            if (android.os.Build.VERSION.SDK_INT >= 28) add(coil.decode.ImageDecoderDecoder.Factory())
            else add(coil.decode.GifDecoder.Factory())
        }
        .memoryCache { MemoryCache.Builder(app).maxSizePercent(0.25).build() }
        .diskCache { DiskCache.Builder().directory(app.cacheDir.resolve("pages")).maxSizeBytes(512L * 1024 * 1024).build() }
        .build()
}

class MangaQApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this) // primeiro de tudo: registra qualquer crash
        container = AppContainer(this)
        container.sync.start() // sincroniza se houver conta Google vinculada
    }

    override fun newImageLoader(): ImageLoader = container.imageLoader
}
