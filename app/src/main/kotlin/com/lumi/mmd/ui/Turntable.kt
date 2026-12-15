package com.lumi.mmd.ui

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import kotlin.math.*

// Fill the largest gaps first, so even the first few images cover a whole turn.
internal fun angleOrder(count: Int): List<Int> = buildSet {
    var steps = 1
    while (steps < count) {
        repeat(steps) { add(it * count / steps) }
        steps *= 2
    }
    addAll(0 until count)
}.toList()

internal fun nearestAngle(target: Int, count: Int, available: Set<Int>) =
    available.minByOrNull { abs(it - target).let { d -> min(d, count - d) } }

@Composable
internal fun Turntable(links: List<String>) = key(links) {
    val count = links.size
    val frames = remember { mutableStateMapOf<Int, Bitmap>() }
    var retry by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var position by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(retry) {
        finished = false
        val pending = angleOrder(count).filterNot(frames::containsKey).iterator()
        coroutineScope {
            repeat(3) {
                launch {
                    while (isActive && pending.hasNext()) {
                        val i = pending.next()
                        val image = request({}) { loadCover(links[i], count) }
                        if (image != null) frames[i] = image
                    }
                }
            }
        }
        finished = true
    }
    val ready = frames.size >= 2
    LaunchedEffect(playing, ready) {
        if (playing && ready) while (isActive) {
            delay(max(50L, 4800L / count))
            position = (position + 1) % count
        }
    }
    val index = nearestAngle(position.roundToInt().mod(count), count, frames.keys)
    val bitmap = index?.let { frames[it] }
    Box(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(20.dp)).background(ink.well)
        .pointerInput(count) {
            detectHorizontalDragGestures { change, dx ->
                change.consume()
                playing = false
                position = ((position + dx * count / size.width) % count + count) % count
            }
        }, contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap.asImageBitmap(), "角色预览 · 第 ${index!! + 1} 个角度", Modifier.fillMaxSize())
        else if (finished) Text("预览加载失败", color = ink.muted)
        else CircularProgressIndicator(color = ink.accent)
        if (!finished) LinearProgressIndicator(progress = { frames.size.toFloat() / count },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(), color = ink.accent)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("左右滑动旋转", fontSize = 14.sp)
            Text("已加载 ${frames.size} / $count", color = ink.muted, fontSize = 12.sp)
        }
        if (finished && frames.size < count) TextButton(onClick = { retry++ }) { Text("重试") }
        if (ready) PillButton(if (playing) "暂停" else "自动旋转") { playing = !playing }
    }
}
