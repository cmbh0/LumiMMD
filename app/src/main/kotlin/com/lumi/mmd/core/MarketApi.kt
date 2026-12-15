package com.lumi.mmd.core

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal enum class Department(val title: String, val id: Int, val slot: Int) {
    MODEL("模型", 1, Slot.CHARACTER), PROP("配件", 3, Slot.ACCESSORY), STAGE("场景", 2, Slot.STAGE)
}

internal data class Work(
    val id: String, val title: String, val author: String, val cover: String,
    val downloads: Int, val date: String, val authorId: String = ""
)
internal data class Catalog(val works: List<Work>, val lastPage: Int, val total: Int)
internal data class WorkInfo(
    val work: Work, val description: String, val pictures: List<String>, val permissions: String,
    val requirements: String, val downloadable: Boolean, val locked: Boolean,
    val authorId: String = "", val required: Set<Support> = emptySet(), val completed: Set<Support> = emptySet(),
    val unavailable: String = "", val destination: Int? = null, val angles: List<String> = emptyList()
)
internal class Distribution(val link: String, val name: String)
internal enum class Support(val label: String, val rule: String, val status: String) {
    FOLLOW("关注作者", "follow_length", "follow_ship_status"),
    LIKE("点赞", "like_status", "like_status"),
    COLLECT("收藏", "collect_status", "collect_status"),
    POINT("投币", "point_status", "give_point_status");

    fun mentioned(text: String) = when (this) {
        FOLLOW -> "关注" in text || "follow" in text
        LIKE -> "赞" in text || "like" in text
        COLLECT -> "收藏" in text || "collect" in text
        POINT -> "投币" in text || "积分" in text || "point" in text
    }
}
internal class MarketError(val notice: String, val expired: Boolean = false,
                           val missing: List<String> = emptyList()) : Exception(notice)

internal class MarketAccount(val session: MarketSession, val nickname: String)

internal data class Author(val uid: String, val name: String, val photo: String, val bio: String,
    val follows: Int = 0, val fans: Int = 0, val works: Int = 0, val followed: Boolean = false)
internal enum class Shelf(val label: String, val api: String, val prefix: String = "") {
    WORKS("作品","Works"), FOLLOWING("关注","Followed","to_user_"), FANS("粉丝","Fans","from_user_"), SAVED("收藏","CollectionList"),
    FEED("关注动态","user/getSocialUpdateList"), HISTORY("下载记录","work/getMyWorkDownloadLog")
}
internal data class ShelfPage(val people: List<Author>, val works: List<Work>, val last: Int)

internal interface MarketApi {
    fun author(uid: String, session: MarketSession?): Author
    fun shelf(uid: String, section: Shelf, page: Int, keyword: String, session: MarketSession?): ShelfPage
    fun follow(uid: String, enable: Boolean, session: MarketSession)
    fun verify(session: MarketSession): MarketAccount
    fun catalog(group: Department, keyword: String, sort: Int, page: Int, mmdOnly: Boolean, session: MarketSession?): Catalog
    fun detail(id: String, session: MarketSession?): WorkInfo
    fun files(id: String, password: String, session: MarketSession): List<Distribution>
    fun pointOptions(item: WorkInfo, session: MarketSession): List<Int>
    fun support(item: WorkInfo, action: Support, amount: Int, session: MarketSession)
}

// Never place credentials in
// a navigation route, saved state, log, download URL or image request.
internal class MarketSession private constructor(val uid: String, private val token: String) {
    fun seal(cipher: javax.crypto.Cipher): ByteArray {
        val bytes = "$uid\n$token".toByteArray()
        return try { cipher.doFinal(bytes) } finally { bytes.fill(0) }
    }

    fun sameAs(other: MarketSession?) = other != null && uid == other.uid && token == other.token

    fun authorize(request: HttpsURLConnection) {
        check(MarketDownload.allowed(request.url) && request.url.host == "api.aplaybox.com" && !request.instanceFollowRedirects)
        request.setRequestProperty("Authorization", "Bearer $token")
        request.setRequestProperty("provider", "users")
    }

    companion object {
        fun unseal(cipher: javax.crypto.Cipher, record: ByteArray): MarketSession {
            val bytes = cipher.doFinal(record, 12, record.size - 12)
            return try {
                val values = bytes.toString(Charsets.UTF_8).split('\n')
                require(values.size == 2)
                MarketSession(values[0], values[1])
            } finally { bytes.fill(0) }
        }

        fun read(): MarketSession? {
            val store = CookieManager.getInstance()
            // Some WebView versions scope the domain cookies to the login path.
            return listOf(MarketDownload.HOME, MarketDownload.HOME + "login", "https://api.aplaybox.com/")
                .firstNotNullOfOrNull { parse(store.getCookie(it)) }
        }

        internal fun parse(cookies: String?): MarketSession? {
            val fields = cookies?.split(';')?.associate {
                it.substringBefore('=').trim() to Uri.decode(it.substringAfter('=', "").trim())
            } ?: return null
            // The mainland web client names its persistent domain cookies differently
            // from its local storage keys. Never combine halves of different pairs.
            val suffix = if ("user_uuid_cookie" in fields || "access_token_cookie" in fields) "_cookie" else ""
            fun field(name: String) = fields[name + suffix]?.removeSurrounding("\"")?.takeIf {
                it.isNotEmpty() && it != "undefined" && it != "null" && it.all { c -> c.code in 33..126 }
            }
            return MarketSession(field("user_uuid") ?: return null, field("access_token") ?: return null)
        }

        fun clear() {
            // Login is the app's only WebView. Clear this app's isolated site storage
            // too, so the SPA cannot rebuild a logged-out session from local storage.
            val store = CookieManager.getInstance()
            store.removeAllCookies(null)
            store.flush()
            WebStorage.getInstance().deleteAllData()
        }
    }
}

internal fun InputStream.limitedBytes(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val count = read(buffer)
        if (count < 0) return out.toByteArray()
        require(out.size() + count <= max)
        out.write(buffer, 0, count)
    }
}

internal object PlayBox : MarketApi {
    private fun post(action: String, body: JSONObject, session: MarketSession?): JSONObject {
        val connection = URL("https://api.aplaybox.com/api/web/v1/$action").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12000
            connection.readTimeout = 20000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("language", "cn")
            connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
            connection.setRequestProperty("Referer", MarketDownload.HOME)
            connection.setRequestProperty("Origin", MarketDownload.HOME.trimEnd('/'))
            session?.authorize(connection)
            val payload = body.toString().toByteArray()
            // Avoid a transparent second POST if the connection drops during a paid action.
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { it.write(payload) }
            when (connection.responseCode) {
                401 -> throw MarketError("登录已失效，请重新登录", true)
                429 -> throw MarketError("请求过于频繁，请稍后再试")
                200 -> Unit
                else -> throw MarketError("模之屋暂时无法响应，请稍后重试")
            }
            val raw = connection.inputStream.use { it.limitedBytes(6 * 1024 * 1024) }
            return result(JSONObject(String(raw, Charsets.UTF_8)))
        } finally { connection.disconnect() }
    }

    internal fun result(response: JSONObject): JSONObject {
        val data = response.getJSONObject("data")
        val result = data.optJSONObject("result") ?: JSONObject()
        if (data.optInt("status") != 1) {
            checkConditions(result)
            throw MarketError(data.optString("message").take(160).ifBlank { "请求未获批准" })
        }
        return result
    }

    override fun verify(session: MarketSession): MarketAccount {
        // Use the same authenticated profile endpoint as the site's navigation bar.
        val profile = try {
            post("user/getMyBasicInfoLess", JSONObject(), session).optJSONObject("data")
        } catch (e: MarketError) {
            if (e.expired) throw e
            null
        }
        if (profile != null && !profile.isNull("nick_name")) return account(profile, session)
        // A missing nickname is not proof of logout. Ask the site's identity endpoint.
        val identity = post("user/checkUserUidToken", JSONObject().put("user_uid", session.uid), session)
            .getJSONObject("data")
        if (identity.optInt("is_myself", -1) == 1) return MarketAccount(session, "已登录")
        throw MarketError("未能核实当前账号，请重试")
    }

    internal fun account(profile: JSONObject, session: MarketSession): MarketAccount {
        val uid = profile.optString("user_uuid").takeUnless { profile.isNull("user_uuid") || it.isBlank() }
        if (uid != null && uid != session.uid) throw MarketError("账号信息不一致，请重新登录", true)
        if (profile.isNull("nick_name")) throw MarketError("未能确认模之屋账号，请重试")
        return MarketAccount(session, profile.getString("nick_name").take(48).ifBlank { "已登录" })
    }

    private fun identity(session: MarketSession?) = JSONObject()
        .put("is_login", if (session != null) 1 else 0).put("user_uid", session?.uid ?: "")

    override fun catalog(group: Department, keyword: String, sort: Int, page: Int, mmdOnly: Boolean, session: MarketSession?): Catalog {
        val body = identity(session).put("type", 1).put("work_category_id", group.id)
            .put("work_format_id", if (mmdOnly) 1 else -1).put("download_type", 1)
            .put("keyword", keyword).put("sort_by", sort).put("user_title_type_id", 0)
            .put("current_page", page).put("per_page", 16).put("page_type", 1)
        return parseCatalog(post("work/search", body, session).getJSONObject("data"))
    }

    private fun work(o: JSONObject) = Work(o.getString("work_uuid"), o.getString("work_name"),
        o.optString("nick_name"), o.optString("cover"), o.optInt("downloaded_count"), o.optString("audited_at"),o.optString("user_uid"))

    internal fun parseCatalog(data: JSONObject): Catalog {
        val rows = data.getJSONArray("data")
        return Catalog(List(rows.length()) { work(rows.getJSONObject(it)) }, data.optInt("last_page", 1), data.optInt("total"))
    }

    override fun detail(id: String, session: MarketSession?): WorkInfo {
        return parseDetail(post("work/getWorkDetails", identity(session).put("work_uuid", id).put("work_type_id", 1), session)
            .getJSONObject("data"))
    }

    internal fun parseDetail(data: JSONObject): WorkInfo {
        val item = work(data)
        val frames = data.optJSONArray("model_images") ?: JSONArray()
        val angles = (0 until minOf(frames.length(), 120)).mapNotNull { i ->
            frames.optString(i).takeIf { it.startsWith("https://oss.aplaybox.com/") }
        }.distinct().takeIf { it.size >= 2 }.orEmpty()
        val photos = data.optJSONArray("preview_images") ?: JSONArray()
        val permissions = listOf("commercial" to "商用", "modify" to "修改", "redistribute" to "再配布").mapNotNull { (field, label) ->
            when (data.optInt("allow_$field", -1)) { 1 -> "允许$label"; 0 -> "禁止$label"; else -> null }
        }
        val rules = data.optJSONObject("work_download_rules") ?: JSONObject()
        val needed = Support.values().filter {
            if (it == Support.FOLLOW) rules.optInt(it.rule, -1) >= 0 else rules.optInt(it.rule) > 0
        }.toSet()
        val completed = Support.values().filter { data.optInt(it.status) > 0 }.toSet()
        val requirements = buildList {
            for (action in needed) {
                val days = rules.optInt("follow_length")
                add(if (action == Support.FOLLOW && days > 0) "关注作者满 $days 天" else action.label)
            }
            if (rules.optInt("user_rank") > 0) add("等级达到 " + rules.optInt("user_rank"))
            if (rules.optInt("work_count") > 0) add("发布作品数达到 " + rules.optInt("work_count"))
        }
        return WorkInfo(item, data.optString("introduction"), (listOf(item.cover) +
            List(photos.length()) { photos.optString(it) }).filter { it.startsWith("https://") }.distinct().take(15),
            permissions.joinToString("  ·  "), requirements.joinToString("、"),
            data.optInt("download_permission") == 1, data.optInt("download_password_on") == 1,
            data.optString("user_uid"), needed, completed,
            if (data.optInt("download_permission") == 1) "" else when (data.optInt("download_type")) {
                2 -> "请联系作者获取配布文件"
                3 -> "作者未提供下载"
                4 -> "限时配布已结束"
                else -> ""
            }, Department.values().find { it.id == data.optInt("work_category_id") }?.slot, angles)
    }

    override fun author(uid: String, session: MarketSession?): Author {
        val response = post("user/getTargetUserMainPageInfo",identity(session).put("target_user_uid",uid),session).getJSONObject("data")
        val info = response.getJSONObject("target_user_info")
        val follows = response.optJSONObject("user_info")?.optJSONObject("follow_ship")?.optInt("status") ?: 0
        return Author(uid,info.getString("nick_name"),info.optString("headimg"),info.optString("introduction"),
            info.optInt("followed_count"),info.optInt("be_followed_count"),info.optInt("work_model_count"),follows > 0)
    }

    override fun shelf(uid: String, section: Shelf, page: Int, keyword: String, session: MarketSession?): ShelfPage {
        val body = identity(session).put("target_user_uid",uid).put("current_page",page).put("per_page",16)
            .put("keyword",keyword).put("work_type_id",1)
        if (section == Shelf.FEED || section == Shelf.HISTORY) {
            require(session != null && session.uid == uid)
            val params = JSONObject().put("current_page",page).put("per_page",16)
            if (section == Shelf.HISTORY) params.put("keyword",keyword)
            return parseShelf(section,post(section.api,params,session).getJSONObject("data"))
        }
        return parseShelf(section,post("user/getTargetUser"+section.api,body,session).getJSONObject("data"))
    }

    internal fun parseShelf(section: Shelf, data: JSONObject): ShelfPage {
        val people = mutableListOf<Author>()
        val works = mutableListOf<Work>()
        val rows = data.getJSONArray("data")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val prefix = section.prefix
            if (prefix.isNotEmpty()) {
                val uid = row.optString(prefix+"uid")
                if (uid.isNotBlank()) people.add(Author(uid,row.optString(prefix+"nick_name"),
                    row.optString(prefix+"headimg"),row.optString(prefix+"introduction")))
            } else if (!row.isNull("work_uuid") && row.optInt("work_type_id",1) == 1) {
                if (row.isNull("work_name") && !row.isNull("name")) row.put("work_name",row.getString("name"))
                if (!row.isNull("work_name")) works.add(work(row))
            }
        }
        return ShelfPage(people,works,data.optInt("last_page",(data.optInt("total")+15)/16).coerceAtLeast(1))
    }

    override fun follow(uid: String, enable: Boolean, session: MarketSession) {
        require(uid.isNotBlank() && uid != session.uid)
        post(if (enable) "user/followUser" else "user/cancelFollowUser",JSONObject().put("target_user_uid",uid),session)
    }

    private fun workBody(item: WorkInfo) = JSONObject().put("work_uuid", item.work.id).put("work_type_id", 1)

    override fun pointOptions(item: WorkInfo, session: MarketSession): List<Int> {
        val choices = post("work/getGiveWorkPointSelection", workBody(item), session)
            .getJSONObject("data").getJSONArray("point")
        return List(choices.length()) { choices.optInt(it) }.filter { it > 0 }.distinct()
            .ifEmpty { throw MarketError("暂时没有可选的投币数量") }
    }

    override fun support(item: WorkInfo, action: Support, amount: Int, session: MarketSession) {
        require(action !in item.completed)
        when (action) {
            Support.FOLLOW -> {
                require(item.authorId.isNotBlank() && item.authorId != session.uid)
                post("user/followUser", JSONObject().put("target_user_uid", item.authorId), session)
            }
            Support.LIKE -> post("work/likeWork", workBody(item), session)
            Support.COLLECT -> post("work/collectWork", workBody(item), session)
            Support.POINT -> {
                require(amount > 0)
                post("work/givePointToWork", workBody(item).put("point", amount), session)
            }
        }
    }

    override fun files(id: String, password: String, session: MarketSession): List<Distribution> {
        if (post("work/getDownloadCaptchaShowStatus", JSONObject(), session).optInt("data", -1) != 0)
            throw MarketError("需要官网验证，请在浏览器完成验证并下载后导入")
        val body = JSONObject().put("work_type_id", 1).put("work_uuid", id).put("is_camera", 0)
            .put("download_password", password).put("ticket", "").put("randstr", "")
        return parseFiles(post("work/downloadWorkNewV2", body, session))
    }

    private fun checkConditions(result: JSONObject) {
        val missing = result.optJSONArray("work_download_rules_required") ?: JSONArray()
        if (missing.length() > 0) {
            val explanations = List(missing.length()) { i ->
                missing.optJSONObject(i)?.optString("message") ?: missing.optString(i)
            }.map { it.trim().take(220) }.filter { it.isNotEmpty() }
            throw MarketError("还需满足以下配布条件", missing = explanations)
        }
    }

    internal fun parseFiles(result: JSONObject): List<Distribution> {
        checkConditions(result)
        val files = result.optJSONArray("data") ?: throw MarketError("暂无可下载文件")
        if (files.length() == 0) throw MarketError("暂无可下载文件")
        return List(files.length()) { index ->
            val file = files.getJSONObject(index)
            val link = file.getString("url")
            val uri = Uri.parse(link)
            if (!MarketDownload.allowed(URL(link))) throw MarketError("暂不支持此下载来源，请在官网下载后导入")
            val name = file.optString("name").ifBlank { uri.lastPathSegment.orEmpty() }
            Distribution(link, name.ifBlank { "资源 ${index + 1}.zip" })
        }
    }
}
