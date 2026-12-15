package com.lumi.mmd.core

import java.io.File
import java.io.FileOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal object MarketDownload {
    const val HOME = "https://www.aplaybox.com/"
    private const val LIMIT = 1024L * 1024 * 1024

    fun official(host: String) = host.equals("aplaybox.com", true) || host.endsWith(".aplaybox.com", true)

    fun allowed(url: URL) = url.protocol == "https" && url.userInfo == null &&
        url.port in listOf(-1, 443) && official(url.host)

    fun rangeTotal(header: String?, offset: Long): Long {
        val parts = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(header.orEmpty())
            ?.groupValues ?: error("服务器未确认续传范围")
        val total = parts[3].toLong()
        require(parts[1].toLong() == offset && parts[2].toLong() == total - 1 && total > offset)
        return total
    }

    fun fetch(link: String, target: File, validator: String, active: () -> Boolean,
              headers: (Long, String) -> Unit, progress: (Long) -> Unit,
              connect: (URL) -> HttpsURLConnection = { it.openConnection() as HttpsURLConnection }) {
        var url = URL(link)
        var offset = if (validator.isBlank()) 0L else target.length()
        repeat(7) {
            require(allowed(url))
            if (!active()) return
            val conn = connect(url)
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 25000
                conn.setRequestProperty("Referer", HOME)
                conn.setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) {
                    conn.setRequestProperty("Range", "bytes=$offset-")
                    conn.setRequestProperty("If-Range", validator)
                }
                when (val code = conn.responseCode) {
                    301, 302, 303, 307, 308 -> url = URL(url, requireNotNull(conn.getHeaderField("Location")))
                    416 -> { require(offset > 0); offset = 0 }
                    401, 403, 404 -> throw MarketError("链接失效，请回作品重新获取")
                    200, 206 -> {
                        val resume = code == 206
                        val tag = conn.getHeaderField("ETag")?.takeIf { !it.startsWith("W/") }
                            ?: conn.getHeaderField("Last-Modified").orEmpty()
                        if (resume && offset > 0 && tag.isNotEmpty() && tag != validator) {
                            offset = 0
                            return@repeat
                        }
                        val length = if (resume) rangeTotal(conn.getHeaderField("Content-Range"), offset)
                            else conn.contentLengthLong
                        if (length > LIMIT) throw MarketError("超过 1 GiB 限制")
                        require(conn.contentType?.startsWith("text/") != true && conn.contentEncoding in listOf(null,"identity"))
                        if (!active()) return
                        var count = if (resume) offset else 0L
                        conn.inputStream.use { input ->
                            FileOutputStream(target, resume).use { out ->
                                headers(length, if (resume && tag.isEmpty()) validator else tag)
                                val bytes = ByteArray(65536)
                                while (active()) {
                                    val n = input.read(bytes)
                                    if (n < 0) break
                                    count += n
                                    require(count <= LIMIT && (length < 0 || count <= length))
                                    out.write(bytes, 0, n)
                                    progress(count)
                                }
                            }
                        }
                        if (active()) require(count > 0 && (length < 0 || count == length))
                        return
                    }
                    else -> error("下载失败")
                }
            } finally { conn.disconnect() }
        }
        error("重定向过多")
    }
}
