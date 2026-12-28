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
import android.view.ScaleGestureDetector
import android.view.View
import androidx.exifinterface.media.ExifInterface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object ScanImage {
    fun load(resolver: ContentResolver, uri: Uri): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Görsel okunamadı." }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 4400 || (bounds.outWidth.toLong()/sample)*(bounds.outHeight.toLong()/sample)>14_000_000L) sample *= 2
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
        if (!oriented.hasAlpha()) return oriented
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
        val rawW = max(dist(0, 1), dist(3, 2))
        val rawH = max(dist(0, 3), dist(1, 2))
        require(rawW>=30 && rawH>=30) { "Seçilen tablo alanı çok küçük." }
        val factor=min(1f,min(3300f/max(rawW,rawH),sqrt(8_000_000f/(rawW*rawH))))
        val w=(rawW*factor).roundToInt().coerceAtLeast(1)
        val h=(rawH*factor).roundToInt().coerceAtLeast(1)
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

    fun prepareForOcr(input:Bitmap):Bitmap {
        val longest=max(input.width,input.height).toFloat()
        val cap=min(3300f/longest,sqrt(8_000_000f/(input.width.toFloat()*input.height)))
        val factor=min(cap,if(longest<1400f) min(2f,1400f/longest) else 1f)
        if(abs(factor-1f)<.02f)return input
        return Bitmap.createScaledBitmap(input,(input.width*factor).roundToInt().coerceAtLeast(1),(input.height*factor).roundToInt().coerceAtLeast(1),true)
    }

    fun enhance(input: Bitmap): Bitmap {
        val w=input.width; val h=input.height
        val px=IntArray(w*h)
        input.getPixels(px,0,w,0,0,w,h)
        val hist=IntArray(256)
        for(i in px.indices) {
            val p=px[i]
            val g=(77*((p shr 16) and 255)+150*((p shr 8) and 255)+29*(p and 255)) shr 8
            px[i]=g; hist[g]++
        }
        fun percentile(n:Int):Int {
            var sum=0
            for(i in hist.indices) { sum+=hist[i]; if(sum>=n)return i }
            return 255
        }
        val lo=percentile(max(1,px.size/100))
        val hi=percentile(px.size*97/100)
        val spread=hi-lo
        val lut=IntArray(256) { if(spread<35) it else ((it-lo)*255/spread).coerceIn(0,255) }
        val result=IntArray(px.size)
        for(i in px.indices) {
            val g=px[i]
            val x=i%w
            // Mild local sharpening; avoid sacrificing fine accents in Turkish text.
            val v=if(i>=w && i<px.size-w && x>0 && x<w-1)
                (g+(4*g-px[i-1]-px[i+1]-px[i-w]-px[i+w])/9).coerceIn(0,255) else g
            val contrast=lut[v]
            result[i]=Color.rgb(contrast,contrast,contrast)
        }
        return Bitmap.createBitmap(result,w,h,Bitmap.Config.ARGB_8888)
    }
}

/** Eight adjustable handles, two-finger zoom, automatic selection fit and live magnifying glass. */
class CropView(context: Context) : View(context) {
    var bitmap: Bitmap?=null
        private set
    private val bounds=RectF()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val density get()=resources.displayMetrics.density
    private var p=CropGeometry.full()
    private var origin=p.copyOf()
    private var dragging=-1
    private var downX=0f; private var downY=0f
    private var touchX=0f; private var touchY=0f
    private var zoom=0f
    private var centerX=.5f; private var centerY=.5f
    private var pinching=false
    private val gesture=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector:ScaleGestureDetector):Boolean {
            dragging=-1; pinching=true; return bitmap!=null
        }
        override fun onScale(detector:ScaleGestureDetector):Boolean {
            val b=bitmap ?: return false
            val beforeX=(detector.focusX-bounds.left)/bounds.width()
            val beforeY=(detector.focusY-bounds.top)/bounds.height()
            val next=(zoom*detector.scaleFactor).coerceIn(baseScale(b),baseScale(b)*12f)
            zoom=next
            centerX=(beforeX+(width/2f-detector.focusX)/(b.width*zoom)).coerceIn(0f,1f)
            centerY=(beforeY+(height/2f-detector.focusY)/(b.height*zoom)).coerceIn(0f,1f)
            updateBounds(); invalidate(); return true
        }
    })

    fun setImage(value:Bitmap?) {
        bitmap=value; p=CropGeometry.full(); dragging=-1; fitSelection(); invalidate()
    }
    fun setCorners(value:FloatArray) {
        if(CropGeometry.valid(value))p=value.copyOf()
        fitSelection(); invalidate()
    }
    fun corners()=p.copyOf()
    fun resetCorners() { p=CropGeometry.full(); fitSelection(); invalidate() }
    fun hasCrop()=!CropGeometry.isFull(p)
    fun showWholeImage() {
        val b=bitmap ?: return
        centerX=.5f;centerY=.5f;zoom=baseScale(b);updateBounds();invalidate()
    }
    private fun baseScale(b:Bitmap):Float {
        val m=24f*density
        return min(max(1f,width-2*m)/b.width,max(1f,height-2*m)/b.height)
    }
    fun fitSelection() {
        val b=bitmap ?: return
        if(width==0 || height==0)return
        val xs=(0..3).map { p[it*2] }; val ys=(0..3).map { p[it*2+1] }
        val x0=xs.min(); val x1=xs.max(); val y0=ys.min(); val y1=ys.max()
        val m=24f*density
        val desired=min(max(1f,width-2*m)/(max(.02f,x1-x0)*b.width),max(1f,height-2*m)/(max(.02f,y1-y0)*b.height))
        zoom=desired.coerceIn(baseScale(b),baseScale(b)*12f)
        centerX=(x0+x1)/2;centerY=(y0+y1)/2
        updateBounds()
    }
    private fun updateBounds() {
        val b=bitmap ?: return
        if(zoom<=0f)zoom=baseScale(b)
        val bw=b.width*zoom;val bh=b.height*zoom
        bounds.set(width/2f-centerX*bw,height/2f-centerY*bh,width/2f+(1f-centerX)*bw,height/2f+(1f-centerY)*bh)
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        fitSelection()
    }
    private fun px(i:Int)=bounds.left+p[i*2]*bounds.width()
    private fun py(i:Int)=bounds.top+p[i*2+1]*bounds.height()
    private fun handleX(i:Int):Float=if(i<4)px(i) else (px(i-4)+px((i-4+1)%4))/2
    private fun handleY(i:Int):Float=if(i<4)py(i) else (py(i-4)+py((i-4+1)%4))/2
    private fun polygon()=Path().apply { moveTo(px(0),py(0));for(i in 1..3)lineTo(px(i),py(i));close() }
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val b=bitmap ?: return
        if(bounds.isEmpty)fitSelection()
        paint.style=Paint.Style.FILL;paint.color=Color.WHITE
        canvas.drawBitmap(b,null,bounds,paint)
        val area=polygon()
        val shade=Path().apply { fillType=Path.FillType.EVEN_ODD;addRect(0f,0f,width.toFloat(),height.toFloat(),Path.Direction.CW);addPath(area) }
        paint.color=0x80000000.toInt();canvas.drawPath(shade,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=2f*density;paint.color=0xFF38BDF8.toInt()
        canvas.drawPath(area,paint)
        paint.style=Paint.Style.FILL
        for(i in 0..7) {
            val x=handleX(i);val y=handleY(i)
            paint.color=Color.WHITE
            if(i<4)canvas.drawCircle(x,y,10f*density,paint)
            else canvas.drawRoundRect(x-13*density,y-6*density,x+13*density,y+6*density,3*density,3*density,paint)
            paint.color=0xFF0284C7.toInt()
            if(i<4)canvas.drawCircle(x,y,7f*density,paint)
            else canvas.drawRoundRect(x-10*density,y-3*density,x+10*density,y+3*density,2*density,2*density,paint)
        }
        if(dragging in 0..7)drawLens(canvas,b)
    }
    private fun drawLens(canvas:Canvas,b:Bitmap) {
        val size=min(138f*density,min(width,height)*.45f)
        val pad=9f*density
        val left=if(touchX<width/2f)width-size-pad else pad
        val top=if(touchY<height/2f)height-size-pad else pad
        val lens=RectF(left,top,left+size,top+size)
        val nx=((handleX(dragging)-bounds.left)/bounds.width()).coerceIn(0f,1f)
        val ny=((handleY(dragging)-bounds.top)/bounds.height()).coerceIn(0f,1f)
        val bw=b.width*zoom*2.8f;val bh=b.height*zoom*2.8f
        val target=RectF(lens.centerX()-nx*bw,lens.centerY()-ny*bh,lens.centerX()+(1f-nx)*bw,lens.centerY()+(1f-ny)*bh)
        canvas.save()
        canvas.clipRect(lens)
        paint.style=Paint.Style.FILL;paint.color=0xFF0F172A.toInt();canvas.drawRect(lens,paint)
        paint.color=Color.WHITE;canvas.drawBitmap(b,null,target,paint)
        paint.color=0xFF38BDF8.toInt();paint.strokeWidth=1.5f*density
        canvas.drawLine(lens.centerX()-13*density,lens.centerY(),lens.centerX()+13*density,lens.centerY(),paint)
        canvas.drawLine(lens.centerX(),lens.centerY()-13*density,lens.centerX(),lens.centerY()+13*density,paint)
        canvas.restore()
        paint.style=Paint.Style.STROKE;paint.color=Color.WHITE;paint.strokeWidth=3f*density;canvas.drawRect(lens,paint)
        paint.style=Paint.Style.FILL
    }
    private fun inside(x:Float,y:Float):Boolean {
        for(i in 0..3) {
            val j=(i+1)%4
            if((px(j)-px(i))*(y-py(i))-(py(j)-py(i))*(x-px(i))<0f)return false
        }
        return true
    }
    override fun onTouchEvent(event:MotionEvent):Boolean {
        if(bitmap==null || bounds.isEmpty)return false
        gesture.onTouchEvent(event)
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                pinching=false;origin=p.copyOf();downX=event.x;downY=event.y;touchX=event.x;touchY=event.y
                val nearest=(0..7).minByOrNull { hypot(event.x-handleX(it),event.y-handleY(it)) } ?: -1
                dragging=if(nearest>=0 && hypot(event.x-handleX(nearest),event.y-handleY(nearest))<=32f*density) nearest
                    else if(inside(event.x,event.y))8 else -1
                invalidate();return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> { dragging=-1;pinching=true;invalidate();return true }
            MotionEvent.ACTION_MOVE -> {
                if(!pinching && dragging>=0) {
                    touchX=event.x;touchY=event.y
                    p=CropGeometry.move(origin,dragging,(event.x-downX)/bounds.width(),(event.y-downY)/bounds.height())
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                val changed=dragging>=0 && !pinching
                dragging=-1;pinching=false;parent.requestDisallowInterceptTouchEvent(false)
                if(changed)fitSelection()
                invalidate();performClick();return true
            }
        }
        return true
    }
    override fun performClick():Boolean { super.performClick();return true }
}
