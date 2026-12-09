package br.com.mangaq.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import androidx.compose.ui.geometry.Rect
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min

/**
 * Detector de balões com IA: YOLOv8m (ogkalu/comic-speech-bubble-detector-yolov8m)
 * exportado para TFLite por tools/export_balloon_model.py.
 *
 * Pipeline:
 *  1. letterbox da página para o tamanho de entrada do modelo (ex.: 1024x1024), fundo cinza 114;
 *  2. inferência (GPU quando suportada, senão CPU com 4 threads + XNNPACK);
 *  3. decodifica a saída [1, 4+classes, N] (ou transposta), filtra por confiança e aplica NMS;
 *  4. desfaz o letterbox e normaliza para 0..1; ordena em ordem de leitura.
 *
 * Não é thread-safe: chamadas são serializadas com @Synchronized.
 */
class YoloBalloonDetector private constructor(
    private val interpreter: Interpreter,
    private val gpu: GpuDelegate?,
) : BalloonDetector, AutoCloseable {

    override val name = "IA · YOLOv8m (${if (gpu != null) "GPU" else "CPU"})"

    private val inputSize: Int
    private val channelsFirst: Boolean // true: [1, C, N]   false: [1, N, C]
    private val numChannels: Int
    private val numBoxes: Int
    private val input: ByteBuffer
    private val pixels: IntArray
    private val letterbox: Bitmap
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        val inShape = interpreter.getInputTensor(0).shape() // [1, S, S, 3]
        inputSize = inShape[1]
        val out = interpreter.getOutputTensor(0).shape()
        // Canais = 4 coords + classes (1 classe aqui) -> sempre o eixo menor.
        channelsFirst = out[1] < out[2]
        numChannels = if (channelsFirst) out[1] else out[2]
        numBoxes = if (channelsFirst) out[2] else out[1]
        input = ByteBuffer.allocateDirect(4 * inputSize * inputSize * 3).order(ByteOrder.nativeOrder())
        pixels = IntArray(inputSize * inputSize)
        letterbox = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
    }

    @Synchronized
    override fun detect(bitmap: Bitmap, rightToLeft: Boolean): List<Rect> {
        val src = BalloonGeometry.software(bitmap)
        val w = src.width.toFloat()
        val h = src.height.toFloat()

        // 1) Letterbox
        val s = inputSize.toFloat()
        val scale = min(s / w, s / h)
        val nw = w * scale
        val nh = h * scale
        val padX = (s - nw) / 2f
        val padY = (s - nh) / 2f
        Canvas(letterbox).apply {
            drawColor(Color.rgb(114, 114, 114))
            drawBitmap(src, null, RectF(padX, padY, padX + nw, padY + nh), paint)
        }
        if (src !== bitmap) src.recycle()

        letterbox.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        input.rewind()
        for (p in pixels) {
            input.putFloat(((p shr 16) and 0xFF) / 255f)
            input.putFloat(((p shr 8) and 0xFF) / 255f)
            input.putFloat((p and 0xFF) / 255f)
        }
        input.rewind()

        // 2) Inferência
        val output: Any = if (channelsFirst) Array(1) { Array(numChannels) { FloatArray(numBoxes) } }
        else Array(1) { Array(numBoxes) { FloatArray(numChannels) } }
        interpreter.run(input, output)

        @Suppress("UNCHECKED_CAST")
        val o = (output as Array<Array<FloatArray>>)[0]
        fun v(ch: Int, i: Int) = if (channelsFirst) o[ch][i] else o[i][ch]

        // Exports TFLite do Ultralytics normalizam as coordenadas (0..1); outros formatos usam pixels.
        var maxCoord = 0f
        for (i in 0 until numBoxes) maxCoord = max(maxCoord, v(0, i))
        val coordScale = if (maxCoord <= 1.5f) s else 1f

        // 3) Confiança + caixas no espaço do letterbox
        val candidates = ArrayList<Pair<Rect, Float>>()
        for (i in 0 until numBoxes) {
            var score = 0f
            for (c in 4 until numChannels) score = max(score, v(c, i))
            if (score < CONFIDENCE) continue
            val cx = v(0, i) * coordScale
            val cy = v(1, i) * coordScale
            val bw = v(2, i) * coordScale
            val bh = v(3, i) * coordScale
            // 4) Desfaz letterbox -> fração da página original
            val l = ((cx - bw / 2 - padX) / nw).coerceIn(0f, 1f)
            val t = ((cy - bh / 2 - padY) / nh).coerceIn(0f, 1f)
            val r = ((cx + bw / 2 - padX) / nw).coerceIn(0f, 1f)
            val b = ((cy + bh / 2 - padY) / nh).coerceIn(0f, 1f)
            if (r - l > 0.005f && b - t > 0.005f) candidates += Rect(l, t, r, b) to score
        }

        val kept = nms(candidates)
        return BalloonGeometry.readingOrder(kept, rightToLeft).take(MAX_BALLOONS)
    }

    private fun nms(items: List<Pair<Rect, Float>>): List<Rect> {
        val sorted = items.sortedByDescending { it.second }
        val kept = ArrayList<Rect>()
        for ((rect, _) in sorted) {
            if (kept.none { BalloonGeometry.iou(it, rect) > IOU || contains(it, rect) }) kept += rect
            if (kept.size >= MAX_BALLOONS * 2) break
        }
        return kept
    }

    /** Caixa quase toda dentro de outra (balão duplo detectado duas vezes). */
    private fun contains(outer: Rect, inner: Rect): Boolean {
        val i = outer.intersect(inner)
        if (i.width <= 0f || i.height <= 0f) return false
        return (i.width * i.height) / (inner.width * inner.height) > 0.85f
    }

    override fun close() {
        interpreter.close()
        gpu?.close()
    }

    companion object {
        const val ASSET = "balloon_detector.tflite"
        private const val CONFIDENCE = 0.35f
        private const val IOU = 0.45f
        private const val MAX_BALLOONS = 20
        private const val TAG = "YoloBalloon"

        /** Retorna null se o modelo não estiver em assets ou não puder ser carregado. */
        fun create(context: Context): YoloBalloonDetector? {
            val model = try { loadAsset(context, ASSET) } catch (e: Exception) {
                Log.i(TAG, "Modelo não encontrado em assets/$ASSET; usando heurística.")
                return null
            }
            // Tenta GPU; se falhar, CPU.
            val compat = runCatching { CompatibilityList() }.getOrNull()
            if (compat?.isDelegateSupportedOnThisDevice == true) {
                try {
                    val delegate = GpuDelegate(compat.bestOptionsForThisDevice)
                    val interp = Interpreter(model, Interpreter.Options().addDelegate(delegate))
                    return YoloBalloonDetector(interp, delegate)
                } catch (e: Throwable) {
                    Log.w(TAG, "GPU indisponível, usando CPU", e)
                }
            }
            return try {
                val opts = Interpreter.Options().setNumThreads(4).setUseXNNPACK(true)
                YoloBalloonDetector(Interpreter(model, opts), null)
            } catch (e: Throwable) {
                Log.e(TAG, "Falha ao carregar o modelo", e)
                null
            }
        }

        private fun loadAsset(context: Context, name: String): MappedByteBuffer {
            context.assets.openFd(name).use { fd ->
                FileInputStream(fd.fileDescriptor).use { stream ->
                    return stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
        }
    }
}
