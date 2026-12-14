package com.lumi.mmd.ui

import android.util.Base64
import android.webkit.WebView
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import org.json.JSONTokener

// FileSaver revokes its blob URL after a short timeout. Keep a reference in the
// originating document while the user picks a category. No native JS interface.
internal fun WebView.retainBlob(link: String): String {
    require(link.startsWith("blob:https://www.aplaybox.com/"))
    val key = "lumi" + java.util.UUID.randomUUID().toString().replace("-", "")
    val quoted = org.json.JSONObject.quote(link)
    evaluateJavascript("""
        window.$key = {size:0};
        fetch($quoted).then(r=>r.blob()).then(b=>{
            window.$key.blob=b; window.$key.size=b.size||-1
        }).catch(()=>{if(window.$key) window.$key.size=-1});
    """.trimIndent(), null)
    return key
}

private suspend fun WebView.evaluate(script: String): String =
    suspendCancellableCoroutine { continuation ->
        evaluateJavascript(script) { continuation.resume(it ?: "null") }
    }

internal suspend fun WebView.copyBlob(key: String, target: File, progress: (Int) -> Unit) {
    val size = withTimeout(30000) {
        var length = 0
        while (length == 0) {
            length = evaluate("window.$key.size").toInt()
            if (length == 0) delay(50)
        }
        length
    }
    require(size in 1..1073741824)
    target.outputStream().use { output ->
        var offset = 0
        while (offset < size) {
            val end = minOf(offset + 384 * 1024, size)
            evaluate("""
                (function(s){
                    s.chunk=null;
                    const reader=new FileReader();
                    reader.onload=()=>s.chunk=reader.result.split(',')[1];
                    reader.readAsDataURL(s.blob.slice($offset,$end));
                })(window.$key)
            """.trimIndent())
            val data = withTimeout(10000) {
                var chunk = "null"
                while (chunk == "null") {
                    delay(15)
                    chunk = evaluate("window.$key.chunk")
                }
                chunk
            }
            withContext(Dispatchers.IO) {
                require(data.length < 800000)
                val bytes = Base64.decode(JSONTokener(data).nextValue() as String, Base64.DEFAULT)
                require(bytes.size == end - offset)
                output.write(bytes)
            }
            offset = end
            progress((offset.toLong()*100/size).toInt())
        }
    }
}
