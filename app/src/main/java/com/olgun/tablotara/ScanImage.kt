package com.olgun.tablotara

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import androidx.exifinterface.media.ExifInterface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ScanImage {
    fun load(resolver: ContentResolver, uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Görsel okunamadı." }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 2600) sample *= 2
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            })
        } ?: error("Görsel okunamadı.")
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull()
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.setRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
        }
        val oriented = if (m.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        // Composite transparent pixels on white paper.
        val out = Bitmap.createBitmap(oriented.width, oriented.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(oriented, 0f, 0f, null) }
        return out
    }

    fun rotate(input: Bitmap, degrees: Float): Bitmap {
        val rotated = Bitmap.createBitmap(input, 0, 0, input.width, input.height, Matrix().apply { setRotate(degrees) }, true)
        val out = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(rotated, 0f, 0f, null) }
        return out
    }

    fun rectify(bitmap: Bitmap, normalized: FloatArray): Bitmap {
        require(normalized.size == 8)
        val p = FloatArray(8) { i -> normalized[i] * if (i % 2 == 0) bitmap.width else bitmap.height }
        val crosses = (0..3).map { i ->
            val a = i * 2; val b = ((i + 1) % 4) * 2; val c = ((i + 2) % 4) * 2
            (p[b] - p[a]) * (p[c + 1] - p[b + 1]) - (p[b + 1] - p[a + 1]) * (p[c] - p[b])
        }
        require(crosses.all { it > 0 }) { "Dört köşeyi saat yönünde ve birbirini kesmeyecek şekilde ayarlayın." }
        fun dist(a: Int, b: Int) = hypot(p[2*a] - p[2*b], p[2*a+1] - p[2*b+1])
        val w = max(dist(0, 1), dist(3, 2)).roundToInt().coerceAtMost(2600)
        val h = max(dist(0, 3), dist(1, 2)).roundToInt().coerceAtMost(2600)
        require(w >= 40 && h >= 40) { "Seçilen tablo alanı çok küçük." }
        val dst = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
        val m = Matrix()
        require(m.setPolyToPoly(p, 0, dst, 0, 4)) { "Perspektif düzeltilemedi." }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).apply {
                drawColor(Color.WHITE)
                drawBitmap(bitmap, m, Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
    }

    fun enhance(input: Bitmap): Bitmap {
        val w = input.width
        val h = input.height
        val px = IntArray(w * h)
        input.getPixels(px, 0, w, 0, 0, w, h)
        val hist = IntArray(256)
        val gray = IntArray(px.size)
        for (i in px.indices) {
            val p = px[i]
            val g = (77 * ((p shr 16) and 255) + 150 * ((p shr 8) and 255) + 29 * (p and 255)) shr 8
            gray[i] = g
            hist[g]++
        }
        fun percentile(n: Int): Int {
            var sum = 0
            for (i in hist.indices) {
                sum += hist[i]
                if (sum >= n) return i
            }
            return 255
        }
        val lo = percentile(max(1, px.size / 100))
        val hi = percentile(px.size * 97 / 100)
        val spread = hi - lo
        val lut = IntArray(256) { if (spread < 45) it else ((it - lo) * 255 / spread).coerceIn(0, 255) }
        for (i in px.indices) {
            val g = gray[i]
            val x = i % w
            val sharpened = if (i >= w && i < px.size - w && x > 0 && x < w - 1) {
                (g + (4 * g - gray[i-1] - gray[i+1] - gray[i-w] - gray[i+w]) / 5).coerceIn(0,255)
            } else g
            val v = lut[sharpened]
            px[i] = Color.rgb(v, v, v)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}

/** Four draggable normalized corners, so fitting the actual document is independent of screen size. */
class CropView(context: Context) : View(context) {
    var bitmap: Bitmap? = null
        private set
    private val bounds = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val defaultCorners = floatArrayOf(0f,0f,1f,0f,1f,1f,0f,1f)
    private var p = defaultCorners.copyOf()
    private var dragging = -1

    fun setImage(value: Bitmap?) {
        bitmap = value
        p = defaultCorners.copyOf()
        invalidate()
    }
    fun corners() = p.copyOf()
    fun resetCorners() { p = defaultCorners.copyOf(); invalidate() }
    fun hasCrop(): Boolean = p.indices.any { abs(p[it] - defaultCorners[it]) > .003f }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val b = bitmap ?: return
        val margin = 16f * resources.displayMetrics.density
        val availableW = max(1f, width - 2 * margin)
        val availableH = max(1f, height - 2 * margin)
        val scale = min(availableW / b.width, availableH / b.height)
        val bw = b.width * scale; val bh = b.height * scale
        bounds.set((width-bw)/2, (height-bh)/2, (width+bw)/2, (height+bh)/2)
        canvas.drawBitmap(b, null, bounds, paint)
        fun px(i: Int) = bounds.left + p[i*2] * bounds.width()
        fun py(i: Int) = bounds.top + p[i*2+1] * bounds.height()
        val path = Path().apply { moveTo(px(0), py(0)); for (i in 1..3) lineTo(px(i), py(i)); close() }
        paint.color = Color.rgb(2, 132, 199)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f * resources.displayMetrics.density
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
        for (i in 0..3) {
            paint.color = Color.WHITE
            canvas.drawCircle(px(i), py(i), 11f * resources.displayMetrics.density, paint)
            paint.color = Color.rgb(2, 132, 199)
            canvas.drawCircle(px(i), py(i), 8f * resources.displayMetrics.density, paint)
        }
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bitmap == null || bounds.isEmpty) return false
        val nx = ((event.x - bounds.left) / bounds.width()).coerceIn(0f,1f)
        val ny = ((event.y - bounds.top) / bounds.height()).coerceIn(0f,1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = (0..3).minByOrNull { i -> hypot((nx-p[i*2])*bounds.width(), (ny-p[i*2+1])*bounds.height()) } ?: -1
                if (dragging < 0 || hypot((nx-p[dragging*2])*bounds.width(), (ny-p[dragging*2+1])*bounds.height()) > 42 * resources.displayMetrics.density) {
                    dragging = -1; return false
                }
                parent.requestDisallowInterceptTouchEvent(true); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging < 0) return false
                p[dragging*2] = nx
                p[dragging*2+1] = ny
                invalidate(); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = -1; parent.requestDisallowInterceptTouchEvent(false); performClick(); return true
            }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
