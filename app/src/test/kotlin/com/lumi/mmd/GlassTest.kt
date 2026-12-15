package com.lumi.mmd

import androidx.compose.ui.unit.IntSize
import com.lumi.mmd.ui.GlassMode
import com.lumi.mmd.ui.captureSize
import com.lumi.mmd.ui.glassMode
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassTest {
    @Test fun capabilityBoundaries() {
        for (sdk in 24..30) assertEquals(GlassMode.SOLID, glassMode(sdk))
        for (sdk in 31..32) assertEquals(GlassMode.BLUR, glassMode(sdk))
        for (sdk in 33..36) assertEquals(GlassMode.LENS, glassMode(sdk))
    }

    @Test fun sampleIsBoundedAndPreservesAspect() {
        assertEquals(IntSize(720, 405), captureSize(3840, 2160))
        assertEquals(IntSize(324, 720), captureSize(1080, 2400))
        assertEquals(IntSize(512, 256), captureSize(512, 256))
        assertEquals(IntSize(1, 1), captureSize(0, 0))
    }
}
