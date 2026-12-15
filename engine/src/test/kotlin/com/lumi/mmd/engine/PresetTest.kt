package com.lumi.mmd.engine

import com.lumi.mmd.engine.render.RenderPreset
import com.lumi.mmd.engine.render.RenderSettings
import com.lumi.mmd.engine.render.Surface
import org.junit.Assert.*
import org.junit.Test

class PresetTest {
    @Test fun materialNames() {
        assertEquals(Surface.FACE, Surface.classify("顔", ""))
        assertEquals(Surface.HAIR, Surface.classify("前髪", ""))
        assertEquals(Surface.EYE, Surface.classify("", "Eye_L"))
        assertEquals(Surface.METAL, Surface.classify("金具", "HairClip"))
        assertEquals(Surface.SKIN, Surface.classify("肌", ""))
        assertEquals(Surface.FABRIC, Surface.classify("Material_01", ""))
    }

    @Test fun rampsAndSceneRoundTrip() {
        val looks = RenderPreset.values().filterNot { it == RenderPreset.STANDARD }
        for (surface in Surface.values()) {
            val ramps = looks.map { it.ramp(surface)!! }
            assertEquals(4, ramps.distinct().size)
            assertTrue(ramps.all { it.soft in 0f..1f && it.bands > 0 })
        }
        val settings = RenderSettings()
        settings.customBackground = true
        settings.backgroundTop[0] = .42f
        for (preset in looks) {
            settings.selectPreset(preset)
            val restored = RenderSettings()
            restored.styleFromMap(settings.styleToMap())
            assertEquals(preset, restored.preset)
            assertEquals(.42f, restored.backgroundTop[0], 0f)
            val copy = RenderSettings()
            restored.copyLookTo(copy)
            assertEquals(preset, copy.preset)
            copy.celBands = 3
            assertEquals(RenderPreset.STANDARD, copy.preset)
            restored.resetStyle()
            assertTrue(restored.styleIsDefault)
        }
        settings.styleFromMap(mapOf("materialPreset" to "future"))
        assertTrue(settings.styleIsDefault)
        settings.styleFromMap(mapOf("cel" to 2))
        assertEquals(2, settings.celBands)
    }
}
