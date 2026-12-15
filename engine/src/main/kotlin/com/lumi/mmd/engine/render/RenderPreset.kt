package com.lumi.mmd.engine.render

/** Classified once when the model is uploaded. Unlabelled materials use the fabric ramp. */
internal enum class Surface {
    FABRIC, SKIN, FACE, HAIR, EYE, METAL;

    companion object {
        private val rules = listOf(
            METAL to Regex("metal|chrome|gold|silver|jewel|ornament|buckle|金属|金屬|メタル|金具|饰品|飾り"),
            HAIR to Regex("hair|bangs|髪|髮|头发|頭髮|刘海|前髮|发丝|发尾|ツインテ"),
            EYE to Regex("iris|pupil|eye(?!brow|lash)|瞳|眼睛|虹彩|黒目|白目"),
            FACE to Regex("face|cheek|顔|顏|脸|臉|頬|鼻|面部"),
            SKIN to Regex("skin|body|肌|皮肤|皮膚|身体|身體|素体")
        )
        fun classify(name: String, english: String): Surface {
            val text = "$name $english".lowercase()
            return rules.firstOrNull { it.second.containsMatchIn(text) }?.first ?: FABRIC
        }
    }
}

/** Inputs to Lumi's cel shader. A band count of one gives a lit and a shaded region. */
internal data class Ramp(val bands: Int, val soft: Float, val shift: Float, val spec: Float,
                         val shade: Int, val rim: Float) {
    val r = (shade shr 16) / 255f
    val g = (shade shr 8 and 255) / 255f
    val b = (shade and 255) / 255f
}

enum class RenderPreset(val id: String, val title: String, val hint: String) {
    STANDARD("mmd", "MMD 标准", "使用模型原有的材质和 Toon 贴图"),
    AG("ag", "深空之眼", "柔和肤色、暖色发光边缘和细亮金属"),
    WUWA("wuwa", "鸣潮", "柔和面光与冷色衣料，发丝明暗分界更清晰"),
    ZZZ("zzz", "绝区零", "硬边阴影、三色阶衣料和高对比金属"),
    HSR("hsr", "崩坏：星穹铁道", "浅暖肤色、粉色发影和紫灰衣料");

    // Independent GLES tuning. Keep the ramps immutable and out of the draw loop.
    private val ramps by lazy {
        when (this) {
            STANDARD -> emptyMap()
            AG -> mapOf(
                Surface.FABRIC to Ramp(1,.12f,.10f,.12f,0xaba5ce,.08f),
                Surface.SKIN to Ramp(1,.32f,.20f,.02f,0xf2b6ae,.03f),
                Surface.FACE to Ramp(1,.40f,.36f,0f,0xffccc0,0f),
                Surface.HAIR to Ramp(2,.14f,.08f,.56f,0x927ba7,.20f),
                Surface.EYE to Ramp(1,.20f,.48f,.22f,0xf0dafa,0f),
                Surface.METAL to Ramp(2,.04f,-.08f,1.6f,0x625778,.22f))
            WUWA -> mapOf(
                Surface.FABRIC to Ramp(2,.14f,.04f,.16f,0x859bb8,.12f),
                Surface.SKIN to Ramp(1,.48f,.16f,.05f,0xe7ad96,.05f),
                Surface.FACE to Ramp(1,.66f,.31f,0f,0xf8c6bb,0f),
                Surface.HAIR to Ramp(1,.035f,.04f,.72f,0x7988a3,.26f),
                Surface.EYE to Ramp(1,.24f,.50f,.32f,0xe4f1ff,0f),
                Surface.METAL to Ramp(2,.02f,-.12f,1.9f,0x546684,.36f))
            ZZZ -> mapOf(
                Surface.FABRIC to Ramp(2,.02f,-.12f,.24f,0x777092,.04f),
                Surface.SKIN to Ramp(1,.02f,-.12f,.02f,0xd6b9ad,0f),
                Surface.FACE to Ramp(1,.06f,.09f,0f,0xf59892,0f),
                Surface.HAIR to Ramp(1,.02f,-.08f,.22f,0xa8a8a8,.06f),
                Surface.EYE to Ramp(2,.02f,.01f,.12f,0x9181ae,0f),
                Surface.METAL to Ramp(2,.01f,-.16f,2f,0x444052,.14f))
            HSR -> mapOf(
                Surface.FABRIC to Ramp(1,.08f,.06f,.15f,0xa583ad,.09f),
                Surface.SKIN to Ramp(1,.09f,.20f,.04f,0xffdbcd,.02f),
                Surface.FACE to Ramp(1,.52f,.30f,0f,0xffd1ca,0f),
                Surface.HAIR to Ramp(2,.06f,.10f,.94f,0xd68fae,.16f),
                Surface.EYE to Ramp(1,.36f,.62f,.15f,0xffeffa,0f),
                Surface.METAL to Ramp(2,.03f,-.02f,1.7f,0x7583ad,.33f))
        }
    }
    internal fun ramp(surface: Surface) = ramps[surface]
}
