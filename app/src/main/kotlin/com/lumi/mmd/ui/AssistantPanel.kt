package com.lumi.mmd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumi.mmd.core.*
import com.lumi.mmd.engine.util.Json
import kotlinx.coroutines.*

private val argumentNames = mapOf(
    "preset" to "预设", "type" to "形状", "name" to "名称", "size" to "尺寸", "position" to "位置",
    "view" to "方向", "fit" to "自动取景", "rotation" to "旋转", "distance" to "距离", "fov" to "视角",
    "frame" to "帧", "action" to "播放控制", "keys" to "关键帧", "model" to "模型", "target" to "目标",
    "morph" to "表情", "bone" to "骨骼", "weight" to "权重", "pos" to "位移", "rot" to "旋转",
    "bloom" to "泛光", "exposure" to "曝光", "saturation" to "饱和度", "rim" to "边缘光", "radius" to "半径"
)

private fun describeArgs(args: Map<*,*>): String = args.entries.joinToString("  ·  ") { (k,v) ->
    val display = when {
        v is Boolean -> if (v) "开" else "关"
        v is List<*> && v.firstOrNull() is Map<*,*> -> v.joinToString("\n","\n") { describeArgs(it as Map<*,*>) }
        v is List<*> -> v.joinToString(if (k == "size") " × " else ", ") { Json.stringify(it) }
        k == "view" && v == "three_quarter" -> "斜前方"
        k == "view" && v == "front" -> "正面"
        k == "type" && v == "box" -> "长方体"
        else -> Json.stringify(v)
    }
    "${argumentNames[k.toString()] ?: k} $display"
}

@Composable
internal fun AssistantPanel(controller: SceneController, state: UiState, mcp: () -> Unit) {
    val bot = controller.assistant
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    val lines = remember { mutableStateListOf<ChatLine>().also { it.addAll(bot.history) } }
    var draft by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf(bot.provider) }
    var configure by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var answering by remember { mutableStateOf<Job?>(null) }
    var pending by remember { mutableStateOf<Reply?>(null) }
    var selected by remember { mutableIntStateOf(-1) }
    var ids by remember { mutableStateOf(emptyList<Int>()) }

    fun clear() {
        lines.clear()
        bot.history.clear()
        pending = null
        draft = ""
    }
    fun append(user: Boolean, text: String) {
        lines.add(ChatLine(user,text))
        if (lines.size > 40) lines.removeAt(0)
        bot.history.clear()
        bot.history.addAll(lines)
    }
    fun send(text: String) {
        if (text.isBlank() || busy || pending != null) return
        focus.clearFocus()
        val service = provider
        selected = state.selectedModel
        ids = state.models.map { it.id }
        draft = ""
        append(true,text)
        val history = lines.toList()
        val include = share
        busy = true
        answering = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val reply = if (service == null) bot.checked(bot.local(text))
                    else withContext(Dispatchers.IO) { bot.online(service,history,include) }
                append(false,reply.message)
                if (reply.steps.isNotEmpty()) pending = reply
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                ensureActive()
                append(false,"无法获取有效方案，请检查服务配置与网络，或换一种说法。没有执行操作。")
                draft = text
            } finally {
                if (answering == coroutineContext.job) { busy = false; answering = null }
            }
        }
        answering?.start()
    }
    if (configure) {
        ProviderEditor(provider, { configure = false }) {
            clear()
            share = false
            bot.provider = it
            provider = it
            configure = false
        }
        return
    }
    LaunchedEffect(lines.size, pending, busy) {
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PillButton(provider?.model?.take(16) ?: "离线指令", enabled = !busy && pending == null) { configure = true }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = mcp, enabled = !busy && pending == null) { Text("MCP") }
            if (busy && answering != null) TextButton(onClick = {
                answering?.cancel()
                answering = null
                busy = false
                draft = lines.lastOrNull()?.message.orEmpty()
                append(false,"已停止等待，没有执行操作。")
            }) { Text("停止") }
            else TextButton(onClick = ::clear, enabled = !busy) { Text("清空") }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (lines.isEmpty()) {
                Text("想怎么改这个场景？", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
                Text(if (provider == null) "试试下方离线指令，或配置在线模型自由对话。所有编辑都会先让你检查。"
                    else "消息和最近对话将发送至 ${provider!!.url().host}。不会发送文件或截图。",
                    fontSize = 14.sp, color = ink.muted)
                if (provider == null) PillButton("连接在线模型", color = ink.accent) { configure = true }
            }
            for (line in lines) Text(line.message, Modifier.align(if (line.user) Alignment.End else Alignment.Start)
                .widthIn(max = 540.dp).background(if (line.user) ink.accent else ink.well, RoundedCornerShape(18.dp)).padding(14.dp),
                color = if (line.user) ink.onAccent else ink.text, fontSize = 15.sp, lineHeight = 22.sp)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = ink.accent)
            pending?.let { plan ->
                Text("待确认 · ${plan.steps.size} 步", fontWeight = FontWeight.SemiBold)
                if (plan.steps.any { it.tool.endsWith("_keys") }) Text("同帧的已有关键帧可能被覆盖。", color = ink.warn)
                plan.steps.forEachIndexed { i, edit ->
                    val description = when(edit.tool) {
                        "render" -> com.lumi.mmd.engine.render.RenderPreset.values().find { it.id == edit.args["preset"] }?.title
                        "create_model" -> edit.args["name"]?.toString()
                        "mesh_add_primitive" -> mapOf("box" to "长方体","sphere" to "球体","cylinder" to "圆柱",
                            "cone" to "圆锥","torus" to "圆环","plane" to "平面")[edit.args["type"]]
                        "set_camera" -> if(edit.args["fit"] == true) "适配模型" else null
                        else -> null
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        Text("${i+1}",color=ink.accent,fontSize=13.sp,modifier=Modifier.width(26.dp))
                        Column {
                            Text(listOfNotNull(Assistant.labels[edit.tool], description).joinToString(" · "),fontSize=14.sp,fontWeight=FontWeight.SemiBold)
                            Text(describeArgs(edit.args),fontSize=12.sp,lineHeight=17.sp,color=ink.muted)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        val plan = pending
        if (plan != null) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("放弃") { pending = null; append(false,"已放弃，没有执行。") }
                SolidButton("确认执行", Modifier.weight(1f), fill = ink.accent, content = ink.onAccent) {
                    if (!busy && pending != null) {
                        busy = true
                        pending = null
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) { bot.apply(plan,selected,ids) }
                                append(false,result)
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { append(false,"执行中断，请检查场景和已完成的步骤。") }
                            finally { busy = false }
                        }
                    }
                }
            }
        } else {
            if (provider != null) SwitchRow("附带场景摘要",share,hint = "模型名称与编号、所选模型的骨骼和表情名、帧和画风") { share = it }
            else Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (text in Assistant.samples) Text(text,
                    Modifier.background(ink.accent.copy(.09f), RoundedCornerShape(50))
                        .clickable(enabled = !busy) { send(text) }.padding(horizontal=14.dp,vertical=11.dp),
                    color = ink.accent,fontSize = 13.sp)
            }
            Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(draft, { draft = it.take(3000) },Modifier.weight(1f), enabled = !busy, maxLines = 3,
                    placeholder = { Text(if (provider == null) "输入离线指令" else "描述你的想法") }, shape = RoundedCornerShape(22.dp))
                Spacer(Modifier.width(8.dp))
                PillButton("发送", enabled = !busy && draft.isNotBlank(), color = ink.accent) { send(draft.trim()) }
            }
        }
    }
}

@Composable
private fun ProviderEditor(current: Provider?, cancel: () -> Unit, save: (Provider?) -> Unit) {
    var endpoint by remember { mutableStateOf(current?.endpoint.orEmpty()) }
    var model by remember { mutableStateOf(current?.model.orEmpty()) }
    var token by remember { mutableStateOf(current?.token.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = cancel)
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(14.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("连接在线模型",fontSize = 22.sp,fontWeight = FontWeight.Bold)
        Text("使用支持 OpenAI Chat Completions 的 HTTPS 服务。只填信任的完整接口地址，服务商可能计费。密钥只保留在本次应用进程内，切换服务会清空对话。",color = ink.muted)
        OutlinedTextField(endpoint,{ if (endpoint != it) token = ""; endpoint = it },Modifier.fillMaxWidth(),singleLine=true,
            label={Text("接口地址")},placeholder={Text("https://…/v1/chat/completions")})
        OutlinedTextField(model,{ model = it },Modifier.fillMaxWidth(),singleLine=true,label={Text("模型名")})
        OutlinedTextField(token,{ token = it },Modifier.fillMaxWidth(),singleLine=true,label={Text("API Key")},visualTransformation=PasswordVisualTransformation())
        if (invalid) Text("请检查 HTTPS 接口地址、模型名和密钥。",color = ink.warn)
        SolidButton("使用此服务",fill = ink.accent,content = ink.onAccent) {
            val provider = Provider(endpoint.trim(),model.trim(),token.trim())
            if (runCatching { provider.url() }.isSuccess) save(provider) else invalid = true
        }
        Row {
            TextButton(onClick = cancel) { Text("返回对话") }
            if (current != null) TextButton(onClick = { save(null) }) { Text("清除密钥并离线") }
        }
    }
}
