package com.lumi.mmd.ui

import android.annotation.SuppressLint
import android.net.Uri
import kotlinx.coroutines.launch
import java.io.File
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lumi.mmd.core.MarketDownload
import com.lumi.mmd.core.SceneController
import com.lumi.mmd.core.Slot

private data class Download(val link: String, val agent: String, val name: String, val blob: String? = null)

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Market(controller: SceneController, onImport: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val home = MarketDownload.HOME
    val types = listOf("模型" to Slot.CHARACTER, "配件" to Slot.ACCESSORY, "场景" to Slot.STAGE)
    var slot by remember { mutableIntStateOf(Slot.CHARACTER) }
    val queue = remember { mutableStateListOf<Download>() }
    val scope = rememberCoroutineScope()
    var copying by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("请遵守作者配布条款，支持 ZIP 和单模型文件") }
    fun search(label: String) = home + "search?type=model&value=" + Uri.encode("MMD $label")
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    if (uri.toString().startsWith("blob:" + home)) return false
                    if (uri.scheme != "https") return true
                    if (request.isForMainFrame && !MarketDownload.official(uri.host.orEmpty())) {
                        if (!request.hasGesture() || uri.lastPathSegment?.substringAfterLast('.')?.lowercase() in listOf("zip", "pmx", "pmd")) {
                            queue.add(Download(uri.toString(), settings.userAgentString, URLUtil.guessFileName(uri.toString(), null, null)))
                        } else hint = "外部链接请用浏览器打开，下载后可从「添加」导入"
                        return true
                    }
                    return false
                }
                override fun onPageFinished(view: WebView, url: String) {
                    CookieManager.getInstance().flush()
                }
            }
            setDownloadListener { link, agent, disposition, mime, _ ->
                if (Uri.parse(link).scheme == "https") {
                    queue.add(Download(link, agent ?: settings.userAgentString, URLUtil.guessFileName(link, disposition, mime)))
                } else if (link.startsWith("blob:" + home)) {
                    queue.add(Download(home, "", "网页资源 ${queue.size + 1}.zip", retainBlob(link)))
                } else hint = "此下载方式需用浏览器，下载后可从「添加」导入"
            }
            loadUrl(search("模型"))
        }
    }
    DisposableEffect(web) {
        onDispose { web.stopLoading(); web.destroy() }
    }
    fun discard() {
        queue.removeAt(0).blob?.let { web.evaluateJavascript("delete window.$it", null) }
    }
    BackHandler {
        if (copying) return@BackHandler
        if (queue.isNotEmpty()) discard() else if (web.canGoBack()) web.goBack() else close()
    }
    Column(Modifier.fillMaxSize().blockTouches().background(ink.paper).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            BareIcon(LumiIcons.ChevronLeft, "网页返回") { if (web.canGoBack()) web.goBack() else close() }
            Text("模之屋", modifier = Modifier.weight(1f), fontSize = 17.sp)
            PillButton("浏览器") {
                val page = web.url ?: home
                if (MarketDownload.official(Uri.parse(page).host.orEmpty()) && page.startsWith("https://")) {
                    try {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(page)))
                    } catch (_: android.content.ActivityNotFoundException) { hint = "未找到浏览器" }
                }
            }
            PillButton("登录") { web.loadUrl(home + "login") }
            BareIcon(LumiIcons.Reset, "刷新") { web.reload() }
            BareIcon(LumiIcons.Close, "关闭市场", onClick = close)
        }
        Words(types, slot, Modifier.fillMaxWidth()) { selected ->
            slot = selected
            if (queue.isEmpty()) web.loadUrl(search(types.first { it.second == slot }.first))
        }
        val file = queue.firstOrNull()
        if (copying) Text(hint) else if (file != null) {
            Text("来自 ${Uri.parse(file.link).host} · ${file.name}", Modifier.padding(12.dp), maxLines = 2)
            Row {
                PillButton("取消") { discard() }
                PillButton("导入为" + types.first { it.second == slot }.first) {
                    val category = slot
                    scope.launch {
                        copying = true
                        var temp: File? = null
                        try {
                            if (file.blob != null) {
                                temp = File.createTempFile("web-", ".zip", context.cacheDir)
                                web.copyBlob(file.blob, temp) { hint = "正在接收网页文件 $it%" }
                            }
                            controller.importMarket(file.link, file.agent, file.name, category, temp)
                            onImport()
                            temp = null // The controller now owns this file.
                            discard()
                            if (queue.isEmpty()) close()
                        } catch (e: Exception) {
                            temp?.delete()
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            hint = "网页文件已失效，请重新下载"
                            discard()
                        } finally { copying = false }
                    }
                }
            }
        } else Text(hint, Modifier.padding(8.dp), color = ink.muted, fontSize = 12.sp)
        AndroidView(factory = { web }, modifier = Modifier.fillMaxWidth().weight(1f))
    }
}
