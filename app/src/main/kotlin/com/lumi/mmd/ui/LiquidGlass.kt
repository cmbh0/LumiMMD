package com.lumi.mmd.ui

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.lumi.mmd.core.MmdSurfaceView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

internal enum class GlassMode { SOLID, BLUR, LENS }

internal fun glassMode(sdk: Int) = when {
    sdk >= 33 -> GlassMode.LENS
    sdk >= 31 -> GlassMode.BLUR
    else -> GlassMode.SOLID
}

internal val LocalGlass = compositionLocalOf<Backdrop?> { null }

/** Only sample layers behind this component. Recording the lens itself would create a render cycle. */
@Composable
internal fun Modifier.glass(
    radius: Int = 24,
    panel: Boolean = false,
    source: Backdrop? = LocalGlass.current,
    tint: Color = if (ink.light) Color.White else Color(0xFF101013),
    opacity: Float = if (panel) .81f else .57f,
    blurDp: Float = if (panel) 13f else 6f,
    elevation: Boolean = true,
    strength: Float = 1f
): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    val mode = glassMode(Build.VERSION.SDK_INT)
    if (mode == GlassMode.SOLID || source == null) return clip(shape).background(tint)
    val rim = minOf(radius * .55f, 13f)
    return drawBackdrop(
        backdrop = source,
        shape = { shape },
        effects = {
            vibrancy()
            blur(blurDp.dp.toPx())
            if (mode == GlassMode.LENS) {
                lens(rim.dp.toPx(), (rim * .90f * strength).dp.toPx(),
                    depthEffect = true, chromaticAberration = !panel && radius >= 20)
            }
        },
        highlight = { Highlight(width = .9.dp, alpha = if (panel) .58f else .95f) },
        shadow = if (elevation) ({ Shadow(radius = if (panel) 16.dp else 9.dp) }) else null,
        onDrawSurface = { drawRect(tint.copy(alpha = opacity)) }
    )
}

internal fun captureSize(width: Int, height: Int): IntSize {
    val scale = minOf(1f, 720f / maxOf(width, height, 1))
    return IntSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}

/** A GLSurfaceView is composited separately. Only sample that surface, never the window or WebView. */
@Composable
private fun sceneFrames(view: MmdSurfaceView, enabled: Boolean): State<ImageBitmap?> {
    val image = remember(view, enabled) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(view, enabled) {
        if (!enabled) return@LaunchedEffect
        val handler = Handler(Looper.getMainLooper())
        var lastFrame = -1L
        var next = 0
        val buffers = arrayOfNulls<Bitmap>(3)
        while (isActive) {
            val frame = view.renderedFrames
            if (!view.isShown || view.windowVisibility != View.VISIBLE || !view.holder.surface.isValid ||
                view.width <= 0 || view.height <= 0 || frame == lastFrame) {
                delay(65)
                continue
            }
            val size = captureSize(view.width, view.height)
            val target = buffers[next]?.takeIf { it.width == size.width && it.height == size.height }
                ?: Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888).also { buffers[next] = it }
            // Wait for the GL swap. Keep only one copy in flight and never write to the visible buffer.
            withFrameNanos { }
            val copied = suspendCancellableCoroutine { continuation ->
                try {
                    PixelCopy.request(view, target, { continuation.resume(it == PixelCopy.SUCCESS) }, handler)
                } catch (_: IllegalArgumentException) {
                    // Surface destroyed between the validity check and the request.
                    continuation.resume(false)
                }
            }
            if (copied && isActive) {
                image.value = target.asImageBitmap()
                lastFrame = frame
                next = (next + 1) % buffers.size
            }
            delay(if (copied) 42L else 200L)
        }
    }
    return image
}

@Composable
internal fun SceneLayers(view: View, visible: Boolean, content: @Composable () -> Unit) {
    val sample = visible && Build.VERSION.SDK_INT >= 31
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val layer = if (view is MmdSurfaceView) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            val image = sceneFrames(view, sample)
            // Draw into Backdrop's recording only. The viewport stays at native GL resolution.
            val frames = rememberLayerBackdrop {
                image.value?.let {
                    drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                }
            }
            if (sample) Box(Modifier.fillMaxSize().layerBackdrop(frames))
            frames
        } else {
            val background = rememberLayerBackdrop()
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().layerBackdrop(background))
            background
        }
        CompositionLocalProvider(LocalGlass provides if (sample) layer else null) { content() }
    }
}
