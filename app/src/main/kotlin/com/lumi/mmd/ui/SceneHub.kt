package com.lumi.mmd.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumi.mmd.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal data class Tool(val name: String, val icon: ImageVector, val run: () -> Unit)

@Composable
internal fun SceneHub(
    controller: SceneController, state: UiState, enter: () -> Unit, pick: () -> Unit,
    open: (String) -> Unit, back: () -> Unit
) {
    val prefs by controller.prefs.collectAsState()
    val haptics = LocalHapticFeedback.current
    val active = state.models.firstOrNull { it.id == state.selectedModel } ?: state.models.firstOrNull()
    val occupied = active != null || state.play.lanes.any { it.clips.isNotEmpty() } || state.play.scripts.isNotEmpty() ||
        state.audioName.isNotBlank() || state.hasCameraMotion
    var expanded by rememberSaveable { mutableStateOf(true) }
    var search by remember { mutableStateOf(false) }
    val sources = listOf(
        Tool("角色", LumiIcons.Person) { open("cast") },
        Tool("动作", LumiIcons.Tracks) { open("clips") },
        Tool("音乐", LumiIcons.Music) { open("pick" + Slot.MUSIC) }
    )
    val scene = listOf(
        Tool("镜头", LumiIcons.Camera) { enter(); controller.setMode(Modes.CAMERA) },
        Tool("舞台与背景", LumiIcons.Layers) { open("stage") },
        Tool("灯光与画面", LumiIcons.Sun) { open("look") },
        Tool("脚本与特效", LumiIcons.Code) { open("script") },
        Tool("物理", LumiIcons.Wind) { open("physics") },
        Tool("建模", LumiIcons.Cube) { open("create") }
    )
    val files = listOf(
        Tool("导入", LumiIcons.Plus, pick),
        Tool("市场", LumiIcons.Globe) { open("market") },
        Tool("资源库", LumiIcons.Folder) { open("library") },
        Tool("AI 助手", LumiIcons.Robot) { open("assistant") },
        Tool("新手教程", LumiIcons.Help) { controller.showTutorial(true) }
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val narrow = maxWidth < 368.dp
        val compact = wide && maxHeight < 668.dp
        val rail = if (compact) 202.dp else if (wide) 188.dp else if (narrow) 138.dp else 154.dp
        if (active == null) EmptyStage(if (expanded) rail else 0.dp)
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
            val toolbar = Modifier.align(Alignment.TopEnd)
            Row(toolbar.glass(25).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                val button = if (narrow && !wide) 35.dp else 42.dp
                BareIcon(LumiIcons.Search, "搜索工具和模型", size = button) { search = true }
                BareIcon(if (prefs.darkUi) LumiIcons.Sun else LumiIcons.Moon,
                    if (prefs.darkUi) "浅色主题" else "深色主题", size = button) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    controller.updatePrefs(prefs.copy(darkUi = !prefs.darkUi))
                }
                BareIcon(LumiIcons.Settings, "设置", size = button) { open("settings") }
                BareIcon(LumiIcons.Export, "导出", tint = ink.accent, size = button) { open("export") }
            }
            val top = if (!wide && this@BoxWithConstraints.maxWidth < 321.dp) 48.dp else 0.dp
            Column(Modifier.align(Alignment.TopStart).padding(top = top, bottom = if (wide) 0.dp else 64.dp)
                .animateContentSize(spring(dampingRatio = .84f, stiffness = 550f))
                .glass(if (expanded) 22 else 24).blockTouches()) {
                if (!expanded) BareIcon(LumiIcons.PanelLeft, "展开侧栏", size = 44.dp) { expanded = true }
                else {
                    Row(Modifier.width(rail).padding(start = 13.dp, top = 5.dp, bottom = 3.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Lumi MMD", fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.55).sp, maxLines = 1)
                            Text(active?.name ?: if (occupied) "动画工程" else "空白场景", color = ink.muted, fontSize = 11.sp,
                                maxLines = 1, lineHeight = 15.sp, overflow = TextOverflow.Ellipsis)
                        }
                        BareIcon(LumiIcons.ChevronLeft, "收起侧栏", iconSize = 16.dp) { expanded = false }
                    }
                    Column(Modifier.width(rail).verticalScroll(rememberScrollState()).padding(horizontal = 7.dp, vertical = 6.dp)) {
                        Hairline()
                        ToolLine(Tool("回到主页", LumiIcons.Home, back))
                        sources.forEachIndexed { index, tool ->
                            ToolLine(tool, plus = true, compact = compact)
                            when (index) {
                                0 -> state.models.forEach { model ->
                                    ToolLine(Tool(model.name, LumiIcons.Cube) {
                                        controller.selectModel(model.id)
                                        open("cast/m" + model.id)
                                    }, sub = true)
                                }
                                1 -> active?.motionFile?.takeIf { it.isNotBlank() }?.let {
                                    ToolLine(tool.copy(name = File(it).name), sub = true)
                                }
                                2 -> if (state.audioName.isNotBlank()) ToolLine(tool.copy(name = state.audioName), sub = true)
                            }
                        }
                        if (compact) {
                            Shortcuts(scene, listOf("镜头", "舞台", "灯光", "脚本", "物理", "建模"))
                            Shortcuts(files, files.map { it.name })
                        } else {
                            GroupLabel("场景")
                            scene.forEach { ToolLine(it) }
                            GroupLabel("资源")
                            files.forEach { ToolLine(it) }
                        }
                    }
                }
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(start = if (wide && expanded) rail + 12.dp else 0.dp)
                .fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.glass().clickable(onClick = enter).padding(start = 17.dp, end = 12.dp).height(44.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (occupied) "继续编辑" else "进入编辑器", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Icon(LumiIcons.ChevronRight, null, Modifier.padding(start = 6.dp).size(16.dp))
                }
                Row(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 510.dp).fillMaxWidth().glass(26)
                    .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    val play by controller.playback.collectAsState()
                    BareIcon(if (play.playing) LumiIcons.Pause else LumiIcons.Play, if (play.playing) "暂停" else "播放",
                        size = 44.dp, iconSize = 20.dp, enabled = occupied) { controller.togglePlay() }
                    Text(formatTime(play.frame), fontSize = 12.sp, fontFamily = Mono)
                    Scrubber(controller, play, Modifier.weight(1f).padding(horizontal = 8.dp))
                    Text(formatTime(play.maxFrame.toFloat()), fontSize = 12.sp, color = ink.muted, fontFamily = Mono)
                    BareIcon(LumiIcons.Loop, "循环播放", tint = if (state.loop) ink.accent else ink.muted) { controller.setLoop(!state.loop) }
                    BareIcon(LumiIcons.Timeline, "打开轨道") { enter(); controller.setMode(Modes.CLIPS) }
                }
            }
        }
        if (search) ToolSearch(controller, sources + scene + files + listOf(
            Tool("设置", LumiIcons.Settings) { open("settings") }, Tool("导出", LumiIcons.Export) { open("export") }
        ), enter) { search = false }
    }
}

@Composable
private fun GroupLabel(label: String) {
    Text(label, Modifier.padding(start = 7.dp, top = 10.dp, bottom = 3.dp), fontSize = 11.sp, lineHeight = 16.sp,
        letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium, color = ink.muted)
}

@Composable
private fun Shortcuts(tools: List<Tool>, labels: List<String>) {
    Hairline(Modifier.padding(vertical = 4.dp))
    for (i in tools.indices step 2) Row {
        for (index in i..i+1) Box(Modifier.weight(1f)) {
            if (index in tools.indices) ToolLine(tools[index].copy(name = labels[index]), compact = true)
        }
    }
}

@Composable
private fun ToolLine(tool: Tool, plus: Boolean = false, sub: Boolean = false, compact: Boolean = false) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = tool.run)
        .height(if (sub) 33.dp else if (compact) 36.dp else 40.dp).padding(start = if (sub) 16.dp else 7.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(tool.icon, null, Modifier.size(if (sub) 13.dp else 17.dp), tint = ink.muted)
        Text(tool.name, Modifier.weight(1f).padding(start = if (compact) 5.dp else 9.dp), fontSize = if (sub || compact) 12.sp else 13.sp,
            fontWeight = if (plus) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (plus) Icon(LumiIcons.Plus, null, Modifier.size(16.dp), tint = ink.muted)
    }
}

@Composable
internal fun ToolSearch(controller: SceneController, tools: List<Tool>, enter: () -> Unit, close: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val revision by controller.libraryVersion.collectAsState()
    val recent by produceState(emptyList<LibraryItem>(), revision) {
        value = withContext(Dispatchers.IO) {
            controller.library.scan().filter { it.type == LibraryItem.TYPE_MMD_MODEL || it.type == LibraryItem.TYPE_OTHER_MODEL }
                .map { it to File(it.path).lastModified() }.sortedByDescending { it.second }.map { it.first }
        }
    }
    BackHandler(onBack = close)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.24f)).clickable(onClick = close)
        .windowInsetsPadding(WindowInsets.safeDrawing).imePadding().padding(14.dp)) {
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 470.dp).fillMaxWidth().glass(25, true)
            .blockTouches().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { FilterInput(query, "搜索工具和模型") { query = it } }
                BareIcon(LumiIcons.Close, "关闭搜索", onClick = close)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val models = recent.filter { it.name.contains(query, true) }.take(8)
                if (models.isNotEmpty()) GroupLabel("最近导入")
                for (item in models) ToolLine(Tool(item.name, LumiIcons.Mesh) {
                    close(); enter(); controller.useLibraryFile(item.path, item.type)
                })
                val matches = tools.filter { it.name.contains(query, true) }
                if (matches.isNotEmpty()) GroupLabel("工具")
                for (tool in matches) ToolLine(tool.copy(run = { close(); tool.run() }))
                if (matches.isEmpty() && models.isEmpty()) GroupLabel("未找到匹配项")
            }
        }
    }
}
