package br.com.mangaq.reader

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.max
import kotlin.math.min

/**
 * Encontra onde há texto na página (balões, narração, placas) com o ML Kit
 * Text Recognition — modelo latino embutido no app, roda offline.
 *
 * Retorna retângulos normalizados (0..1 da página), já com uma margem para
 * incluir o fundo do balão, e unidos quando se sobrepõem.
 */
object TextRegionDetector {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun detect(bitmap: Bitmap): List<Rect> {
        val src = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val w = src.width.toFloat()
        val h = src.height.toFloat()
        val result = recognizer.process(InputImage.fromBitmap(src, 0)).await()
        if (src !== bitmap) src.recycle()

        val blocks = result.textBlocks
            .filter { b -> b.text.count { it.isLetterOrDigit() } >= 2 } // ignora ruído e números de página isolados
            .mapNotNull { b -> b.boundingBox }
            .map { r -> Rect(r.left / w, r.top / h, r.right / w, r.bottom / h) }
            .filter { it.width > 0.01f && it.height > 0.006f }
            .map { it.padded() }

        return merge(blocks).sortedWith(compareBy({ it.top }, { it.left }))
    }

    /** Margem proporcional ao bloco, para pegar o contorno do balão junto. */
    private fun Rect.padded(): Rect {
        val px = width * 0.12f + 0.008f
        val py = height * 0.12f + 0.008f
        return Rect(max(0f, left - px), max(0f, top - py), min(1f, right + px), min(1f, bottom + py))
    }

    /** Une blocos que se sobrepõem (linhas do mesmo balão detectadas separadas). */
    private fun merge(rects: List<Rect>): List<Rect> {
        val out = rects.toMutableList()
        var changed = true
        while (changed) {
            changed = false
            loop@ for (i in out.indices) for (j in i + 1 until out.size) {
                if (out[i].overlaps(out[j])) {
                    val a = out[i]
                    val b = out[j]
                    out[i] = Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom))
                    out.removeAt(j)
                    changed = true
                    break@loop
                }
            }
        }
        return out
    }
}
