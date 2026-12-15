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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.lumi.mmd.core.*
import kotlinx.coroutines.*

internal val LocalMarketVault = staticCompositionLocalOf<MarketVault?> { null }
internal val LocalMarket = staticCompositionLocalOf<MarketApi> { PlayBox }

internal suspend fun <T> request(failed: (MarketError) -> Unit, block: () -> T): T? = try {
    withContext(Dispatchers.IO) { block() }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    failed(e as? MarketError ?: MarketError("无法获取资源，请检查网络后重试"))
    null
}

@Composable
internal fun Market(controller: SceneController, initial: String, onImport: () -> Unit, onIdentity: (String?) -> Unit, close: () -> Unit) {
    val api = LocalMarket.current
    val context = LocalContext.current
    val vault = LocalMarketVault.current ?: remember { MarketVault(context) }
    var restoring by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<MarketAccount?>(null) }
    var pending by remember { mutableStateOf<MarketSession?>(null) }
    var savedSession by remember { mutableStateOf<MarketSession?>(null) }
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
    val queue = remember { TransferQueue.get(context) }
    val stack = remember { mutableStateListOf<Any>().apply { if(initial=="downloads") add(Downloads) } }
    val screen = stack.lastOrNull()
    val selected = screen as? Work
    fun push(item: Any) { stack.add(item) }
    val grid = rememberLazyGridState()
    var result by remember(group, keyword, sort, mmd, page) { mutableStateOf<Catalog?>(null) }
    var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        savedSession = withContext(Dispatchers.IO) { vault.load() }
        pending = MarketSession.read() ?: savedSession
        restoring = false
    }
    fun disconnect() {
        stack.clear()
        queue.logout()
        onIdentity(null)
        savedSession = null
        vault.clear()
        MarketSession.clear()
        pending = null
        account = null
        checkError = ""
    }
    fun startLogin() {
        pending = MarketSession.read() ?: savedSession
        login = pending == null
    }
    fun expired() {
        disconnect()
        controller.toast("登录已失效，请重新登录")
    }
    fun connected(verified: MarketAccount) {
        account = verified
        pending = null
        onIdentity(verified.nickname)
        login = false
    }
    LaunchedEffect(pending, checkAttempt) {
        val candidate = pending ?: return@LaunchedEffect
        checkError = ""
        val verified = request({
            val saved = savedSession
            when {
                !it.expired -> checkError = "暂时无法验证账号，已保留本机登录态"
                // Only try the saved record for the same account and once per restore.
                saved != null && candidate.uid == saved.uid && !candidate.sameAs(saved) -> pending = saved
                else -> expired()
            }
        }) { api.verify(candidate) } ?: return@LaunchedEffect
        if (savedSession != null && savedSession?.uid != candidate.uid) {
            savedSession = null
            vault.clear()
        }
        connected(verified)
    }
    fun back() {
        when {
            login -> login = false
            pending != null -> pending = null
            initial == "downloads" && stack.size == 1 -> close()
            stack.isNotEmpty() -> stack.removeAt(stack.lastIndex)
            else -> close()
        }
    }
    BackHandler { back() }
    LaunchedEffect(group, keyword, sort, mmd, page, refresh, session, pending, restoring) {
        if (pending != null || restoring) return@LaunchedEffect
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
            BareIcon(if (screen == null && !login && !checking) LumiIcons.Close else LumiIcons.ChevronLeft,
                when { login -> "取消登录"; checking -> "取消验证"; screen != null -> "返回市场"; else -> "关闭市场" }) { back() }
            Column(Modifier.weight(1f)) {
                Text(when { login -> "登录模之屋"; screen is Profile -> if (screen.uid==session?.uid) "我的模之屋" else "作者主页"; screen is Work -> "作品详情"; else -> "模之屋" }, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("国内版  ·  " + (account?.nickname ?: "简体中文"), color = ink.muted, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if(!login && !checking && screen != Downloads) BareIcon(LumiIcons.Archive,"下载中心") { push(Downloads) }
            if (session != null && screen == null) {
                PillButton(if (saving) "保存中…" else "保存凭证", color = ink.accent, enabled = !saving) {
                    val current = account ?: return@PillButton
                    saving = true
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) { runCatching { vault.save(current) }.isSuccess }
                        saving = false
                        controller.toast(if (saved) "已在本机加密保存登录凭证" else "加密保存失败，网页登录仍然有效")
                    }
                }
                TextButton(onClick = { disconnect() }, enabled = !saving) {
                    Text("退出登录", color = ink.muted, fontSize = 13.sp)
                }
            } else if (session == null && !login && !checking && !restoring) {
                SolidButton("登录", icon = LumiIcons.Person) { startLogin() }
            }
        }
        val work = selected
        when {
            restoring -> Loading()
            login -> Login(api, vault) { verified, message ->
                connected(verified)
                controller.toast(message)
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
            screen == Downloads -> DownloadPage(queue,session,controller,::push) { onImport(); close() }
            screen is Profile -> key(screen.uid,session) {
                AuthorPage(api,screen,session,{ stack[stack.lastIndex]=it },::push,::startLogin,::expired)
            }
            work != null -> key(work.id, session) {
                Detail(api, work, group, session, ::startLogin, ::expired, { push(Profile(it)) }) { file,slot ->
                    if(session!=null) {
                        queue.add(work,file,slot,session)
                        controller.toast("已加入下载任务")
                        push(Downloads)
                    }
                }
            }
            else -> {
                if(session!=null) Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom=8.dp),
                    horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    for ((label,tab) in listOf("我的关注" to Shelf.FOLLOWING,"关注动态" to Shelf.FEED,"我的收藏" to Shelf.SAVED,"下载记录" to Shelf.HISTORY,"个人主页" to Shelf.WORKS,"我的粉丝" to Shelf.FANS)) {
                        PillButton(label,color=ink.accent) { push(Profile(session.uid,tab)) }
                    }
                }
                FilterInput(keyword, "搜索" + group.title) { keyword = it }
                val rail = rememberLayerBackdrop()
                Box(Modifier.padding(vertical = 9.dp).fillMaxWidth()) {
                    Box(Modifier.matchParentSize().layerBackdrop(rail).background(ink.well, CircleShape))
                    Row(Modifier.padding(3.dp)) {
                        for (tab in Department.values()) {
                            val active = group == tab
                            Box(Modifier.weight(1f).then(if (active) Modifier.glass(22, source = rail, opacity = .84f) else Modifier.clip(CircleShape))
                                .clickable { group = tab }.height(36.dp), contentAlignment = Alignment.Center) {
                                Text(tab.title, color = if (active) ink.text else ink.muted, fontSize = 14.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                            }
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
                        val results = rememberLayerBackdrop()
                        Box(Modifier.weight(1f)) {
                            LazyVerticalGrid(GridCells.Adaptive(144.dp), Modifier.fillMaxSize().layerBackdrop(results).background(ink.paper), state = grid,
                                contentPadding = PaddingValues(top = 12.dp, bottom = 68.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(catalog.works.distinctBy { it.id }, key = { it.id }) { item ->
                                    Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { push(item) }) {
                                        Cover(item.cover, Modifier.fillMaxWidth().aspectRatio(1.12f), true)
                                        Text(item.title, Modifier.padding(top = 7.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                        Text(item.author, Modifier.clickable(enabled=item.authorId.isNotBlank()) { push(Profile(item.authorId)) }, fontSize = 12.sp, color = ink.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 5.dp)
                                .glass(24, source = results, opacity = .76f, blurDp = 10f).blockTouches(), verticalAlignment = Alignment.CenterVertically,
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
}

@Composable
private fun Detail(api: MarketApi, item: Work, group: Department, session: MarketSession?,
                   login: () -> Unit, expired: () -> Unit, author: (String) -> Unit, import: (Distribution, Int) -> Unit) {
    var info by remember { mutableStateOf<WorkInfo?>(null) }
    var error by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var retry by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf(emptyList<Distribution>()) }
    var missing by remember { mutableStateOf(emptyList<String>()) }
    var blocked by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var amounts by remember { mutableStateOf(emptyList<Int>()) }
    var coins by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val failed: (MarketError) -> Unit = {
        if (session != null && it.expired) expired() else error = it.notice
    }
    LaunchedEffect(retry) {
        error = ""
        info = request(failed) { api.detail(item.id, session) }
    }
    val data = info
    if (data == null) {
        if (error.isEmpty()) Loading() else Retry(error) { retry++ }
        return
    }
    fun act(action: Support, amount: Int = 0) {
        if (session == null || busy || action in data.completed) return
        busy = true
        error = ""
        scope.launch {
            if (action == Support.POINT && amount == 0) {
                amounts = request(failed) { api.pointOptions(data, session) }.orEmpty()
            } else {
                val ok = request({
                    if (action == Support.POINT && !it.expired) {
                        error = "投币未确认，请先核对账号余额和记录，勿重复提交。" + it.notice.removeSuffix("后重试")
                    } else failed(it)
                }) { api.support(data, action, amount, session) }
                if (ok != null) {
                    info = data.copy(completed = data.completed + action)
                }
                // Re-read after an ambiguous network failure as well. Never replay a POST.
                if (ok != null || error.isNotBlank()) {
                    val current = request({ if (it.expired) expired() }) { api.detail(item.id, session) }
                    if (current != null) info = current.copy(completed = info?.completed.orEmpty() + current.completed)
                }
            }
            busy = false
        }
    }
    fun download() {
        if (session == null || busy) return
        val input = password
        if (data.locked && input.isBlank()) { error = "请输入配布密码"; return }
        busy = true
        error = ""
        scope.launch {
            val result = request({
                failed(it)
                missing = it.missing
                blocked = missing.isNotEmpty() || Support.values().any { action -> action.mentioned(it.notice) } ||
                    it.notice == "暂无可下载文件"
            }) { api.files(item.id, input, session) }
            if (result != null) {
                blocked = false
                missing = emptyList()
                if (result.size == 1) { import(result.single(),data.destination ?: group.slot); return@launch }
                files = result
            }
            busy = false
        }
    }
    if (amounts.isNotEmpty() && coins == 0) {
        LumiDialog(onDismissRequest = { amounts = emptyList() }, title = { Text("选择投币数量") },
            text = {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (amount in amounts) PillButton("$amount 枚 P 币", color = ink.accent) { coins = amount }
                }
            }, confirmButton = { TextButton({ amounts = emptyList() }) { Text("取消") } })
    }
    if (coins > 0) {
        LumiDialog(onDismissRequest = { amounts = emptyList(); coins = 0 }, title = { Text("确认投币") },
            text = { Text("为「" + data.work.title + "」投 " + coins + " 枚 P 币？确认后将从当前账号扣除。") },
            dismissButton = { TextButton(onClick = { amounts = emptyList(); coins = 0 }) { Text("取消") } },
            confirmButton = { TextButton(onClick = {
                val amount = coins
                coins = 0
                amounts = emptyList()
                act(Support.POINT, amount)
            }) { Text("确认投 $coins 枚") } })
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var rotate by remember(data.work.id) { mutableStateOf(false) }
        if (data.angles.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (rotate) "360° 角色预览" else "作品展示", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                PillButton(if (rotate) "收起预览" else "360° 预览") { rotate = !rotate }
            }
        }
        if (rotate && data.angles.isNotEmpty()) Turntable(data.angles)
        else if (data.pictures.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(data.pictures) { Cover(it, Modifier.fillParentMaxWidth(if (data.pictures.size > 1) .9f else 1f).height(268.dp), false) }
        }
        Text(data.work.title, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        if(data.authorId.isNotBlank()) Text(data.work.author+"   ›",Modifier.clickable { author(data.authorId) }.padding(vertical=5.dp),color=ink.accent,fontWeight=FontWeight.SemiBold)
        Text("${data.work.downloads} 次下载   ${data.work.date.take(10)}", color = ink.muted, fontSize = 13.sp)
        if (data.permissions.isNotEmpty()) Text(data.permissions, color = ink.accent, fontSize = 13.sp)
        if (data.requirements.isNotEmpty() && data.unavailable.isEmpty()) Text("配布条件  " + data.requirements, fontSize = 14.sp)
        when {
            data.unavailable.isNotEmpty() -> Text(data.unavailable, color = ink.muted)
            session == null -> SolidButton("登录后下载", onClick = login)
            files.isNotEmpty() -> {
                Text("选择下载文件 · " + group.title, fontWeight = FontWeight.Medium)
                files.forEach { file ->
                    Text(file.name, Modifier.fillMaxWidth().glass(16).clickable { import(file,data.destination ?: group.slot) }.padding(15.dp), color = ink.accent)
                }
            }
            else -> {
                if (data.locked) FilterInput(password, "配布密码", secret = true) { password = it }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (data.downloadable) SolidButton(if (blocked) "重新下载" else "加入下载", onClick = ::download)
                else {
                    Text("当前账号暂时无法下载此作品", color = ink.muted)
                    PillButton("重新检查") { retry++ }
                }
                val actions = Support.values().filter { action ->
                    action in data.required || missing.any(action::mentioned) || action.mentioned(error)
                }
                if (blocked || !data.downloadable) {
                    if (error.isNotEmpty()) Text(error, color = ink.danger)
                    if (missing.isNotEmpty() && error.isBlank()) Text("上次下载提示", color = ink.muted, fontSize = 13.sp)
                    for (message in missing) Text("•  $message", fontSize = 14.sp)
                    if (actions.isNotEmpty()) Column(Modifier.fillMaxWidth().glass(19).padding(horizontal = 14.dp)) {
                        actions.forEachIndexed { index, action ->
                            if (index != 0) Hairline()
                            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                                val complete = action in data.completed
                                Text(when (action) {
                                    Support.FOLLOW -> data.work.author
                                    Support.LIKE -> "作品点赞"
                                    Support.COLLECT -> "作品收藏"
                                    Support.POINT -> "作品投币"
                                }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                                if (complete) Text("已" + action.label.removeSuffix("作者"), color = ink.muted, fontSize = 13.sp)
                                else PillButton(action.label, enabled = !busy, color = ink.accent) { act(action) }
                            }
                        }
                    }
                } else if (error.isNotEmpty()) Text(error, color = ink.danger)
            }
        }
        if (session != null && !blocked && data.downloadable) {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                for (action in listOf(Support.LIKE,Support.COLLECT)) {
                    if (action in data.completed) Text("已"+action.label,color=ink.muted)
                    else PillButton(action.label,enabled=!busy,color=ink.accent) { act(action) }
                }
            }
            if (error.isNotEmpty() && files.isNotEmpty()) Text(error,color=ink.danger)
        }
        Text("下载即表示同意作者的使用条款。支持 ZIP 和单模型文件。", color = ink.muted, fontSize = 13.sp)
        Hairline()
        if (data.description.isNotBlank()) Text(data.description, fontSize = 14.sp, lineHeight = 22.sp)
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
internal fun Retry(message: String, label: String = "重试", retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = ink.muted, modifier = Modifier.padding(12.dp))
        SolidButton(label, onClick = retry)
    }
}

@Composable
internal fun Loading() {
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
private fun Login(api: MarketApi, vault: MarketVault, done: (MarketAccount, String) -> Unit) {
    var pageError by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf("www.aplaybox.com") }
    var page by remember { mutableStateOf<WebView?>(null) }
    var attempts by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    // The site can complete login without a page navigation. Keep WebView alive
    // until verification succeeds, including after a timeout or a partial cookie pair.
    LaunchedEffect(attempts) {
        var last: MarketSession? = null
        var manual = attempts > 0
        if (manual && MarketSession.read() == null) {
            // Re-enter the official login route so the site can restore its own
            // session and reissue domain cookies. Do not inspect form fields or JS storage.
            if (host == "www.aplaybox.com" && page?.url?.let { Uri.parse(it).path } == "/") {
                page?.loadUrl(MarketDownload.HOME + "login")
            }
            checking = true
            hint = "正在同步网页登录状态…"
            withTimeoutOrNull(5000) { while (MarketSession.read() == null) delay(200) }
            checking = false
            if (MarketSession.read() == null) hint = "还未收到官网凭证。请完成登录再点保存。"
        }
        while (true) {
            val candidate = MarketSession.read()
            if (candidate != null && !candidate.sameAs(last)) {
                last = candidate
                checking = true
                hint = "正在验证账号…"
                val verified = request({
                    hint = if (it.expired) "官网未接受当前凭证，请重新登录" else "验证未完成，请点保存重试"
                }) { api.verify(candidate) }
                if (verified != null && candidate.sameAs(MarketSession.read())) {
                    val persist = manual
                    val message = withContext(Dispatchers.IO) {
                        CookieManager.getInstance().flush()
                        if (persist) {
                            if (runCatching { vault.save(verified) }.isSuccess) "已在本机加密保存登录凭证"
                            else "登录成功，加密保存失败。可点顶部保存按钮重试"
                        } else {
                            if (!candidate.sameAs(vault.load())) vault.clear()
                            "已登录 · " + verified.nickname
                        }
                    }
                    done(verified, message)
                    break
                }
                checking = false
                manual = false
            } else if (candidate == null) last = null
            delay(500)
        }
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(host, color = ink.muted, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1)
        PillButton(if (checking) "正在验证…" else "保存登录凭证", color = ink.accent, enabled = !checking) { attempts++ }
    }
    if (hint.isNotEmpty()) Text(hint, Modifier.padding(bottom = 8.dp), fontSize = 13.sp, color = ink.muted)
    if (pageError) {
        Retry("无法打开模之屋登录页，请检查网络") { pageError = false }
        return
    }
    AndroidView(factory = { context ->
        WebView(context).apply {
            page = this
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
    }, modifier = Modifier.fillMaxSize(), onRelease = { page = null; it.stopLoading(); it.destroy() })
}
