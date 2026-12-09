package br.com.scanbr

import android.app.Application
import br.com.scanbr.data.MangaRepository
import br.com.scanbr.data.api.MangaDexApi
import br.com.scanbr.data.prefs.SettingsRepository
import br.com.scanbr.reader.BalloonDetector
import br.com.scanbr.reader.HeuristicBalloonDetector
import br.com.scanbr.reader.YoloBalloonDetector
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
            chain.proceed(chain.request().newBuilder().header("User-Agent", "ScanBR-Android/0.2").build())
        }
        .build()

    val repository = MangaRepository(MangaDexApi.create(http))
    val settings = SettingsRepository(app)

    val imageLoader: ImageLoader = ImageLoader.Builder(app)
        .okHttpClient(http)
        .crossfade(true)
        .memoryCache { MemoryCache.Builder(app).maxSizePercent(0.25).build() }
        .diskCache { DiskCache.Builder().directory(app.cacheDir.resolve("pages")).maxSizeBytes(512L * 1024 * 1024).build() }
        .build()

    /** IA quando o modelo existe em assets; senão, heurística. Carregado sob demanda. */
    val balloonDetector: BalloonDetector by lazy { YoloBalloonDetector.create(app) ?: HeuristicBalloonDetector }
}

class ScanBrApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader = container.imageLoader
}
