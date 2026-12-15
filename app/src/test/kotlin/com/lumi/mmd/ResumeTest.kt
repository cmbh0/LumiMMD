package com.lumi.mmd

import com.lumi.mmd.core.MarketDownload
import java.net.URL
import java.io.File
import javax.net.ssl.HttpsURLConnection
import org.junit.Test
import org.junit.Assert.*

class ResumeTest {
    private val link = "https://oss.aplaybox.com/file.zip"
    private class Reply(url: URL, val status: Int, val body: ByteArray, val range: String? = null) : HttpsURLConnection(url) {
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = when (name) {
            "ETag" -> "\"v1\""
            "Content-Range" -> range
            else -> null
        }
        override fun getContentLengthLong() = body.size.toLong()
        override fun getInputStream() = body.inputStream()
        override fun disconnect() {}
        override fun connect() = error("unexpected network")
        override fun usingProxy() = false
        override fun getCipherSuite() = ""
        override fun getLocalCertificates() = null
        override fun getServerCertificates() = null
    }
    @Test fun pauseThenResume() {
        val target = File.createTempFile("download","part")
        val data = ByteArray(123456) { (it%131).toByte() }
        var active = true
        var tag = ""
        try {
            MarketDownload.fetch(link,target,"",{ active },{ _,v -> tag=v },{ active=false }) { Reply(it,200,data) }
            val offset=target.length().toInt()
            assertTrue(offset in 1 until data.size)
            val reply = Reply(URL(link),206,data.copyOfRange(offset,data.size),"bytes $offset-123455/123456")
            MarketDownload.fetch(link,target,tag,{true},{_,_->},{}) { reply }
            assertEquals("bytes=$offset-",reply.getRequestProperty("Range"))
            assertEquals("\"v1\"",reply.getRequestProperty("If-Range"))
            assertArrayEquals(data,target.readBytes())
        } finally { target.delete() }
    }
    @Test fun rejectsWrongOffsetAndReplacesOnFullResponse() {
        val target = File.createTempFile("download","part")
        try {
            target.writeText("old")
            assertTrue(runCatching {
                MarketDownload.fetch(link,target,"\"v1\"",{true},{_,_->},{}) { Reply(it,206,"abc".toByteArray(),"bytes 2-4/5") }
            }.isFailure)
            assertEquals("old",target.readText())
            MarketDownload.fetch(link,target,"\"v1\"",{true},{_,_->},{}) { Reply(it,200,"new".toByteArray()) }
            assertEquals("new",target.readText())
        } finally { target.delete() }
    }
}
