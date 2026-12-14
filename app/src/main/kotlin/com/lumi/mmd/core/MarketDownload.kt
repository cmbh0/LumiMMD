package com.lumi.mmd.core

import android.webkit.CookieManager
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal object MarketDownload {
    const val HOME = "https://www.aplaybox.com/"
    private const val LIMIT = 1024L * 1024 * 1024

    fun official(host: String) = host.equals("aplaybox.com", true) || host.endsWith(".aplaybox.com", true)

    fun fetch(link: String, agent: String, target: File, progress: (Long) -> Unit) {
        var url = URL(link)
        repeat(6) {
            require(url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443))
            val conn = url.openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.setRequestProperty("User-Agent", agent)
                conn.setRequestProperty("Referer", HOME)
                if (official(url.host)) {
                    CookieManager.getInstance().getCookie(url.toString())?.let { conn.setRequestProperty("Cookie", it) }
                }
                when (conn.responseCode) {
                    301, 302, 303, 307, 308 -> url = URL(url, requireNotNull(conn.getHeaderField("Location")))
                    200 -> {
                        require(conn.contentLengthLong <= LIMIT && conn.contentType?.startsWith("text/") != true)
                        conn.inputStream.use { input ->
                            target.outputStream().use { out ->
                                val buffer = ByteArray(65536)
                                var total = 0L
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    require(total <= LIMIT)
                                    out.write(buffer, 0, count)
                                    if (total shr 20 != (total-count) shr 20) progress(total shr 20)
                                }
                            }
                        }
                        return
                    }
                    else -> error("无法下载")
                }
            } finally { conn.disconnect() }
        }
        error("重定向过多")
    }
}
