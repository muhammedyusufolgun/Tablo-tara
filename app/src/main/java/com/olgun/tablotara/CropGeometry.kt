package com.olgun.tablotara

import kotlin.math.abs
import kotlin.math.hypot

/** Normalized coordinates, clockwise TL/TR/BR/BL. Handles 0..3 corners, 4..7 edges, 8 entire area. */
object CropGeometry {
    fun full() = floatArrayOf(0f,0f,1f,0f,1f,1f,0f,1f)
    fun valid(p:FloatArray):Boolean {
        if(p.size!=8 || p.any { !it.isFinite() || it !in 0f..1f }) return false
        for(i in 0..3) {
            val a=i*2; val b=((i+1)%4)*2; val c=((i+2)%4)*2
            val cross=(p[b]-p[a])*(p[c+1]-p[b+1])-(p[b+1]-p[a+1])*(p[c]-p[b])
            if(cross<.00009f || hypot(p[b]-p[a],p[b+1]-p[a+1])<.018f)return false
        }
        return true
    }
    fun move(original:FloatArray, handle:Int, dx:Float, dy:Float):FloatArray {
        require(valid(original))
        val target=original.copyOf()
        when(handle) {
            in 0..3 -> {
                target[handle*2]=(target[handle*2]+dx).coerceIn(0f,1f)
                target[handle*2+1]=(target[handle*2+1]+dy).coerceIn(0f,1f)
            }
            in 4..7 -> {
                val a=(handle-4)*2; val b=((handle-4+1)%4)*2
                // Top and bottom move vertically; right and left move horizontally.
                val offset=if(handle==4 || handle==6) 1 else 0
                val delta=if(offset==1) dy else dx
                val d=delta.coerceIn(-minOf(target[a+offset],target[b+offset]),1f-maxOf(target[a+offset],target[b+offset]))
                target[a+offset]+=d; target[b+offset]+=d
            }
            8 -> {
                val xs=(0..3).map { target[it*2] }
                val ys=(0..3).map { target[it*2+1] }
                val mx=dx.coerceIn(-xs.min(),1f-xs.max())
                val my=dy.coerceIn(-ys.min(),1f-ys.max())
                for(i in 0..3) { target[i*2]+=mx; target[i*2+1]+=my }
            }
            else -> return original.copyOf()
        }
        if(valid(target))return target
        var low=0f; var high=1f
        repeat(14) {
            val mid=(low+high)/2
            val trial=FloatArray(8) { original[it]+(target[it]-original[it])*mid }
            if(valid(trial))low=mid else high=mid
        }
        return FloatArray(8) { original[it]+(target[it]-original[it])*low }
    }
    fun isFull(p:FloatArray)=p.indices.all { abs(p[it]-full()[it])<.003f }
}
