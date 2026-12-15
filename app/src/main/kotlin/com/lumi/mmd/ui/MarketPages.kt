package com.lumi.mmd.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumi.mmd.core.*
import kotlinx.coroutines.*

internal data class Profile(val uid: String, val section: Shelf = Shelf.WORKS, val page: Int = 1, val query: String = "")

@Composable
internal fun AuthorPage(api: MarketApi, route: Profile, session: MarketSession?, change: (Profile)->Unit,
                        push: (Any)->Unit, login: ()->Unit, expired: ()->Unit) {
    val uid = route.uid
    var info by remember(uid,session) { mutableStateOf<Author?>(null) }
    var rows by remember(route,session) { mutableStateOf<ShelfPage?>(null) }
    var error by remember(route) { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val failure: (MarketError)->Unit = { if(it.expired) expired() else error=it.notice }
    LaunchedEffect(route,session,attempt) {
        error=""
        if (info == null) info=request(failure) { api.author(uid,session) } ?: return@LaunchedEffect
        if (route.query.isNotEmpty()) delay(350)
        rows=request(failure) { api.shelf(uid,route.section,route.page,route.query.trim(),session) }
    }
    val a=info
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=40.dp)) {
        if (a != null) item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(ink.well).padding(16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Cover(a.photo,Modifier.size(56.dp).clip(CircleShape),true)
                    Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                        Text(a.name,fontWeight=FontWeight.Bold,fontSize=20.sp)
                        Text("${a.works} 作品   ${a.follows} 关注   ${a.fans} 粉丝",fontSize=12.sp,color=ink.muted)
                    }
                    if (uid != session?.uid) PillButton(if(a.followed) "取消关注" else "关注作者",enabled=!busy,color=ink.accent) {
                        if(session==null) login() else {
                            busy=true
                            scope.launch {
                                if(request(failure) { api.follow(uid,!a.followed,session) } != null) {
                                    info=a.copy(followed=!a.followed,fans=(a.fans + if(a.followed) -1 else 1).coerceAtLeast(0))
                                }
                                busy=false
                            }
                        }
                    }
                }
                if (a.bio.isNotBlank()) Text(a.bio,Modifier.padding(top=10.dp),fontSize=14.sp,maxLines=5,overflow=TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=10.dp)) {
                for(s in Shelf.values().filter { uid == session?.uid || it !in listOf(Shelf.FEED,Shelf.HISTORY) }) Word(s.label,route.section==s) { change(Profile(uid,s)) }
            }
            if(route.section == Shelf.FEED || route.section == Shelf.HISTORY) {
                Text(route.section.label+" · 模型类作品",fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=8.dp))
            }
            if(route.section!=Shelf.SAVED && route.section!=Shelf.FEED) FilterInput(route.query,"搜索"+route.section.label) { change(route.copy(page=1,query=it)) }
        }
        if(error.isNotEmpty()) item { Retry(error) { attempt++ } }
        else if(rows==null) item { Loading() }
        rows?.let { list ->
            if(list.people.isEmpty() && list.works.isEmpty()) item { Text("暂无可见内容",color=ink.muted) }
            items(list.people) { person ->
                Row(Modifier.fillMaxWidth().clickable { push(Profile(person.uid)) }.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
                    Cover(person.photo,Modifier.size(48.dp).clip(CircleShape),true)
                    Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                        Text(person.name,fontWeight=FontWeight.SemiBold)
                        Text(person.bio,maxLines=1,overflow=TextOverflow.Ellipsis,color=ink.muted,fontSize=13.sp)
                    }
                    Icon(LumiIcons.ChevronRight,null,Modifier.size(17.dp))
                }
            }
            items(list.works) { work ->
                Row(Modifier.fillMaxWidth().clickable { push(work) },verticalAlignment=Alignment.CenterVertically) {
                    Cover(work.cover,Modifier.size(96.dp,74.dp).clip(RoundedCornerShape(15.dp)),true)
                    Column(Modifier.padding(start=13.dp)) {
                        Text(work.title,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium)
                        Text(work.author.ifBlank { a?.name.orEmpty() },Modifier.clickable(enabled=work.authorId.isNotBlank()) { push(Profile(work.authorId)) },fontSize=13.sp,color=ink.accent)
                    }
                }
            }
            if(list.last>1) item {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    BareIcon(LumiIcons.ChevronLeft,"上一页",enabled=route.page>1) { change(route.copy(page=route.page-1)) }
                    Text("${route.page} / ${list.last}")
                    BareIcon(LumiIcons.ChevronRight,"下一页",enabled=route.page<list.last) { change(route.copy(page=route.page+1)) }
                }
            }
        }
    }
}

internal object Downloads
@Composable
internal fun DownloadPage(queue: TransferQueue, session: MarketSession?, controller: SceneController,
                          open: (Work)->Unit, imported: ()->Unit) {
    val all by queue.tasks.collectAsState()
    val items = all.filter { it.owner == session?.uid }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var export by remember { mutableStateOf<Transfer?>(null) }
    var deleting by remember { mutableStateOf(emptyList<Transfer>()) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val t = export
        if(uri!=null && t!=null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching {
                queue.file(t).inputStream().use { input -> requireNotNull(context.contentResolver.openOutputStream(uri)).use { input.copyTo(it) } }
            }.isSuccess }
            controller.toast(if(ok) "文件已保存" else "保存失败")
        }
    }
    Text("下载",Modifier.padding(top=10.dp),fontWeight=FontWeight.Bold,fontSize=30.sp)
    if(items.isNotEmpty()) Text("${items.count { it.running }} 个进行中   ·   ${items.count { it.done }} 个已完成   ·   "+formatSize(items.sumOf { it.bytes }),fontSize=13.sp,color=ink.muted)
    Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
        TextButton({ items.filter { it.running }.forEach(queue::pause) },enabled=items.any { it.running }) { Text("全部暂停") }
        TextButton({ items.filter { !it.running && !it.done }.forEach { queue.start(it,session) } },enabled=items.any { !it.running && !it.done }) { Text("全部开始") }
        TextButton({ deleting=items },enabled=items.isNotEmpty()) { Text("删除全部",color=ink.danger) }
    }
    if(items.isEmpty()) Text(if(session==null) "登录后可查看本账号的下载" else "还没有下载任务",color=ink.muted)
    LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=32.dp)) {
        items(items,key={ it.id }) { t ->
            val pct=if(t.total>0) (100*t.bytes/t.total).coerceAtMost(100) else null
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(ink.well).padding(16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Icon(LumiIcons.Folder,null,Modifier.size(42.dp).background(ink.accent.copy(.12f),RoundedCornerShape(13.dp)).padding(9.dp),tint=ink.accent)
                    Column(Modifier.weight(1f).padding(horizontal=10.dp).clickable { open(Work(t.work,t.title,"","",0,"")) }) {
                        Text(t.title,fontSize=16.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(t.name,fontSize=12.sp,color=ink.muted,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    if(pct!=null) Text("$pct%",fontWeight=FontWeight.Bold)
                }
                Spacer(Modifier.height(14.dp))
                if(pct==null && t.running) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress={ (pct?:0)/100f },modifier=Modifier.fillMaxWidth(),color=ink.accent)
                Text(when { t.done -> "已完成"; t.running && t.speed>0 -> formatSize(t.speed)+"/s"; t.running -> "等待传输"; t.error.isNotEmpty() -> "下载失败"; else -> "已暂停" } +
                    "  ·  "+formatSize(t.bytes)+(if(t.total>0) " / "+formatSize(t.total) else ""),Modifier.padding(vertical=10.dp),fontSize=13.sp,color=ink.muted)
                if(t.error.isNotEmpty()) Text(t.error,color=ink.danger,fontSize=13.sp)
                if(!t.done && t.bytes>0 && t.tag.isBlank()) {
                    Text("服务器未提供文件版本，继续时将重新下载",color=ink.muted,fontSize=12.sp)
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(t.done) {
                        PillButton("导入场景",color=ink.accent) { controller.importMarket(queue.file(t),t.name,t.slot); imported() }
                        PillButton("另存为") { export=t; runCatching { save.launch(t.name) }.onFailure { controller.toast("无法打开文件选择器") } }
                    } else PillButton(if(t.running) "暂停" else "继续",color=ink.accent) {
                        if(t.running) queue.pause(t) else queue.start(t,session)
                    }
                    Spacer(Modifier.weight(1f))
                    BareIcon(LumiIcons.Trash,"删除任务",tint=ink.danger) { deleting=listOf(t) }
                }
            }
        }
    }
    if(deleting.isNotEmpty()) LumiDialog(onDismissRequest={deleting=emptyList()},title={ Text("删除下载任务？") },
        text={Text("将删除 ${deleting.size} 个任务和对应的下载文件。已导入的资源和另存的副本会保留。")},
        confirmButton={TextButton({deleting.forEach(queue::remove);deleting=emptyList()}){Text("删除",color=ink.danger)}},
        dismissButton={TextButton({deleting=emptyList()}){Text("取消")}})
}
