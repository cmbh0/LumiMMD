package com.lumi.mmd.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumi.mmd.BuildConfig
import com.lumi.mmd.R
import com.lumi.mmd.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val Blue = Color(0xFF689AFF)
private val Active = Color(0xFF008AFF)
private val GroupShape = RoundedCornerShape(30.dp)
private val card: Color @Composable get() = if (ink.light) Color.White else Color(0xFF202024)
private val backdrop: Color @Composable get() = if (ink.light) Color(0xFFF3F3F4) else Color(0xFF0C0C0E)
private val nav = listOf("主页" to LumiIcons.TabHome, "资料库" to LumiIcons.TabLibrary, "我的" to LumiIcons.TabProfile)
private val filters = listOf("入口" to LumiIcons.Archive, "通知箱" to LumiIcons.Announce, "常用" to LumiIcons.Star, "创作" to LumiIcons.Person)

@Composable
internal fun StudioHome(controller: SceneController, state: UiState, nickname: String?,
                        studio: Boolean, changeStudio: (Boolean) -> Unit, enter: () -> Unit,
                        pick: () -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    val prefs by controller.prefs.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var search by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    val settings = remember { context.getSharedPreferences("home", Context.MODE_PRIVATE) }
    var stars by remember { mutableStateOf(settings.getStringSet("favorites", setOf("建模", "导入文件")).orEmpty().toSet()) }
    val library = Tool("模型和动作", LumiIcons.Archive) { open("library") }
    val add = Tool("导入文件", LumiIcons.Plus, pick)
    val tools = listOf(
        Tool("场景工作台", LumiIcons.PanelLeft) { changeStudio(true) },
        Tool("建模", LumiIcons.Cube) { open("create") }, add,
        Tool("新手教程", LumiIcons.Help) { controller.showTutorial(true) },
        Tool("角色", LumiIcons.Person) { open("cast") },
        Tool("动作与音乐", LumiIcons.Music) { open("clips") },
        Tool("脚本与特效", LumiIcons.Code) { open("script") },
        Tool("镜头", LumiIcons.Camera) { enter(); controller.setMode(Modes.CAMERA) },
        Tool("舞台与背景", LumiIcons.Layers) { open("stage") },
        Tool("灯光与画面", LumiIcons.Sun) { open("look") },
        Tool("物理", LumiIcons.Wind) { open("physics") },
        Tool("导出作品", LumiIcons.Export) { open("export") },
        Tool("AI 助手", LumiIcons.Robot) { open("assistant") },
        Tool("AI 操作", LumiIcons.Robot) { open("mcp") }
    )
    val occupied = state.models.isNotEmpty() || state.play.lanes.any { it.clips.isNotEmpty() } ||
        state.play.scripts.isNotEmpty() || state.audioName.isNotBlank() || state.hasCameraMotion
    val editor = if (occupied) "继续编辑" else "进入编辑器"
    BackHandler(studio || tab != 0 || section != 0) {
        when { studio -> changeStudio(false); tab != 0 -> tab = 0; else -> section = 0 }
    }
    if (studio) {
        SceneHub(controller, state, enter, pick, open) { changeStudio(false) }
        return
    }
    fun website(path: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/cmbh0/LumiMMD/$path")))
        } catch (_: Exception) { controller.toast("未找到浏览器") }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(backdrop).blockTouches()
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth > maxHeight && maxWidth > 620.dp
        val padding = if (maxWidth < 370.dp) 17.dp else 21.dp
        val body = Modifier.align(Alignment.TopCenter).widthIn(max = if (wide) 900.dp else 590.dp).fillMaxSize()
        val page = rememberLayerBackdrop()
        val surface = rememberLayerBackdrop()
        Box(body.layerBackdrop(surface).background(backdrop))
        CompositionLocalProvider(LocalGlass provides surface) {
            key(tab, section) {
                // Capture inside the scroll clip so the lens can see the next rows, while focus
                // and scroll-to-item requests keep each tappable row above the navigation bar.
                Column(body.padding(bottom = if (wide) 75.dp else 82.dp)
                    .verticalScroll(rememberScrollState()).layerBackdrop(page).graphicsLayer {}
                    .background(backdrop).padding(horizontal = padding)
                    .padding(top = if (wide) 10.dp else 28.dp, bottom = 18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (tab == 2) BareIcon(LumiIcons.Paperclip, "导入附件", Modifier.glass(24), size = 44.dp, iconSize = 22.dp, onClick = pick)
                        else BareIcon(LumiIcons.Search, "搜索工具和模型", Modifier.glass(24), size = 44.dp, iconSize = 21.dp) { search = true }
                        if (wide) {
                            Text(nav[tab].first, Modifier.padding(horizontal = 16.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            if (tab == 0) Box(Modifier.weight(1f).padding(end = 16.dp)) { FilterStrip(section) { section = it } }
                            else Spacer(Modifier.weight(1f))
                        } else Spacer(Modifier.weight(1f))
                        when (tab) {
                            0 -> BareIcon(LumiIcons.Heart, "常用工具", Modifier.glass(24), size = 44.dp, iconSize = 24.dp,
                                tint = if (section == 2) Active else ink.text) { section = if (section == 2) 0 else 2 }
                            1 -> SolidButton("管理", Modifier.height(42.dp), fill = Blue, content = Color.White) { open("library") }
                            else -> BareIcon(if (prefs.darkUi) LumiIcons.Sun else LumiIcons.Moon, if (prefs.darkUi) "浅色主题" else "深色主题",
                                Modifier.glass(24), size = 44.dp, iconSize = 21.dp) { controller.updatePrefs(prefs.copy(darkUi = !prefs.darkUi)) }
                        }
                    }
                    if (!wide) Text(nav[tab].first, Modifier.padding(top = 12.dp), fontSize = 33.sp,
                        fontWeight = FontWeight.Bold, lineHeight = 41.sp, letterSpacing = (-.5).sp)
                    val subtitle = when (tab) {
                        1 -> "Lumi MMD"
                        2 -> "Component Settings"
                        else -> listOf("3 Categories", "3 Messages", "${stars.size} Favorites", "Studio Tools")[section]
                    }
                    if (!wide) Text(subtitle, Modifier.padding(top = 3.dp, bottom = 9.dp), color = ink.muted, fontSize = 15.sp)
                    when (tab) {
                        0 -> {
                            if (!wide) FilterStrip(section) { section = it }
                            Spacer(Modifier.height(if (wide) 9.dp else 21.dp))
                            when (section) {
                                0 -> {
                                    val online = @Composable {
                                        HomeCard("联网版", "在线浏览模型、配件与场景", R.drawable.cover_market,
                                            "模之屋", "国内版", "市场", wide) { open("market") }
                                    }
                                    val local = @Composable {
                                        HomeCard("本地版本", "本地离线使用，无需联网", R.drawable.cover_local,
                                            state.models.firstOrNull()?.name ?: "Lumi MMD", BuildConfig.VERSION_NAME, editor, wide, enter)
                                    }
                                    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                        Column(Modifier.weight(1f)) { online() }
                                        Column(Modifier.weight(1f)) { local() }
                                    } else { online(); Spacer(Modifier.height(16.dp)); local() }
                                    Spacer(Modifier.height(16.dp))
                                    HomeHeading("创作工具", "打开工作台，或从零开始建模")
                                    Group(tools.take(4) + tools.first { it.name == "AI 助手" })
                                }
                                1 -> News()
                                else -> {
                                    val rows = if (section == 2) tools.filter { it.name in stars } else tools
                                    if (section == 2 && rows.isEmpty()) {
                                        Text("在「创作」中点星标，把常用工具放到这里。", color = ink.muted)
                                        TextButton({ section = 3 }) { Text("选择工具") }
                                    } else Group(rows, stars) { name ->
                                        stars = if (name in stars) stars - name else stars + name
                                        settings.edit().putStringSet("favorites", stars).apply()
                                    }
                                }
                            }
                        }
                        1 -> LibraryHome(controller, library, add, open)
                        2 -> {
                            Row(Modifier.fillMaxWidth().clip(GroupShape).background(card).clickable { open("market") }
                                .padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(62)
                                Column(Modifier.padding(start = 14.dp)) {
                                    Text(nickname ?: "Lumi MMD", fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (nickname == null) "模之屋账号与登录凭证" else "模之屋国内版 · 账号管理",
                                        Modifier.padding(top = 5.dp), color = ink.muted, fontSize = 13.sp)
                                }
                            }
                            ShelfLabel("程序设置")
                            Group(listOf(
                                Tool("下载中心", LumiIcons.Archive) { open("downloads") },
                                Tool("系统信息", LumiIcons.Info) { dialog = "系统信息" },
                                Tool("辅助设置", LumiIcons.Settings) { open("settings") },
                                Tool("作品导出", LumiIcons.Export) { open("export") },
                                Tool("应用更新", LumiIcons.Reset) { website("releases/latest") },
                                Tool("关于与支持", LumiIcons.Help) { dialog = "关于与支持" }
                            ))
                            ShelfLabel("主题设置")
                            Group(listOf(Tool("外观", LumiIcons.Palette) { dialog = "外观" }))
                        }
                    }
                }
            }
        }
        BottomTabs(tab, page, Modifier.align(Alignment.BottomCenter).padding(horizontal = padding, vertical = if (wide) 7.dp else 12.dp)) {
            if (it == 0 && tab == 0) section = 0
            tab = it
        }
    }
    if (dialog.isNotEmpty()) {
        BackHandler { dialog = "" }
        Column(Modifier.fillMaxSize().blockTouches().background(backdrop).windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
            BareIcon(LumiIcons.ChevronLeft,"返回我的") { dialog = "" }
            Text(dialog,fontSize=30.sp,fontWeight=FontWeight.Bold)
            when (dialog) {
                "外观" -> Column {
                    SwitchRow("深色界面", prefs.darkUi) { controller.updatePrefs(prefs.copy(darkUi = it)) }
                    Text(when (glassMode(Build.VERSION.SDK_INT)) {
                        GlassMode.LENS -> "液态玻璃 · 实时折射与背景模糊"
                        GlassMode.BLUR -> "背景模糊 · 实时折射需要 Android 13"
                        GlassMode.SOLID -> "纯色控件 · 实时折射需要 Android 13"
                    }, color = ink.muted, fontSize = 13.sp)
                }
                "系统信息" -> Text("Lumi MMD  ${BuildConfig.VERSION_NAME}\nAndroid ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}\n${Build.MANUFACTURER}  ${Build.MODEL}")
                else -> Column {
                    Text("Lumi MMD  ${BuildConfig.VERSION_NAME}\n原生 MMD 编辑器 · OpenGL ES 3.0\nAndroidLiquidGlass · Backdrop 1.0.1\nKyant · Apache 2.0")
                    TextButton({ website("issues") }) { Text("反馈问题") }
                    TextButton({ controller.showTutorial(true); dialog = "" }) { Text("查看教程") }
                }
            }
        }
    }
    if (search) ToolSearch(controller, tools + library + listOf(
        Tool("模之屋市场", LumiIcons.Globe) { open("market") },
        Tool("设置", LumiIcons.Settings) { open("settings") }
    ), enter) { search = false }
}

@Composable
private fun Avatar(size: Int) {
    Image(painterResource(R.drawable.portrait), null, Modifier.size(size.dp).clip(RoundedCornerShape((size * .31f).dp)))
}

@Composable
private fun FilterStrip(index: Int, choose: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        filters.forEachIndexed { i, (title, icon) ->
            val active = i == index
            val width by animateFloatAsState(if (active) 1.56f else 1f, spring(stiffness = 500f), label = "栏目")
            val tint = if (active) Color.White else ink.muted
            Row(Modifier.weight(width).height(44.dp)
                .glass(22, tint = if (active) Blue else card, opacity = if (active) .96f else .52f,
                    blurDp = 3f, elevation = active)
                .clickable(role = Role.Tab) { choose(i) }
                .semantics { selected = active }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, if (active) null else title, Modifier.size(21.dp), tint = tint)
                if (active) Text(title, Modifier.padding(start = 6.dp), color = tint, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BottomTabs(current: Int, page: Backdrop, modifier: Modifier, select: (Int) -> Unit) {
    BoxWithConstraints(modifier.widthIn(max = 535.dp).fillMaxWidth().height(63.dp)
        .glass(32, source = page, tint = card, opacity = .63f, blurDp = 9f).padding(4.dp)) {
        val progress by animateFloatAsState(current.toFloat(), spring(dampingRatio = .76f, stiffness = 530f), label = "页签")
        val width = maxWidth / 3
        val movement = kotlin.math.abs(progress - current).coerceAtMost(1f)
        Box(Modifier.offset(x = width * progress).width(width).fillMaxHeight()
            .glass(28, source = page, tint = if (ink.light) Color(0xFFE1E4EA) else Color(0xFF3E424C),
                opacity = .72f - movement * .32f, blurDp = 6f, elevation = false, strength = .65f + movement))
        Row {
            nav.forEachIndexed { index, (title, symbol) ->
                val tint = if (current == index) Active else ink.text
                Column(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(role = Role.Tab) { select(index) }
                    .semantics { selected = current == index }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(symbol, null, Modifier.size(21.dp), tint = tint)
                    Text(title, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun HomeHeading(title: String, description: String) {
    Text(title, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium)
    Text(description, Modifier.padding(top = 3.dp, bottom = 11.dp), fontSize = 15.sp, color = ink.muted)
}

@Composable
private fun HomeCard(title: String, description: String, cover: Int, name: String, version: String,
                     action: String, wide: Boolean, onClick: () -> Unit) {
    if (wide) Text(title, Modifier.padding(bottom = 6.dp), fontSize = 19.sp, fontWeight = FontWeight.Medium)
    else HomeHeading(title, description)
    val painter = painterResource(cover)
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(if (wide) 2.05f else 1.8f).clip(RoundedCornerShape(23.dp))
        .background(card).clickable(onClick = onClick)) {
        val artwork = rememberLayerBackdrop()
        val h = maxHeight
        val foot = (h * .31f).coerceIn(58.dp, 75.dp)
        Image(painter, null, Modifier.fillMaxSize().layerBackdrop(artwork),
            contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(foot)
            .glass(22, source = artwork, tint = card, opacity = .54f, blurDp = 8f)
            .padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(43)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(version, fontSize = 13.sp, color = ink.muted, lineHeight = 18.sp)
            }
            Text(action, Modifier.clip(CircleShape).background(card).padding(horizontal = 14.dp, vertical = 9.dp),
                fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun ShelfLabel(name: String) {
    Text(name, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 7.dp), color = ink.muted,
        fontSize = 15.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun Group(rows: List<Tool>, favorites: Set<String>? = null, toggle: (String) -> Unit = {}) {
    Column(Modifier.fillMaxWidth().clip(GroupShape).background(card)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) Hairline(Modifier.padding(start = 52.dp, end = 16.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 55.dp).clickable(onClick = row.run)
                .padding(start = 18.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(row.icon, null, Modifier.size(21.dp), tint = ink.muted)
                Text(row.name, Modifier.weight(1f).padding(horizontal = 13.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                if (favorites != null) BareIcon(LumiIcons.Star, if (row.name in favorites) "移除常用" else "设为常用",
                    tint = if (row.name in favorites) Active else ink.faint) { toggle(row.name) }
                else Icon(LumiIcons.ChevronRight, null, Modifier.padding(end = 5.dp).size(17.dp), tint = ink.muted)
            }
        }
    }
}

@Composable
private fun News() {
    val articles = listOf(
        Triple("登录与凭证", "手动保存模之屋登录态", "在官网完成登录后，点「保存登录凭证」。如果已自动回到市场，可以点昵称旁的「保存凭证」。退出登录会清除本机记录。"),
        Triple("模型市场", "下载与配布条件", "在下载中心暂停、续传或导入文件。若作者要求关注、点赞、收藏或投币，详情页会显示操作按钮。投币前请核对金额。"),
        Triple("工作台", "新的创作入口", "从「本地版本」打开编辑器。点「创作」查看全部工具，点星标即可加入常用。原场景侧栏保留在「场景工作台」中。")
    )
    var expanded by rememberSaveable { mutableIntStateOf(0) }
    for ((i, article) in articles.withIndex()) {
        val active = i == expanded
        Column(Modifier.fillMaxWidth().padding(bottom = 9.dp).clip(RoundedCornerShape(18.dp))
            .background(if (active) Color(0xFF2C61BC) else Color.Transparent)
            .clickable { expanded = if (active) -1 else i }.padding(15.dp)) {
            val color = if (active) Color.White else ink.text
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(article.first, Modifier.weight(1f), color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("v" + BuildConfig.VERSION_NAME, color = color.copy(.8f), fontSize = 14.sp)
            }
            Text(article.second, Modifier.padding(vertical = 6.dp), color = color, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            Text(article.third, color = color.copy(.83f), fontSize = 14.sp, lineHeight = 21.sp,
                maxLines = if (active) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LibraryHome(controller: SceneController, library: Tool, add: Tool, open: (String) -> Unit) {
    val version by controller.libraryVersion.collectAsState()
    val bytes by produceState<Long?>(null, version) { value = withContext(Dispatchers.IO) { controller.library.totalBytes() } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var copying by remember { mutableStateOf(false) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            copying = true
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val root = controller.library.root.canonicalFile
                    ZipOutputStream(requireNotNull(context.contentResolver.openOutputStream(uri)).buffered()).use { zip ->
                        for (file in root.walkTopDown().filter { it.isFile && it.canonicalFile.startsWith(root) }) {
                            zip.putNextEntry(ZipEntry(file.relativeTo(root).invariantSeparatorsPath))
                            file.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }.isSuccess
            }
            copying = false
            controller.toast(if (ok) "已导出资源库 ZIP" else "备份失败，请检查存储空间")
        }
    }
    Group(listOf(Tool("辅助设置", LumiIcons.Settings) { open("settings") }, library))
    ShelfLabel("辅助资源")
    Group(listOf(
        Tool("脚本与特效", LumiIcons.Code) { open("script") },
        Tool("存储管理" + (bytes?.let { "   " + formatSize(it) } ?: ""), LumiIcons.Folder) { open("library") },
        add,
        Tool(if (copying) "正在备份资源库…" else "备份资源库", LumiIcons.Save) {
            if (!copying) {
                if (bytes == 0L) controller.toast("资源库为空")
                else try { backup.launch("LumiMMD-library.zip") } catch (_: Exception) { controller.toast("无法打开系统文件选择器") }
            }
        }
    ))
    ShelfLabel("其他")
    Group(listOf(Tool("下载中心", LumiIcons.Archive) { open("downloads") }, Tool("模型市场", LumiIcons.Globe) { open("market") }))
}
