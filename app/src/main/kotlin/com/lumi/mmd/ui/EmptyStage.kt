package com.lumi.mmd.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.pow
import kotlin.random.Random

/** A procedural studio backdrop, drawn only while the viewport has no subject. */
@Composable
internal fun EmptyStage(sidebar: Dp) {
    val inset by animateDpAsState(sidebar, label = "构图")
    val light = ink.light
    val sky by animateColorAsState(if (light) Color(0xFFF6F8FF) else Color(0xFF090A13), label = "天空")
    val floor by animateColorAsState(if (light) Color(0xFFDDCCFF) else Color(0xFF39335C), label = "地面")
    val glow by animateColorAsState(if (light) Color(0xFFFFDCEF) else Color(0xFF744483), label = "天际线")
    val specks = remember {
        val rng = Random(77)
        List(83) { Offset(rng.nextFloat(), rng.nextFloat()) }
    }
    Canvas(Modifier.fillMaxSize().blockTouches()) {
        val w = size.width
        val h = size.height
        val x = (w + inset.toPx()) * .5f
        val horizon = h * .61f
        val r = minOf((w - inset.toPx()) * .27f, h * .216f)
        drawRect(Brush.verticalGradient(0f to sky, .61f to floor, 1f to sky))
        fun haze(p: Offset, c: Color, radius: Float) =
            drawRect(Brush.radialGradient(listOf(c, c.copy(0f)), p, radius))
        haze(Offset(x + r, horizon), glow, maxOf(w, h) * .68f)
        haze(Offset(0f, h*.32f), Color(0x665BBAFD), maxOf(w, h)*.7f)
        val grid = Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(if (light) .87f else .33f),
            Color.White.copy(.07f)), horizon, h)
        for (i in -36..36) {
            val d = i * 78.dp.toPx()
            drawLine(grid, Offset(x + d*.16f, horizon), Offset(x + d, h), .7.dp.toPx())
        }
        for (i in 1..13) {
            val y = horizon + (h - horizon) * (i / 13f).pow(2.25f)
            drawLine(grid, Offset(0f, y), Offset(w, y), .7.dp.toPx())
        }
        for ((i,p) in specks.withIndex()) {
            drawCircle(Color.White.copy(.24f + i%6*.1f), (.45f+i%3*.32f).dp.toPx(), Offset(p.x*w, p.y*h))
        }
        val anchor = Offset(x, horizon - r*.97f)
        val shadow = Offset(x, horizon + r*.46f)
        scale(1f, .16f, shadow) { haze(shadow, Color(0x80472982), r*.94f) }
        haze(anchor, Color(0x5572EEFF), r*1.74f)
        rotate(12f, anchor) { crystal(anchor, r) }
        crystal(anchor + Offset(.87f*r, -.77f*r), r*.215f)
        crystal(anchor + Offset(-.86f*r, .61f*r), r*.135f)
    }
}

private fun DrawScope.crystal(o: Offset, r: Float) {
    translate(o.x, o.y) {
        scale(r, r, Offset.Zero) {
            val shape = Path().apply {
                moveTo(0f, -1f)
                cubicTo(.165f, -.33f, .28f, -.19f, .93f, 0f)
                cubicTo(.28f, .18f, .165f, .34f, 0f, 1f)
                cubicTo(-.165f, .34f, -.28f, .18f, -.93f, 0f)
                cubicTo(-.28f, -.19f, -.165f, -.33f, 0f, -1f)
            }
            val white = Color.White
            val lilac = Color(0xFFB1A6FF)
            val blue = Color(0xFF4663D6)
            val mint = Color(0xFF74FFE8)
            val pink = Color(0xFFFFCCFA)
            val axis = Offset(.62f, .56f)
            drawPath(shape, Brush.linearGradient(listOf(blue, mint, white, lilac, blue, pink, white, mint), -axis, axis))
            scale(.89f, .89f, Offset.Zero) {
                drawPath(shape, Brush.radialGradient(listOf(pink, lilac, Color(0xFF615BDC), mint, white),
                    Offset(-.29f, -.28f), 1.04f))
            }
            clipPath(shape) {
                val reflection = Path().apply {
                    moveTo(-1f, 0f)
                    cubicTo(-.24f, .04f, -.16f, .67f, .02f, .14f)
                    cubicTo(.13f, -.29f, .47f, .11f, 1f, 0f)
                    lineTo(1f, 1f); lineTo(-1f, 1f); close()
                }
                drawPath(reflection, Brush.linearGradient(listOf(mint, white, lilac, pink, blue, mint),
                    Offset(-.65f,.35f), Offset(.71f,.14f)))
                drawPath(reflection, white.copy(.85f), style = Stroke(.012f))
                drawCircle(Brush.radialGradient(listOf(white, white.copy(0f)), Offset(-.14f,-.24f), .24f), .24f, Offset(-.14f,-.24f))
            }
            drawPath(shape, white.copy(.86f), style = Stroke(.014f))
        }
    }
}
