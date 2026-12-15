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
    val downloads: Int, val date: String
)
internal data class Catalog(val works: List<Work>, val lastPage: Int, val total: Int)
internal data class WorkInfo(
    val work: Work, val description: String, val pictures: List<String>, val permissions: String,
    val requirements: String, val downloadable: Boolean, val locked: Boolean
)
internal class Distribution(val link: String, val name: String)
internal class MarketError(val notice: String, val expired: Boolean = false) : Exception(notice)

internal class MarketAccount(val session: MarketSession, val nickname: String)

internal interface MarketApi {
    fun verify(session: MarketSession): MarketAccount
    fun catalog(group: Department, keyword: String, sort: Int, page: Int, mmdOnly: Boolean, session: MarketSession?): Catalog
    fun detail(id: String, session: MarketSession?): WorkInfo
    fun files(id: String, password: String, session: MarketSession): List<Distribution>
}

// Only WebView's private cookie store persists login state. Never place credentials in
// a navigation route, saved state, log, download URL or image request.
internal class MarketSession private constructor(val uid: String, private val token: String) {
    fun authorize(request: HttpsURLConnection) {
        check(MarketDownload.allowed(request.url) && request.url.host == "api.aplaybox.com" && !request.instanceFollowRedirects)
        request.setRequestProperty("Authorization", "Bearer $token")
        request.setRequestProperty("provider", "users")
    }

    companion object {
        fun read(): MarketSession? = parse(CookieManager.getInstance().getCookie(MarketDownload.HOME))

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
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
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
        if (data.optInt("status") != 1) throw MarketError(data.optString("message").take(160).ifBlank { "请求未获批准" })
        return data.getJSONObject("result")
    }

    override fun verify(session: MarketSession): MarketAccount {
        // Use the same authenticated profile endpoint as the site's navigation bar.
        val profile = post("user/getMyBasicInfoLess", JSONObject(), session).getJSONObject("data")
        return account(profile, session)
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
        o.optString("nick_name"), o.optString("cover"), o.optInt("downloaded_count"), o.optString("audited_at"))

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
        val photos = data.optJSONArray("preview_images") ?: JSONArray()
        val permissions = listOf("commercial" to "商用", "modify" to "修改", "redistribute" to "再配布").mapNotNull { (field, label) ->
            when (data.optInt("allow_$field", -1)) { 1 -> "允许$label"; 0 -> "禁止$label"; else -> null }
        }
        val rules = data.optJSONObject("work_download_rules") ?: JSONObject()
        val requirements = buildList {
            if (rules.optInt("follow_length", -1) >= 0) add("关注作者")
            if (rules.optInt("like_status") > 0) add("点赞")
            if (rules.optInt("collect_status") > 0) add("收藏")
            if (rules.optInt("point_status") > 0) add("积分")
            if (rules.optInt("user_rank") > 0) add("等级要求")
            if (rules.optInt("work_count") > 0) add("作品数量要求")
        }
        return WorkInfo(item, data.optString("introduction"), (listOf(item.cover) +
            List(photos.length()) { photos.optString(it) }).filter { it.startsWith("https://") }.distinct().take(15),
            permissions.joinToString("  ·  "), requirements.joinToString("、"),
            data.optInt("download_permission") == 1, data.optInt("download_password_on") == 1)
    }

    override fun files(id: String, password: String, session: MarketSession): List<Distribution> {
        if (post("work/getDownloadCaptchaShowStatus", JSONObject(), session).optInt("data", -1) != 0)
            throw MarketError("需要官网验证，请在浏览器完成验证并下载后导入")
        val body = JSONObject().put("work_type_id", 1).put("work_uuid", id).put("is_camera", 0)
            .put("download_password", password).put("ticket", "").put("randstr", "")
        return parseFiles(post("work/downloadWorkNewV2", body, session))
    }

    internal fun parseFiles(result: JSONObject): List<Distribution> {
        if ((result.optJSONArray("work_download_rules_required")?.length() ?: 0) > 0)
            throw MarketError("尚未满足配布条件，请查看作者说明并在官网完成要求")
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
