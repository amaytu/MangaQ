package br.com.scanbr.reader

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Detector de balões de fala.
 * Retorna retângulos normalizados (0..1 da página) JÁ em ordem de leitura.
 */
interface BalloonDetector {
    /** Nome exibido em Ajustes. */
    val name: String
    fun detect(bitmap: Bitmap, rightToLeft: Boolean): List<Rect>
}

internal object BalloonGeometry {

    /** Bitmaps de hardware (padrão do Coil) não permitem ler pixels nem desenhar em Canvas de software. */
    fun software(b: Bitmap): Bitmap =
        if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b

    fun iou(a: Rect, b: Rect): Float {
        val inter = a.intersect(b)
        if (inter.width <= 0f || inter.height <= 0f) return 0f
        val i = inter.width * inter.height
        return i / (a.width * a.height + b.width * b.height - i)
    }

    /**
     * Ordem de leitura: agrupa em "linhas" (balões cujo topo está acima do centro do anterior)
     * e ordena cada linha da esquerda p/ direita (HQ) ou da direita p/ esquerda (mangá).
     */
    fun readingOrder(rects: List<Rect>, rtl: Boolean): List<Rect> {
        val rows = mutableListOf<MutableList<Rect>>()
        for (r in rects.sortedBy { it.top }) {
            val row = rows.lastOrNull()
            if (row != null && r.top < row.maxOf { it.center.y }) row += r else rows += mutableListOf(r)
        }
        return rows.flatMap { row -> if (rtl) row.sortedByDescending { it.right } else row.sortedBy { it.left } }
    }
}

/**
 * Fallback sem IA: procura regiões brancas fechadas com texto escuro dentro.
 * Usado quando o modelo .tflite não está em assets ou falha ao carregar.
 */
object HeuristicBalloonDetector : BalloonDetector {

    override val name = "Heurístico (sem IA)"
    private const val TARGET_WIDTH = 240
    private const val MAX_BALLOONS = 14

    override fun detect(bitmap: Bitmap, rightToLeft: Boolean): List<Rect> {
        val source = BalloonGeometry.software(bitmap)
        val w = min(TARGET_WIDTH, source.width)
        val h = max(1, (source.height * (w.toFloat() / source.width)).roundToInt())
        val small = Bitmap.createScaledBitmap(source, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== source) small.recycle()
        if (source !== bitmap) source.recycle()

        val white = BooleanArray(px.size)
        val dark = BooleanArray(px.size)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = (r * 299 + g * 587 + b * 114) / 1000
            val sat = max(r, max(g, b)) - min(r, min(g, b))
            white[i] = lum > 222 && sat < 40
            dark[i] = lum < 110
        }

        val label = BooleanArray(px.size)
        val queue = IntArray(px.size)
        val total = w * h
        val found = mutableListOf<Rect>()

        for (start in px.indices) {
            if (!white[start] || label[start]) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            label[start] = true
            var minX = w
            var minY = h
            var maxX = 0
            var maxY = 0
            var area = 0
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                area++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                val n = intArrayOf(if (x > 0) p - 1 else -1, if (x < w - 1) p + 1 else -1, if (y > 0) p - w else -1, if (y < h - 1) p + w else -1)
                for (q in n) if (q >= 0 && white[q] && !label[q]) { label[q] = true; queue[tail++] = q }
            }

            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            val areaRatio = area.toFloat() / total
            val fill = area.toFloat() / (bw * bh)
            val aspect = bw.toFloat() / bh
            val touchesBorder = minX == 0 || minY == 0 || maxX == w - 1 || maxY == h - 1
            if (touchesBorder || areaRatio !in 0.0025f..0.12f || fill < 0.5f || aspect !in 0.25f..5f || bw < 8 || bh < 6) continue

            var darkCount = 0
            for (y in minY..maxY) for (x in minX..maxX) if (dark[y * w + x]) darkCount++
            if ((darkCount.toFloat() / (bw * bh)) !in 0.015f..0.45f) continue

            found += Rect(minX.toFloat() / w, minY.toFloat() / h, (maxX + 1).toFloat() / w, (maxY + 1).toFloat() / h)
        }

        return BalloonGeometry.readingOrder(merge(found), rightToLeft).take(MAX_BALLOONS)
    }

    private fun merge(rects: List<Rect>): List<Rect> {
        val out = rects.toMutableList()
        var merged = true
        while (merged) {
            merged = false
            loop@ for (i in out.indices) for (j in i + 1 until out.size) {
                if (out[i].inflate(0.01f).overlaps(out[j])) {
                    val a = out[i]
                    val b = out[j]
                    out[i] = Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom))
                    out.removeAt(j)
                    merged = true
                    break@loop
                }
            }
        }
        return out
    }
}
