package br.com.mangaq.reader

import android.content.Context
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import coil.size.Size

/**
 * Pedidos de imagem das páginas com TETO de tamanho.
 *
 * O Android recusa desenhar bitmaps acima de ~100 MB ("Canvas: trying to draw too large bitmap").
 * Algumas páginas (tiras longas de manhwa, páginas duplas gigantes) passam disso na resolução
 * original, então toda página é reduzida para caber no retângulo abaixo, mantendo a proporção.
 * 1600 x 4096 x 4 bytes = ~26 MB no pior caso.
 */
object PageImages {
    private const val MAX_W = 1600
    private const val MAX_H = 4096
    /** Tiras verticais podem ser bem mais altas; ainda abaixo do limite (1440 x 12000 x 4 = ~69 MB). */
    private const val STRIP_MAX_W = 1440
    private const val STRIP_MAX_H = 12000

    /** Página do modo paginado (também usada pelo OCR e pela pré-carga): software, para o OCR ler os pixels. */
    fun page(context: Context, url: String): ImageRequest =
        ImageRequest.Builder(context)
            .data(url)
            .allowHardware(false)
            .size(Size(MAX_W, MAX_H))
            .scale(Scale.FIT)
            .precision(Precision.EXACT)
            .build()

    /** Página do modo vertical (manhwa). */
    fun strip(context: Context, url: String): ImageRequest =
        ImageRequest.Builder(context)
            .data(url)
            .size(Size(STRIP_MAX_W, STRIP_MAX_H))
            .scale(Scale.FIT)
            .precision(Precision.EXACT)
            .build()
}
