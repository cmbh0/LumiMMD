package com.lumi.mmd

import com.lumi.mmd.core.*
import com.lumi.mmd.ui.allowedLoginPage
import android.net.Uri
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.net.ssl.HttpsURLConnection
import java.net.URL

internal class MarketFixture : MarketApi {
    var angles = emptyList<String>()
    override fun author(uid: String, session: MarketSession?) = Author(uid,"作者 "+uid,"","个人简介")
    override fun shelf(uid: String, section: Shelf, page: Int, keyword: String, session: MarketSession?) =
        if (section == Shelf.FOLLOWING) ShelfPage(listOf(author("artist",session)),emptyList(),1)
        else ShelfPage(emptyList(),catalog(Department.MODEL,"",1,1,true,session).works,1)
    override fun follow(uid: String, enable: Boolean, session: MarketSession) = Unit
    val pointRequests = java.util.concurrent.CopyOnWriteArrayList<Int>()
    override fun verify(session: MarketSession): MarketAccount = when (session.uid) {
        "expired" -> throw MarketError("登录失效", true)
        "offline" -> throw java.io.IOException()
        else -> MarketAccount(session, "测试用户")
    }
    override fun catalog(group: Department, keyword: String, sort: Int, page: Int, mmdOnly: Boolean, session: MarketSession?) =
        Catalog(listOf(Work("$page", group.title + "样例 $page", "测试作者", "", 1, "")), 2, 2)
    override fun detail(id: String, session: MarketSession?) = WorkInfo(Work(id, "样例", "测试作者", "", 1, ""), "测试说明",
        emptyList(), "禁止商用", "", downloadable = true, locked = false, authorId = "artist",
        required = Support.values().toSet(), angles = angles)
    override fun pointOptions(item: WorkInfo, session: MarketSession) = listOf(1, 2)
    override fun support(item: WorkInfo, action: Support, amount: Int, session: MarketSession) {
        if (action == Support.POINT) pointRequests.add(amount)
    }
    override fun files(id: String, password: String, session: MarketSession): List<Distribution> =
        throw MarketError("需要支持作者", missing = listOf("请关注作者后下载", "点赞、收藏、投币"))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MarketApiTest {
    @Test fun turntableImages() {
        val a = "https://oss.aplaybox.com/1.jpg"
        val b = "https://oss.aplaybox.com/10.jpg"
        fun parse(vararg urls: String) = PlayBox.parseDetail(JSONObject().put("work_uuid","id").put("work_name","test").put("model_images",org.json.JSONArray(urls.toList()))).angles
        assertTrue(parse().isEmpty())
        assertTrue(parse(a,a,"https://oss.aplaybox.com.evil/a").isEmpty())
        assertEquals(listOf(b,a), parse(b,a,b))
        val order = com.lumi.mmd.ui.angleOrder(45)
        assertEquals((0..44).toList(),order.sorted())
        assertEquals(listOf(0,22,11,33),order.take(4))
        assertEquals(0,com.lumi.mmd.ui.nearestAngle(44,45,setOf(35,0)))
    }
    @Test fun distinguishFollowingFansAndActivity() {
        val people = JSONObject("""{"data":[{"to_user_uid":"artist","to_user_nick_name":"作者",
            "from_user_uid":"reader","from_user_nick_name":"读者"}],"total":24}""")
        assertEquals("artist",PlayBox.parseShelf(Shelf.FOLLOWING,people).people.single().uid)
        assertEquals("reader",PlayBox.parseShelf(Shelf.FANS,people).people.single().uid)
        assertEquals(2,PlayBox.parseShelf(Shelf.FANS,people).last)
        val updates = JSONObject("""{"data":[{"work_uuid":"w","name":"舞台","work_type_id":1},
            {"work_uuid":"m","name":"动作","work_type_id":2}]}""")
        assertEquals("舞台",PlayBox.parseShelf(Shelf.FEED,updates).works.single().title)
    }

    @Test fun encryptedSessionIsBoundToItsKey() {
        val key = javax.crypto.KeyGenerator.getInstance("AES").generateKey()
        val session = MarketSession.parse("user_uuid_cookie=demo; access_token_cookie=privatevalue")!!
        val bytes = MarketVault.encode(session, key)
        assertTrue(session.sameAs(MarketVault.decode(bytes, key)))
        assertFalse(String(bytes).contains("privatevalue"))
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertTrue(runCatching { MarketVault.decode(bytes, key) }.isFailure)
    }

    @Test fun preservesUnmetConditionsAndAccountStatus() {
        val info = PlayBox.parseDetail(JSONObject("""{"work_uuid":"id","work_name":"test",
            "user_uid":"123","follow_ship_status":2,"like_status":1,
            "work_download_rules":{"like_status":1,"collect_status":1,"point_status":1,"follow_length":3}}"""))
        assertEquals(Support.values().toSet(), info.required)
        assertEquals(setOf(Support.LIKE, Support.FOLLOW), info.completed)
        assertTrue("满 3 天" in info.requirements)
        val failure = runCatching { PlayBox.parseFiles(JSONObject("""{"work_download_rules_required":["请先收藏","等级不足"]}""")) }
        assertEquals(listOf("请先收藏", "等级不足"), (failure.exceptionOrNull() as MarketError).missing)
        val denied = runCatching { PlayBox.result(JSONObject("""{"data":{"status":0,"result":{
            "work_download_rules_required":[{"message":"请先点赞"}]}}}""")) }
        assertEquals(listOf("请先点赞"), (denied.exceptionOrNull() as MarketError).missing)
    }

    @Test fun domesticCookiePairIsAtomic() {
        val pair = "access_token_cookie=abc%3D%3D; user_uuid_cookie=mainland"
        assertEquals("mainland", MarketSession.parse("user_uuid=old; access_token=old; $pair")!!.uid)
        assertNull(MarketSession.parse("user_uuid_cookie=one; access_token=two"))
        assertNull(MarketSession.parse("user_uuid=old; access_token=old; access_token_cookie=; user_uuid_cookie="))
        assertNull(MarketSession.parse("user_uuid_cookie=one; access_token_cookie=null"))
        assertNull(MarketSession.parse("user_uuid_cookie=one; access_token_cookie=a%0Db"))
        val candidate = MarketSession.parse(pair)!!
        assertEquals("昵称", PlayBox.account(JSONObject("""{"nick_name":"昵称","user_uuid":"mainland"}"""), candidate).nickname)
        assertTrue(runCatching { PlayBox.account(JSONObject(), candidate) }.exceptionOrNull() is MarketError)
        val bad = runCatching { PlayBox.account(JSONObject("""{"nick_name":"用户","user_uuid":"other"}"""), candidate) }
        assertTrue((bad.exceptionOrNull() as MarketError).expired)
    }

    @Test fun loginAllowsMainlandRedirectsOnly() {
        val home = MarketDownload.HOME
        for (url in listOf(home, home + "login?code=demo&state=demo", home + "findback", home + "bind",
            "https://passport.bilibili.com/register/pc_oauth2.html")) assertTrue(url, allowedLoginPage(Uri.parse(url)))
        for (url in listOf("http://www.aplaybox.com/login", "https://www.aplaybox.com.bad.org/login",
            "https://passport.bilibili.com.bad.org/", "https://www.aplaybox.com:8888/login",
            "https://bad.org@www.aplaybox.com/login", home + "search", "file:///login")) {
            assertFalse(url, allowedLoginPage(Uri.parse(url)))
        }
    }

    @Test fun sessionIsRestrictedToApi() {
        assertNull(MarketSession.parse("user_uuid=demo"))
        assertNull(MarketSession.parse("user_uuid=demo; access_token=a%0Ab"))
        val auth = MarketSession.parse("user_uuid=demo; access_token=x%3Dy")!!
        assertEquals("demo", auth.uid)
        // The JDK intentionally masks Authorization when reading request properties.
        fun connection(host: String) = object : HttpsURLConnection(URL("https://$host/")) {
            val headers = mutableMapOf<String, String>()
            override fun setRequestProperty(key: String, value: String) { headers[key] = value }
            override fun connect() = error("test must not connect")
            override fun usingProxy() = false
            override fun disconnect() {}
            override fun getCipherSuite() = ""
            override fun getLocalCertificates() = null
            override fun getServerCertificates() = null
        }
        val api = connection("api.aplaybox.com")
        api.instanceFollowRedirects = true
        assertTrue(runCatching { auth.authorize(api) }.isFailure)
        api.instanceFollowRedirects = false
        auth.authorize(api)
        assertEquals("Bearer x=y", api.headers["Authorization"])
        val other = connection("api.aplaybox.com.example.org")
        other.instanceFollowRedirects = false
        assertTrue(runCatching { auth.authorize(other) }.isFailure)
    }

    @Test fun categoriesAndPaging() {
        assertEquals(listOf(1, 3, 2), Department.values().map { it.id })
        val data = PlayBox.result(JSONObject("""{"data":{"status":1,"result":{"data":{
            "last_page":10,"total":158,"data":[{"work_uuid":"abc","work_name":"方块","nick_name":"小林"}]
        }}}}""")).getJSONObject("data")
        val list = PlayBox.parseCatalog(data)
        assertEquals(10, list.lastPage)
        assertEquals(158, list.total)
        assertEquals("小林", list.works.single().author)
        assertEquals("abc", list.works.single().id)
    }

    @Test fun respectsConditions() {
        val info = PlayBox.parseDetail(JSONObject("""{"work_uuid":"test","work_name":"舞台",
            "download_password_on":1,"download_permission":0,"allow_commercial":0,
            "allow_modify":1,"work_download_rules":{"like_status":1,"follow_length":-1}}"""))
        assertTrue(info.locked)
        assertFalse(info.downloadable)
        assertEquals("限时配布已结束", PlayBox.parseDetail(JSONObject("""{"work_uuid":"expired","work_name":"舞台",
            "download_type":4,"download_permission":0}""")).unavailable)
        assertEquals("禁止商用  ·  允许修改", info.permissions)
        assertEquals("点赞", info.requirements)
        assertTrue(runCatching { PlayBox.result(JSONObject("""{"data":{"status":0}}""")) }.exceptionOrNull() is MarketError)
        assertTrue(runCatching {
            PlayBox.parseFiles(JSONObject("""{"work_download_rules_required":["like"],"data":[{"url":"https://oss.aplaybox.com/a.zip"}]}"""))
        }.exceptionOrNull() is MarketError)
    }

    @Test fun fileNamesAndSchemes() {
        fun parse(link: String) = PlayBox.parseFiles(JSONObject("""{"data":[{"url":"$link"}]}""")).single()
        assertEquals("model.zip", parse("https://oss.aplaybox.com/model.zip?q=private").name)
        for (link in listOf("file:///x", "http://example.com/a.zip", "https://a@b.com/data", "https://localhost/data", "https://oss.aplaybox.com:1234/x")) {
            assertTrue(runCatching { parse(link) }.isFailure)
        }
    }
}
