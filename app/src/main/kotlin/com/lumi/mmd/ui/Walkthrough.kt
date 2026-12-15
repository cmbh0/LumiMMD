package com.lumi.mmd.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal class Walkthrough {
    var step by mutableIntStateOf(-1)
    var rect by mutableStateOf<Rect?>(null)
    fun move(index: Int) {
        rect = null
        step = index
    }
}

internal val LocalWalkthrough = staticCompositionLocalOf<Walkthrough?> { null }

internal fun Modifier.guideTarget(index: Int) = composed {
    val tour = LocalWalkthrough.current
    if (tour?.step != index) this else onGloballyPositioned {
        if (tour.step == index) tour.rect = it.boundsInRoot()
    }
}

private val hints = listOf(
    "展开播放条" to "点播放键旁的时间或上箭头，查看进度、循环和速度。",
    "收起播放条" to "点右侧下箭头，给画面留出更多空间。",
    "打开编辑菜单" to "点右上角的更多按钮。灯光、舞台、脚本和导出都在这里。",
    "进入 AI 助手" to "点高亮的入口，试试生成编辑方案。确认前不会修改场景。"
)

@Composable
internal fun WalkthroughOverlay(tour: Walkthrough) {
    val hint = hints.getOrNull(tour.step) ?: return
    val target = tour.rect
    val accent = ink.accent
    val pulse by rememberInfiniteTransition(label="spotlight").animateFloat(0f,1f,
        infiniteRepeatable(tween(1050),RepeatMode.Restart),label="pulse")
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        // Four touch shields leave the actual control exposed. No synthetic click.
        fun shield(x: Float, y: Float, width: Float, height: Float): Modifier = with(density) {
            Modifier.offset(x.toDp(),y.toDp()).size(width.coerceAtLeast(0f).toDp(),height.coerceAtLeast(0f).toDp()).blockTouches()
        }
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color.Black.copy(alpha=.57f))
            if (target != null) {
                val hole = target.inflate(3.dp.toPx())
                val round = CornerRadius(16.dp.toPx())
                drawRoundRect(Color.Transparent,hole.topLeft,hole.size,round,blendMode=BlendMode.Clear)
                drawRoundRect(accent,hole.topLeft,hole.size,round,style=Stroke(2.dp.toPx()))
                val ring = hole.inflate(pulse*12.dp.toPx())
                drawRoundRect(accent.copy(alpha=1f-pulse),ring.topLeft,ring.size,round,style=Stroke(2.dp.toPx()))
            }
        }
        if (target == null) Box(Modifier.fillMaxSize().blockTouches()) else {
            Box(shield(0f,0f,w,target.top))
            Box(shield(0f,target.bottom,w,h-target.bottom))
            Box(shield(0f,target.top,target.left,target.height))
            Box(shield(target.right,target.top,w-target.right,target.height))
        }
        val bottom = target != null && target.center.y < h / 2
        key(tour.step) {
            val enter = remember { Animatable(0f) }
            LaunchedEffect(Unit) { enter.animateTo(1f,tween(260)) }
            Column(Modifier.align(if (bottom) Alignment.BottomCenter else Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp).widthIn(max=390.dp)
                .graphicsLayer { alpha = enter.value; translationY = (1f-enter.value)*22.dp.toPx()*(if(bottom) 1 else -1) }
                .clip(RoundedCornerShape(24.dp)).background(ink.paper).blockTouches().padding(horizontal=18.dp,vertical=10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("${tour.step+1} / ${hints.size}",color=accent,fontSize=13.sp)
                    Text(hint.first,Modifier.weight(1f).padding(start=12.dp),fontWeight=FontWeight.Bold,fontSize=16.sp)
                    TextButton(onClick={tour.move(-1)}) { Text("退出引导",color=accent) }
                }
                Text(hint.second,Modifier.padding(bottom=6.dp),fontSize=14.sp,lineHeight=20.sp,color=ink.muted)
            }
        }
    }
}
