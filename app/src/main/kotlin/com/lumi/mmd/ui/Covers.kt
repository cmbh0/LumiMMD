package com.lumi.mmd.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.lumi.mmd.core.limitedBytes
import com.lumi.mmd.core.MarketDownload
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private val parallel = Semaphore(4)
private val covers = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

internal fun loadCover(link: String, frameCount: Int = 0): Bitmap? {
    val url = URL(link)
    require(url.protocol == "https" && url.host == "oss.aplaybox.com" && url.port in listOf(-1, 443) && url.userInfo == null)
    val conn = url.openConnection() as HttpsURLConnection
    try {
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 8000
        conn.readTimeout = 12000
        conn.setRequestProperty("Referer", MarketDownload.HOME)
        if (conn.responseCode != 200) return null
        val bytes = conn.inputStream.use { it.limitedBytes(6 * 1024 * 1024) }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth !in 1..32768 || opts.outHeight !in 1..32768) return null
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 960) opts.inSampleSize *= 2
        if (frameCount > 0) {
            // Keep the complete rotation within 28 MiB even if the decoder needs ARGB.
            val budget = 28 * 1024 * 1024 / frameCount / 4
            while ((opts.outWidth / opts.inSampleSize + 1L) * (opts.outHeight / opts.inSampleSize + 1L) > budget)
                opts.inSampleSize *= 2
        }
        opts.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { if (frameCount == 0) covers.put(link, it) }
    } finally { conn.disconnect() }
}

@Composable
internal fun Cover(link: String, modifier: Modifier, crop: Boolean) = key(link) {
    val image by produceState(covers.get(link)) {
        if (value == null && link.isNotEmpty()) value = withContext(Dispatchers.IO) {
            parallel.withPermit { covers.get(link) ?: runCatching { loadCover(link) }.getOrNull() }
        }
    }
    Box(modifier.clip(RoundedCornerShape(15.dp)).background(ink.well), contentAlignment = Alignment.Center) {
        val cover = image
        if (cover == null) Icon(LumiIcons.Photo, null, Modifier.size(28.dp), tint = ink.faint)
        else Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
    }
}
