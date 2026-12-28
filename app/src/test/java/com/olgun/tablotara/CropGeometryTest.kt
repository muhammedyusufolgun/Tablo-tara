package com.olgun.tablotara
import org.junit.Assert.*
import org.junit.Test

class CropGeometryTest {
    @Test fun edgeMovesBothCorners() {
        val p=CropGeometry.move(CropGeometry.full(),4,0f,.25f)
        assertEquals(.25f,p[1],.001f);assertEquals(.25f,p[3],.001f)
        assertEquals(1f,p[5],.001f)
        assertTrue(CropGeometry.valid(p))
    }
    @Test fun crossedCornersAreClamped() {
        val p=CropGeometry.move(CropGeometry.full(),0,.98f,.98f)
        assertTrue(CropGeometry.valid(p))
        assertTrue(p[0]<.98f)
    }
    @Test fun wholeAreaMovesWithoutDistortion() {
        val p=floatArrayOf(.2f,.2f,.8f,.2f,.8f,.8f,.2f,.8f)
        val q=CropGeometry.move(p,8,.6f,-.6f)
        assertEquals(.6f,q[2]-q[0],.001f)
        assertEquals(.6f,q[7]-q[1],.001f)
        assertTrue(CropGeometry.valid(q))
    }
}
