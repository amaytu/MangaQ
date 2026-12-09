package br.com.mangaq.reader

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Encontra o texto DE LEITURA da página (falas em balões e caixas de narração) e
 * devolve a região do balão/caixa inteiro, para ser ampliado no lugar.
 *
 * Passo 1 — OCR: Google ML Kit Text Recognition (modelo latino embutido, offline).
 *
 * Passo 2 — filtro "é texto de leitura?" (o OCR também acha texto no desenho:
 * placas, letreiros, onomatopeias). Um bloco só passa se:
 *  - tem palavras de verdade (≥ 2 letras) e o OCR leu com confiança razoável;
 *  - as linhas são horizontais (onomatopeias costumam ser tortas/estilizadas);
 *  - a altura da letra é de diálogo (nem letreiro gigante, nem ruído minúsculo);
 *  - o FUNDO em volta do texto é liso: claro (balão) ou escuro (caixa de narração).
 *    Texto desenhado na arte fica sobre retícula, traços e sombras — fundo irregular.
 *
 * Passo 3 — balão inteiro: a partir do fundo liso em volta do texto, preenche a área
 * de mesma cor até o contorno do balão. Se "vazar" (fundo aberto, sem contorno),
 * usa só o texto com margem.
 */
object TextRegionDetector {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    // Limiares de luminância (0..255) na imagem de análise
    private const val LIGHT = 185      // fundo de balão
    private const val DARK = 70        // fundo de caixa de narração escura
    private const val FILL_LIGHT = 165 // preenchimento do balão (um pouco mais tolerante)
    private const val FILL_DARK = 95

    private const val ANALYSIS_WIDTH = 720

    suspend fun detect(bitmap: Bitmap): List<Rect> {
        val src = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        try {
            val result = recognizer.process(InputImage.fromBitmap(src, 0)).await()
            val lum = Luma.of(src, ANALYSIS_WIDTH)
            val sx = lum.w.toFloat() / src.width
            val sy = lum.h.toFloat() / src.height

            val regions = result.textBlocks.mapNotNull { block ->
                classify(block, src.width, src.height, lum, sx, sy)
            }
            return merge(regions).sortedWith(compareBy({ it.top }, { it.left }))
        } finally {
            if (src !== bitmap) src.recycle()
        }
    }

    /** Região normalizada do balão/caixa se o bloco for texto de leitura; null se for texto do desenho. */
    private fun classify(block: Text.TextBlock, pageW: Int, pageH: Int, lum: Luma, sx: Float, sy: Float): Rect? {
        val box = block.boundingBox ?: return null
        val lines = block.lines.filter { it.boundingBox != null }
        if (lines.isEmpty()) return null

        // 1) palavras de verdade
        if (block.text.count { it.isLetter() } < 2) return null

        // 2) confiança e inclinação
        val confidence = lines.map { it.confidence }.average()
        if (confidence < 0.4) return null
        val angle = lines.map { abs(it.angle) }.average()
        if (angle > 12) return null

        // 3) altura da letra (mediana das linhas) relativa à página
        val lineH = lines.map { it.boundingBox!!.height() }.sorted()[lines.size / 2].toFloat() / pageH
        if (lineH < 0.006f || lineH > 0.06f) return null

        // 4) fundo liso em volta do texto
        val text = IntBox(
            (box.left * sx).roundToInt(), (box.top * sy).roundToInt(),
            (box.right * sx).roundToInt(), (box.bottom * sy).roundToInt(),
        ).clampTo(lum.w, lum.h)
        if (text.w < 3 || text.h < 3) return null
        val ring = max(2, (lineH * lum.h * 0.6f).roundToInt())
        val stats = lum.ringStats(text, ring)
        val lightBg = stats.light >= stats.dark
        val uniform = max(stats.light, stats.dark)
        if (uniform < 0.72f) return null

        // 5) balão inteiro (ou texto + margem, se o fundo for aberto)
        val balloon = lum.fillBalloon(text, ring, lightBg) ?: text.inflate(ring).clampTo(lum.w, lum.h)
        return Rect(
            balloon.l.toFloat() / lum.w, balloon.t.toFloat() / lum.h,
            balloon.r.toFloat() / lum.w, balloon.b.toFloat() / lum.h,
        )
    }

    /**
     * Ordem de leitura: agrupa em "linhas" (balões cujo topo está acima do centro dos da linha)
     * e ordena cada linha da direita para a esquerda (mangá) ou da esquerda para a direita.
     */
    fun readingOrder(regions: List<Rect>, rightToLeft: Boolean): List<Rect> {
        val rows = mutableListOf<MutableList<Rect>>()
        for (r in regions.sortedBy { it.top }) {
            val row = rows.lastOrNull()
            if (row != null && r.top < row.maxOf { it.center.y }) row += r else rows += mutableListOf(r)
        }
        return rows.flatMap { row -> if (rightToLeft) row.sortedByDescending { it.right } else row.sortedBy { it.left } }
    }

    /** Une regiões que se sobrepõem (vários blocos no mesmo balão). */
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

    // ---------------------------------------------------------------------------------

    private data class IntBox(val l: Int, val t: Int, val r: Int, val b: Int) {
        val w get() = r - l
        val h get() = b - t
        fun inflate(d: Int) = IntBox(l - d, t - d, r + d, b + d)
        fun clampTo(w: Int, h: Int) = IntBox(l.coerceIn(0, w), t.coerceIn(0, h), r.coerceIn(0, w), b.coerceIn(0, h))
    }

    private data class RingStats(val light: Float, val dark: Float)

    /** Imagem de análise em tons de cinza (reduzida, para ser rápida). */
    private class Luma(val w: Int, val h: Int, val v: IntArray) {
        fun at(x: Int, y: Int) = v[y * w + x]

        /** Proporção de pixels claros/escuros na moldura em volta do texto. */
        fun ringStats(text: IntBox, ring: Int): RingStats {
            val outer = text.inflate(ring).clampTo(w, h)
            var light = 0
            var dark = 0
            var total = 0
            for (y in outer.t until outer.b) for (x in outer.l until outer.r) {
                if (x in text.l until text.r && y in text.t until text.b) continue
                val p = at(x, y)
                if (p >= LIGHT) light++ else if (p <= DARK) dark++
                total++
            }
            if (total == 0) return RingStats(0f, 0f)
            return RingStats(light.toFloat() / total, dark.toFloat() / total)
        }

        /**
         * Preenche a área de fundo (clara ou escura) a partir da moldura do texto e devolve
         * o retângulo do balão. Retorna null se o preenchimento vazar para fora do limite
         * em 2+ lados (fundo aberto, não é um balão fechado).
         */
        fun fillBalloon(text: IntBox, ring: Int, light: Boolean): IntBox? {
            val limit = IntBox(
                text.l - max(text.w, ring * 4), text.t - max(text.h, ring * 4),
                text.r + max(text.w, ring * 4), text.b + max(text.h, ring * 4),
            ).clampTo(w, h)
            fun isBg(p: Int) = if (light) p >= FILL_LIGHT else p <= FILL_DARK

            val lw = limit.w
            val lh = limit.h
            if (lw <= 0 || lh <= 0) return null
            val seen = BooleanArray(lw * lh)
            val queue = IntArray(lw * lh)
            var head = 0
            var tail = 0
            val seedBox = text.inflate(ring).clampTo(w, h)
            for (y in seedBox.t until seedBox.b) for (x in seedBox.l until seedBox.r) {
                val inText = x in text.l until text.r && y in text.t until text.b
                if (inText || x !in limit.l until limit.r || y !in limit.t until limit.b) continue
                val i = (y - limit.t) * lw + (x - limit.l)
                if (!seen[i] && isBg(at(x, y))) { seen[i] = true; queue[tail++] = i }
            }
            var minX = text.l; var minY = text.t; var maxX = text.r; var maxY = text.b
            var hitL = false; var hitT = false; var hitR = false; var hitB = false
            while (head < tail) {
                val i = queue[head++]
                val x = limit.l + i % lw
                val y = limit.t + i / lw
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                if (x == limit.l && limit.l > 0) hitL = true
                if (y == limit.t && limit.t > 0) hitT = true
                if (x == limit.r - 1 && limit.r < w) hitR = true
                if (y == limit.b - 1 && limit.b < h) hitB = true
                val lx = i % lw
                val ly = i / lw
                if (lx > 0) tail = push(i - 1, x - 1, y, seen, queue, tail, ::isBg)
                if (lx < lw - 1) tail = push(i + 1, x + 1, y, seen, queue, tail, ::isBg)
                if (ly > 0) tail = push(i - lw, x, y - 1, seen, queue, tail, ::isBg)
                if (ly < lh - 1) tail = push(i + lw, x, y + 1, seen, queue, tail, ::isBg)
            }
            val leaks = listOf(hitL, hitT, hitR, hitB).count { it }
            if (leaks >= 2) return null
            // +2 px para incluir o contorno do balão
            return IntBox(minX - 2, minY - 2, maxX + 3, maxY + 3).clampTo(w, h)
        }

        private inline fun push(i: Int, x: Int, y: Int, seen: BooleanArray, queue: IntArray, tail: Int, isBg: (Int) -> Boolean): Int {
            if (seen[i] || !isBg(at(x, y))) return tail
            seen[i] = true
            queue[tail] = i
            return tail + 1
        }

        companion object {
            fun of(src: Bitmap, targetWidth: Int): Luma {
                val w = min(targetWidth, src.width)
                val h = max(1, (src.height * (w.toFloat() / src.width)).roundToInt())
                val small = Bitmap.createScaledBitmap(src, w, h, true)
                val px = IntArray(w * h)
                small.getPixels(px, 0, w, 0, 0, w, h)
                if (small !== src) small.recycle()
                for (i in px.indices) {
                    val c = px[i]
                    px[i] = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
                }
                return Luma(w, h, px)
            }
        }
    }
}
