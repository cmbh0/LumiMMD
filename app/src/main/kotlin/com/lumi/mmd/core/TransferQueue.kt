package com.lumi.mmd.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

internal data class Transfer(val id: String, val work: String, val title: String, val name: String, val slot: Int,
    val owner: String, val bytes: Long = 0, val total: Long = -1, val tag: String = "", val done: Boolean = false,
    val running: Boolean = false, val speed: Long = 0, val error: String = "")

/** One writer per queue. Signed download URLs are memory-only. */
internal class TransferQueue private constructor(context: Context) {
    private val root = File(context.noBackupFilesDir, "transfers").apply { mkdirs() }
    private val index = android.util.AtomicFile(File(root,"queue.json"))
    private val worker = Executors.newSingleThreadExecutor()
    private val links = mutableMapOf<String,String>()
    private val attempts = mutableMapOf<String,Any>()
    val tasks = MutableStateFlow(load())
    fun file(t: Transfer) = File(root,t.id)
    private fun load(): List<Transfer> = runCatching {
        val data = JSONArray(index.readFully().decodeToString())
        List(data.length()) { i ->
            val o = data.getJSONObject(i)
            val id = UUID.fromString(o.getString("id")).toString()
            val size = File(root,id).length()
            Transfer(id,o.getString("work"),o.getString("title"),o.getString("name"),o.getInt("slot"),
                o.getString("owner"),size,o.getLong("total"),o.getString("tag"),size > 0 && o.getBoolean("done") && size == o.getLong("total"))
        }
    }.getOrDefault(emptyList())

    private val disk = Executors.newSingleThreadExecutor()
    private fun save() {
        val items = tasks.value
        disk.execute {
            val array = JSONArray()
            for (t in items) array.put(JSONObject().put("id",t.id).put("work",t.work).put("title",t.title)
                .put("name",t.name).put("slot",t.slot).put("total",t.total).put("tag",t.tag)
                .put("owner",t.owner).put("done",t.done))
            runCatching {
                val out = index.startWrite()
                try { out.write(array.toString().toByteArray()); index.finishWrite(out) }
                catch (e: Exception) { index.failWrite(out); throw e }
            }
        }
    }
    @Synchronized private fun update(id: String, token: Any, edit: (Transfer) -> Transfer) {
        if (attempts[id] === token) tasks.value = tasks.value.map { if(it.id == id) edit(it) else it }
    }
    @Synchronized fun add(work: Work, item: Distribution, slot: Int, account: MarketSession) {
        val old = tasks.value.find { it.work == work.id && it.name == item.name && it.owner == account.uid }
        val t = old ?: Transfer(UUID.randomUUID().toString(),work.id,work.title,item.name,slot,account.uid)
        if (old == null) tasks.value = listOf(t) + tasks.value
        if (t.done || t.running) return
        links[t.id] = item.link
        start(t,account)
    }
    @Synchronized fun pause(t: Transfer) {
        attempts.remove(t.id)
        tasks.value = tasks.value.map { if (it.id == t.id) it.copy(running=false,speed=0,bytes=file(it).length()) else it }
        save()
    }
    @Synchronized fun logout() {
        tasks.value.filter { it.running }.forEach(::pause)
        links.clear()
    }
    @Synchronized fun remove(t: Transfer) {
        attempts.remove(t.id)
        links.remove(t.id)
        tasks.value = tasks.value.filterNot { it.id == t.id }
        save()
        worker.execute { file(t).delete() }
    }
    @Synchronized fun start(t: Transfer, session: MarketSession?) {
        if (t.running || t.done || attempts.containsKey(t.id) || tasks.value.none { it.id == t.id && !it.done }) return
        val token = Any()
        val id = t.id
        attempts[id] = token
        val link = links[id]
        update(id,token) { it.copy(running=true,error="",speed=0) }
        save()
        worker.execute {
            val active = { synchronized(this) { attempts[id] === token } }
            if (!active()) return@execute
            val target = file(t)
            var time = System.nanoTime()
            var previous = target.length()
            val error = try {
                if (session?.uid != t.owner) throw MarketError("请登录原账号继续")
                val url = link ?: PlayBox.files(t.work,"",session).singleOrNull { it.name == t.name }?.link
                    ?: throw MarketError("请返回作品重新获取文件")
                MarketDownload.fetch(url,target,t.tag,active,{ total,tag ->
                    synchronized(this) {
                        update(id,token) { it.copy(bytes=target.length(),total=total,tag=tag) }
                        save()
                    }
                    time = System.nanoTime()
                    previous = target.length()
                },{ count ->
                    val now = System.nanoTime()
                    if (now - time > 250000000L) {
                        val speed = (count-previous)*1000000000L/(now-time)
                        update(id,token) { it.copy(bytes=count,speed=speed) }
                        previous=count
                        time=now
                    }
                })
                ""
            } catch(e: Exception) { (e as? MarketError)?.notice ?: "连接中断或存储不足，请重试" }
            synchronized(this) {
                if (!active()) return@synchronized
                update(id,token) { it.copy(bytes=target.length(),total=if(error.isEmpty()) target.length() else it.total,
                    running=false,speed=0,done=error.isEmpty(),error=error) }
                attempts.remove(id)
                if (error.isEmpty() || error.contains("链接失效")) links.remove(id)
                save()
            }
        }
    }
    companion object {
        private var instance: TransferQueue? = null
        @Synchronized fun get(context: Context) = instance ?: TransferQueue(context.applicationContext).also { instance=it }
    }
}
