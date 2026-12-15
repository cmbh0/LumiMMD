package com.lumi.mmd.ui

import android.annotation.SuppressLint
import android.webkit.*
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lumi.mmd.core.*
import kotlinx.coroutines.*

internal val LocalMarket = staticCompositionLocalOf<MarketApi> { PlayBox }

private suspend fun <T> request(failed: (MarketError) -> Unit, block: () -> T): T? = try {
    withContext(Dispatchers.IO) { block() }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    failed(e as? MarketError ?: MarketError("无法获取资源，请检查网络后重试"))
    null
}

@Composable
internal fun Market(controller: SceneController, onImport: () -> Unit, close: () -> Unit) {
    val api = LocalMarket.current
    var account by remember { mutableStateOf<MarketAccount?>(null) }
    var pending by remember { mutableStateOf(MarketSession.read()) }
    var checkError by remember { mutableStateOf("") }
    var checkAttempt by remember { mutableIntStateOf(0) }
    val session = account?.session
    var login by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf(Department.MODEL) }
    var keyword by remember { mutableStateOf("") }
    var sort by remember { mutableIntStateOf(1) }
    var mmd by remember { mutableStateOf(true) }
    var page by remember(group, keyword, sort, mmd) { mutableIntStateOf(1) }
    var refresh by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Work?>(null) }
    val grid = rememberLazyGridState()
    var result by remember(group, keyword, sort, mmd, page) { mutableStateOf<Catalog?>(null) }
    var error by remember { mutableStateOf("") }
    fun disconnect() {
        MarketSession.clear()
        pending = null
        account = null
        checkError = ""
    }
    fun startLogin() {
        pending = MarketSession.read()
        login = pending == null
    }
    fun expired() {
        disconnect()
        controller.toast("登录已失效，请重新登录")
    }
    LaunchedEffect(pending, checkAttempt) {
        val candidate = pending ?: return@LaunchedEffect
        checkError = ""
        val verified = request({
            if (it.expired) expired() else checkError = "暂时无法验证账号，已保留本机登录态"
        }) { api.verify(candidate) } ?: return@LaunchedEffect
        account = verified
        pending = null
    }
    fun back() {
        when {
            login -> login = false
            pending != null -> pending = null
            selected != null -> selected = null
            else -> close()
        }
    }
    BackHandler { back() }
    LaunchedEffect(group, keyword, sort, mmd, page, refresh, session, pending) {
        if (pending != null) return@LaunchedEffect
        error = ""
        result = null
        if (keyword.isNotBlank()) delay(350)
        val query = keyword.trim()
        val category = group
        val order = sort
        val number = page
        val only = mmd
        result = request({ if (it.expired && session != null) expired() else error = it.notice }) {
            api.catalog(category, query, order, number, only, session)
        }
        grid.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize().blockTouches().background(ink.paper).windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            val checking = pending != null
            BareIcon(if (selected == null && !login && !checking) LumiIcons.Close else LumiIcons.ChevronLeft,
                when { login -> "取消登录"; checking -> "取消验证"; selected != null -> "返回市场"; else -> "关闭市场" }) { back() }
            Column(Modifier.weight(1f)) {
                Text(if (login) "登录模之屋" else "模之屋", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("国内版  ·  " + (account?.nickname ?: "简体中文"), color = ink.muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!login && !checking) SolidButton(if (session != null) "退出登录" else "登录", icon = LumiIcons.Person) {
                if (session != null) disconnect() else startLogin()
            }
        }
        val work = selected
        when {
            login -> Login { candidate ->
                login = false
                pending = candidate
            }
            pending != null -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (checkError.isBlank()) {
                    Loading()
                    Text("正在验证模之屋账号…", color = ink.muted)
                } else {
                    Retry(checkError, "重新验证") { checkAttempt++ }
                    SolidButton("重新登录") { disconnect(); login = true }
                    Text("先逛市场", Modifier.clickable { pending = null }.padding(16.dp), color = ink.accent)
                }
            }
            work != null -> key(work.id, session) {
                Detail(api, work, group, session, { startLogin() }, { expired() }) {
                    controller.importMarket(it, group.slot)
                    onImport()
                    close()
                }
            }
            else -> {
                FilterInput(keyword, "搜索" + group.title) { keyword = it }
                Row(Modifier.padding(vertical = 9.dp).fillMaxWidth().clip(CircleShape).background(ink.well).padding(3.dp)) {
                    for (tab in Department.values()) {
                        val active = group == tab
                        Box(Modifier.weight(1f).then(if (active) Modifier.glass(22) else Modifier.clip(CircleShape))
                            .clickable { group = tab }.height(36.dp), contentAlignment = Alignment.Center) {
                            Text(tab.title, color = if (active) ink.text else ink.muted, fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Words(listOf("最新" to 1, "热门" to 3, "下载" to 4, "收藏" to 5), sort) { sort = it }
                    Word(if (mmd) "仅 MMD ✓" else "全部格式", mmd) { mmd = !mmd }
                }
                val catalog = result
                when {
                    error.isNotEmpty() -> Retry(error) { refresh++ }
                    catalog == null -> Loading()
                    catalog.works.isEmpty() -> Retry("没有匹配的" + group.title, "重置筛选") {
                        keyword = ""; mmd = true; sort = 1; page = 1; refresh++
                    }
                    else -> {
                        LazyVerticalGrid(GridCells.Adaptive(144.dp), Modifier.weight(1f), state = grid,
                            contentPadding = PaddingValues(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(catalog.works.distinctBy { it.id }, key = { it.id }) { item ->
                                Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { selected = item }) {
                                    Cover(item.cover, Modifier.fillMaxWidth().aspectRatio(1.12f), true)
                                    Text(item.title, Modifier.padding(top = 7.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text(item.author, fontSize = 12.sp, color = ink.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(bottom = 5.dp).glass(24), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            BareIcon(LumiIcons.ChevronLeft, "上一页", enabled = page > 1) { page-- }
                            Text("$page / ${catalog.lastPage}   ·   共 ${catalog.total} 件", fontSize = 13.sp)
                            BareIcon(LumiIcons.ChevronRight, "下一页", enabled = page < catalog.lastPage) { page++ }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Detail(api: MarketApi, item: Work, group: Department, session: MarketSession?,
                   login: () -> Unit, expired: () -> Unit, import: (Distribution) -> Unit) {
    var info by remember { mutableStateOf<WorkInfo?>(null) }
    var error by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf(emptyList<Distribution>()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val failed: (MarketError) -> Unit = { if (session != null && it.expired) expired() else error = it.notice }
    LaunchedEffect(retry) {
        error = ""
        info = request(failed) { api.detail(item.id, session) }
    }
    val data = info
    if (data == null) {
        if (error.isEmpty()) Loading() else Retry(error) { retry++ }
        return
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (data.pictures.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(data.pictures) { Cover(it, Modifier.fillParentMaxWidth(if (data.pictures.size > 1) .9f else 1f).height(268.dp), false) }
        }
        Text(data.work.title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("${data.work.author}   ·   ${data.work.downloads} 次下载   ${data.work.date.take(10)}", color = ink.muted, fontSize = 13.sp)
        if (data.permissions.isNotEmpty()) Text(data.permissions, color = ink.accent, fontSize = 13.sp)
        if (data.requirements.isNotEmpty()) Text("配布条件  " + data.requirements, fontSize = 14.sp)
        if (data.description.isNotBlank()) Text(data.description, fontSize = 14.sp, lineHeight = 22.sp)
        Hairline()
        Text("请遵守作者的使用条款。支持 ZIP 和单模型文件。", color = ink.muted, fontSize = 13.sp)
        if (error.isNotEmpty()) Text(error, color = ink.danger)
        when {
            session == null -> SolidButton("登录后下载", onClick = login)
            !data.downloadable -> Text("作者未开放下载", color = ink.muted)
            busy -> Loading()
            files.isNotEmpty() -> {
                Text("选择文件导入" + group.title, fontWeight = FontWeight.Medium)
                files.forEach { file ->
                    Text(file.name, Modifier.fillMaxWidth().glass(16).clickable { import(file) }.padding(15.dp), color = ink.accent)
                }
            }
            else -> {
                if (data.locked) FilterInput(password, "配布密码", secret = true) { password = it }
                SolidButton("同意条款并获取文件") {
                    val input = password
                    if (data.locked && input.isBlank()) error = "请输入配布密码"
                    else {
                        busy = true
                        error = ""
                        scope.launch {
                            files = request(failed) { api.files(item.id, input, session) }.orEmpty()
                            busy = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FilterInput(value: String, hint: String, secret: Boolean = false, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(ink.well).padding(start = 14.dp).height(44.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (secret) LumiIcons.Lock else LumiIcons.Search, null, Modifier.size(18.dp), tint = ink.muted)
        BasicTextField(value, { change(it.take(128)) }, Modifier.weight(1f).padding(horizontal = 9.dp),
            textStyle = TextStyle(color = ink.text, fontSize = 15.sp), cursorBrush = SolidColor(ink.accent),
            singleLine = true, visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field -> Box { if (value.isEmpty()) Text(hint, color = ink.muted, fontSize = 15.sp); field() } })
        if (value.isNotEmpty()) BareIcon(LumiIcons.Close, "清空输入") { change("") }
    }
}

@Composable
private fun Retry(message: String, label: String = "重试", retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = ink.muted, modifier = Modifier.padding(12.dp))
        SolidButton(label, onClick = retry)
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

internal fun allowedLoginPage(uri: Uri): Boolean {
    if (uri.scheme != "https" || uri.port !in listOf(-1, 443) || uri.userInfo != null) return false
    return when (uri.host) {
        "www.aplaybox.com" -> uri.path?.trimEnd('/') in setOf("", "/login", "/register", "/findback", "/bind")
        "passport.bilibili.com" -> true
        else -> false
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Login(done: (MarketSession) -> Unit) {
    var pageError by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf("www.aplaybox.com") }
    // Cookie changes from SPA logins do not necessarily trigger a page navigation.
    LaunchedEffect(Unit) {
        while (true) {
            val candidate = MarketSession.read()
            if (candidate != null) {
                withContext(Dispatchers.IO) { CookieManager.getInstance().flush() }
                done(candidate)
                break
            }
            delay(450)
        }
    }
    if (pageError) {
        Retry("无法打开模之屋登录页，请检查网络") { pageError = false }
        return
    }
    Text(host, color = ink.muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
    AndroidView(factory = { context ->
        WebView(context).apply {
            CookieManager.getInstance().setAcceptCookie(true)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    host = Uri.parse(url).host.orEmpty()
                }
                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) pageError = true
                }
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    if (request.isForMainFrame) !allowedLoginPage(request.url) else request.url.scheme != "https"
            }
            // Set only the site's own locale preference before it can auto-select
            // another language from the IP address. No JS bridge or form access.
            loadDataWithBaseURL(MarketDownload.HOME,
                """<script>try{localStorage.setItem('language',JSON.stringify('cn'))}catch(e){}
                    location.replace('https://www.aplaybox.com/login')</script>""",
                "text/html", "UTF-8", null)
        }
    }, modifier = Modifier.fillMaxSize(), onRelease = { it.stopLoading(); it.destroy() })
}
