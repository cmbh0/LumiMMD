package com.lumi.mmd.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumi.mmd.core.LibraryItem
import com.lumi.mmd.core.SceneController
import com.lumi.mmd.core.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.*

private val Mint = Color(0xFF83F2D7)
private val Sky = Color(0xFF92CDFF)
private val Iris = Color(0xFFC6A9FF)
private val Secondary = Color(0xFFABB4C8)

/** Native launch surface. It leaves the GL view attached so restoration can finish. */
@Composable
internal fun StudioHome(
    controller: SceneController, state: UiState, enter: () -> Unit, pick: () -> Unit,
    open: (String) -> Unit,
) {
    val revision by controller.libraryVersion.collectAsState()
    val recent by produceState(emptyList<LibraryItem>(), revision) {
        value = withContext(Dispatchers.IO) {
            controller.library.scan().asSequence()
                .filter { it.type == LibraryItem.TYPE_MMD_MODEL || it.type == LibraryItem.TYPE_OTHER_MODEL }
                .map { it to File(it.path).lastModified() }.sortedByDescending { it.second }
                .take(3).map { it.first }.toList()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF080B14)).blockTouches()) {
        Canvas(Modifier.fillMaxSize()) {
            fun light(x: Float, y: Float, tint: Color, radius: Float) {
                val origin = Offset(size.width*x, size.height*y)
                drawRect(Brush.radialGradient(listOf(tint, Color.Transparent), origin, size.maxDimension*radius))
            }
            light(.05f, .10f, Color(0x66284897), .61f)
            light(.96f, .27f, Color(0x50257776), .48f)
            light(.84f, .85f, Color(0x463C216C), .57f)
        }
        val split = maxWidth >= 660.dp && maxWidth > maxHeight
        val main = @Composable {
            SceneCard(state, enter)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Shortcut("导入", LumiIcons.Plus, Mint, pick)
                Shortcut("建模", LumiIcons.Cube, Sky) { open("create") }
                Shortcut("市场", LumiIcons.Globe, Iris) { open("market") }
                Shortcut("脚本", LumiIcons.Code, Color(0xFFFFC998)) { open("script") }
            }
        }
        val resources = @Composable {
            Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("最近导入", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Row(Modifier.clickable { open("library") }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("资源库", color = Mint, fontSize = 14.sp)
                    Icon(LumiIcons.ChevronRight, null, Modifier.size(15.dp), tint = Mint)
                }
            }
            Column(Modifier.fillMaxWidth().frost(22).padding(horizontal = 15.dp, vertical = 4.dp)) {
                if (recent.isEmpty()) {
                    HomeRow(LumiIcons.Folder, Sky, "从设备添加模型", "支持 PMX、PMD、GLB 和 ZIP", pick)
                }
                recent.forEachIndexed { i, item ->
                    if (i > 0) Hairline(Modifier.padding(start = 52.dp))
                    HomeRow(LumiIcons.Mesh, listOf(Sky, Iris, Mint)[i], item.name,
                        item.name.substringAfterLast('.').uppercase() + "  ·  " + item.pack) {
                        enter()
                        controller.useLibraryFile(item.path, item.type)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth().frost(22).padding(horizontal = 15.dp, vertical = 4.dp)) {
                HomeRow(LumiIcons.Help, Iris, "新手教程", "镜头、骨骼与关键帧") { controller.showTutorial(true) }
            }
        }
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 1050.dp)
            .fillMaxSize().align(Alignment.TopCenter).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = if (split) 10.dp else 22.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Lumi", fontSize = 33.sp, letterSpacing = (-1.4).sp, fontWeight = FontWeight.Bold)
                Text(" MMD", fontSize = 33.sp, letterSpacing = (-1.4).sp, fontWeight = FontWeight.Light, color = Mint)
                Spacer(Modifier.weight(1f))
                BareIcon(LumiIcons.Settings, "设置", Modifier.frost(24), size = 44.dp, iconSize = 21.dp) { open("settings") }
            }
            Spacer(Modifier.height(if (split) 12.dp else 26.dp))
            if (split) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1.1f)) { main() }
                Column(Modifier.weight(1f)) { resources() }
            } else {
                main()
                Spacer(Modifier.height(20.dp))
                resources()
            }
        }
    }
}

@Composable
private fun SceneCard(state: UiState, enter: () -> Unit) {
    val current = state.models.firstOrNull { it.id == state.selectedModel } ?: state.models.firstOrNull()
    val occupied = current != null || state.play.lanes.any { it.clips.isNotEmpty() } || state.play.scripts.isNotEmpty()
    Box(Modifier.fillMaxWidth().heightIn(min = 188.dp).frost(29)
        .background(Brush.linearGradient(listOf(Color(0x332E79D9), Color(0x202BC8D6), Color(0x445B3CB4))))
        .clickable(onClick = enter)) {
        Knot(Modifier.align(Alignment.CenterEnd).fillMaxWidth(.5f).height(178.dp))
        Column(Modifier.fillMaxWidth(.63f).padding(start = 21.dp, top = 24.dp, bottom = 22.dp)) {
            Text(if (occupied) "当前场景" else "工作台", color = Mint, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(7.dp))
            Text(current?.name ?: if (occupied) "动画工程" else "空白场景", fontSize = 25.sp, maxLines = 1,
                fontWeight = FontWeight.SemiBold, overflow = TextOverflow.Ellipsis)
            Text(if (occupied) "${state.models.size} 个模型  ·  ${state.play.scripts.size} 个脚本" else "从模型或动作开始",
                fontSize = 12.sp, color = Color(0xFFCED9EB))
            Spacer(Modifier.height(26.dp))
            Row(Modifier.clip(CircleShape).background(Color(0xFFF0FAFF)).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (occupied) "继续编辑" else "进入编辑器", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color(0xFF14243C))
                Icon(LumiIcons.ChevronRight, null, Modifier.padding(start = 6.dp).size(15.dp), tint = Color(0xFF14243C))
            }
        }
    }
}

@Composable
private fun Shortcut(title: String, icon: ImageVector, color: Color, click: () -> Unit) {
    Column(Modifier.width(62.dp).clip(RoundedCornerShape(18.dp)).clickable(onClick = click).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).frost(18).background(color.copy(.09f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(25.dp), tint = color)
        }
        Text(title, Modifier.padding(top = 7.dp), fontSize = 13.sp)
    }
}

@Composable
private fun HomeRow(icon: ImageVector, color: Color, label: String, subtitle: String, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(39.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(.13f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = color)
        }
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 12.sp, color = Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(LumiIcons.ChevronRight, null, Modifier.size(16.dp), tint = Secondary)
    }
}

private fun Modifier.frost(radius: Int): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    return clip(shape).background(Brush.linearGradient(listOf(Color(0x25FFFFFF), Color(0x09FFFFFF), Color(0x13FFFFFF))))
        .border(.8.dp, Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x0AFFFFFF), Color(0x32BDDEFF))), shape)
}

// Project a trefoil tube into a stack of translucent rings, sorted back to front.
@Composable
private fun Knot(modifier: Modifier) {
    val samples = remember {
        List(300) { i ->
            val t = 2 * PI * i / 300
            val r = 2 + cos(3*t)
            val x = r * cos(2*t + .34)
            val y = r * sin(2*t + .34)
            val z = sin(3*t)
            val tint = lerp(Iris, Mint, (.5 + .5*cos(2*t)).toFloat())
            Triple(Offset(x.toFloat(), y.toFloat()), z.toFloat(), tint)
        }.sortedBy { it.second }
    }
    Canvas(modifier) {
        val scale = size.minDimension / 7.35f
        val origin = center - Offset(scale*.24f, 0f)
        for ((offset, z, tint) in samples) {
            val p = origin + offset*scale
            val radius = scale*(.74f + z*.08f)
            drawCircle(tint.copy(.049f), radius, p)
            drawCircle(tint.copy(.4f + z*.22f), radius, p, style = Stroke(.7.dp.toPx()))
        }
    }
}
