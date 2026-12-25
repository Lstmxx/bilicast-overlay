package com.bilicast.overlay.core.net

import android.content.Context
import com.bilicast.overlay.core.auth.CookieJarStore
import com.bilicast.overlay.util.Logx
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val apiCode: Int, message: String?) : Exception(message ?: "API error $apiCode")

data class QrGenerateData(val url: String, val qrKey: String)
data class QrPollData(val code: Int, val message: String, val url: String, val refreshToken: String)

data class NavData(
    val isLogin: Boolean,
    val uname: String,
    val face: String,
    val mid: Long,
    val vipStatus: Int,
    val vipType: Int,
    val imgKey: String,
    val subKey: String
)

data class VideoPage(val index: Int, val cid: Long, val part: String, val durationMs: Long)
data class VideoViewData(
    val bvid: String,
    val aid: Long,
    val cid: Long,
    val title: String,
    val desc: String,
    val pic: String,
    val durationMs: Long,
    val ownerName: String,
    val ownerMid: Long,
    val pages: List<VideoPage>
)

data class Episode(
    val epId: Long,
    val aid: Long,
    val cid: Long,
    val title: String,
    val longTitle: String,
    val cover: String,
    val durationMs: Long,
    val badge: String
)
data class PgcData(val title: String, val cover: String, val episodes: List<Episode>)

data class DashStream(
    val id: Int,
    val baseUrl: String,
    val backupUrls: List<String>,
    val bandwidth: Long,
    val codecid: Int,
    val codecs: String,
    val width: Int,
    val height: Int,
    val frameRate: String,
    val initRange: String,
    val indexRange: String
)

data class DashData(val video: List<DashStream>, val audio: List<DashStream>, val durationMs: Long)
data class FormatInfo(val quality: Int, val newDescription: String, val displayDesc: String)
data class PlayUrlData(
    val quality: Int,
    val acceptQuality: List<Int>,
    val supportFormats: List<FormatInfo>,
    val dash: DashData?,
    val durl: List<String>,
    val timelengthMs: Long
)

class BiliApi(context: Context, val cookieStore: CookieJarStore) {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieStore)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val orig = chain.request()
            val builder = orig.newBuilder()
                .header("User-Agent", UA)
                .header("Referer", "https://www.bilibili.com/")
                .header("Accept", "application/json, text/plain, */*")
            if (orig.url.host.endsWith("bilibili.com")) {
                val h = cookieStore.header()
                if (h.isNotBlank()) builder.header("Cookie", h)
            }
            chain.proceed(builder.build())
        }
        .build()

    @Volatile
    private var imgKey: String = ""
    @Volatile
    private var subKey: String = ""

    private fun get(url: String, headers: Map<String, String> = emptyMap()): JSONObject {
        val b = Request.Builder().url(url)
        for ((k, v) in headers) b.header(k, v)
        try {
            client.newCall(b.build()).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}")
                }
                return try {
                    JSONObject(body)
                } catch (e: Exception) {
                    throw IOException("bad json: ${body.take(120)}")
                }
            }
        } catch (e: IOException) {
            Logx.e("BiliApi", "GET failed: ${url.take(90)}", e)
            throw e
        }
    }

    private fun getRaw(url: String): Pair<Int, String?> {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Referer", "https://www.bilibili.com/").build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            return resp.code to body
        }
    }

    private suspend fun getAsync(url: String, headers: Map<String, String> = emptyMap()): JSONObject = withContext(Dispatchers.IO) { get(url, headers) }

    suspend fun qrGenerate(): QrGenerateData {
        val j = getAsync("https://passport.bilibili.com/x/passport-login/web/qrcode/generate?source=main-fe-header&go_url=https%3A%2F%2Fwww.bilibili.com%2F")
        checkCode(j)
        val d = j.getJSONObject("data")
        return QrGenerateData(d.getString("url"), d.getString("qrcode_key"))
    }

    suspend fun qrPoll(qrKey: String): QrPollData {
        val j = getAsync("https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=$qrKey&source=main-fe-header")
        val d = j.optJSONObject("data") ?: JSONObject()
        val url = d.optString("url", "")
        if (d.optInt("code", -1) == 0 && url.isNotEmpty()) {
            cookieStore.saveFromQuery(url)
        }
        return QrPollData(
            code = d.optInt("code", -1),
            message = d.optString("message", ""),
            url = url,
            refreshToken = d.optString("refresh_token", "")
        )
    }

    suspend fun nav(): NavData {
        val j = getAsync("https://api.bilibili.com/x/web-interface/nav")
        val d = j.optJSONObject("data") ?: JSONObject()
        val wbi = d.optJSONObject("wbi_img")
        if (wbi != null) {
            val ik = WbiSigner.extractKey(wbi.optString("img_url", ""))
            val sk = WbiSigner.extractKey(wbi.optString("sub_url", ""))
            if (ik.isNotEmpty()) imgKey = ik
            if (sk.isNotEmpty()) subKey = sk
        }
        return NavData(
            isLogin = d.optBoolean("isLogin", false),
            uname = d.optString("uname", ""),
            face = d.optString("face", ""),
            mid = d.optLong("mid", 0L),
            vipStatus = d.optInt("vipStatus", 0),
            vipType = d.optInt("vipType", 0),
            imgKey = imgKey,
            subKey = subKey
        )
    }

    suspend fun view(bvid: String): VideoViewData = viewInternal("bvid=$bvid")

    suspend fun viewByAid(aid: Long): VideoViewData = viewInternal("aid=$aid")

    private suspend fun viewInternal(query: String): VideoViewData {
        val j = getAsync("https://api.bilibili.com/x/web-interface/view?$query")
        checkCode(j)
        val d = j.getJSONObject("data")
        val pages = ArrayList<VideoPage>()
        val arr = d.optJSONArray("pages") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val p = arr.getJSONObject(i)
            pages.add(VideoPage(p.optInt("page", i + 1), p.optLong("cid", 0L), p.optString("part", ""), p.optLong("duration", 0L) * 1000L))
        }
        val owner = d.optJSONObject("owner")
        return VideoViewData(
            bvid = d.optString("bvid", query),
            aid = d.optLong("aid", 0L),
            cid = d.optLong("cid", pages.firstOrNull()?.cid ?: 0L),
            title = d.optString("title", ""),
            desc = d.optString("desc", ""),
            pic = d.optString("pic", ""),
            durationMs = d.optLong("duration", 0L) * 1000L,
            ownerName = owner?.optString("name", "") ?: "",
            ownerMid = owner?.optLong("mid", 0L) ?: 0L,
            pages = pages
        )
    }

    suspend fun pgcSeason(epId: Long): PgcData {
        val j = getAsync("https://api.bilibili.com/pgc/view/web/season?ep_id=$epId")
        checkCode(j)
        val d = j.optJSONObject("result") ?: j.optJSONObject("data") ?: JSONObject()
        val eps = ArrayList<Episode>()
        val arr = d.optJSONArray("episodes") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val e = arr.getJSONObject(i)
            val badge = e.optString("badge", "")
            eps.add(
                Episode(
                    epId = e.optLong("ep_id", e.optLong("id", 0L)),
                    aid = e.optLong("aid", 0L),
                    cid = e.optLong("cid", 0L),
                    title = e.optString("title", ""),
                    longTitle = e.optString("long_title", ""),
                    cover = e.optString("cover", ""),
                    durationMs = e.optLong("duration", 0L),
                    badge = badge
                )
            )
        }
        return PgcData(d.optString("title", d.optString("season_title", "")), d.optString("cover", ""), eps)
    }

    suspend fun playUrl(bvid: String, cid: Long, qn: Int, fnval: Int = 4048, fourk: Int = 1, epId: Long = 0L): PlayUrlData {
        if (imgKey.isEmpty() || subKey.isEmpty()) nav()
        val params = linkedMapOf(
            "cid" to cid.toString(),
            "qn" to qn.toString(),
            "fnval" to fnval.toString(),
            "fnver" to "0",
            "fourk" to fourk.toString()
        )
        if (bvid.isNotEmpty()) params["bvid"] = bvid
        if (epId > 0L) params["ep_id"] = epId.toString()
        val query = WbiSigner.sign(params, imgKey, subKey)
        val j = getAsync("https://api.bilibili.com/x/player/wbi/playurl?$query")
        checkCode(j)
        val d = j.getJSONObject("data")
        val accept = ArrayList<Int>()
        d.optJSONArray("accept_quality")?.let { a -> for (i in 0 until a.length()) accept.add(a.optInt(i)) }
        val formats = ArrayList<FormatInfo>()
        d.optJSONArray("support_formats")?.let { a ->
            for (i in 0 until a.length()) {
                val f = a.getJSONObject(i)
                formats.add(FormatInfo(f.optInt("quality"), f.optString("new_description", ""), f.optString("display_desc", "")))
            }
        }
        var dash: DashData? = null
        d.optJSONObject("dash")?.let { dashObj ->
            val videos = parseStreams(dashObj.optJSONArray("video"))
            val audios = parseStreams(dashObj.optJSONArray("audio"))
            dash = DashData(videos, audios, dashObj.optLong("duration", 0L) * 1000L)
        }
        val durl = ArrayList<String>()
        d.optJSONArray("durl")?.let { a ->
            for (i in 0 until a.length()) {
                a.optJSONObject(i)?.optString("url")?.takeIf { it.isNotEmpty() }?.let { durl.add(it) }
            }
        }
        return PlayUrlData(
            quality = d.optInt("quality", 0),
            acceptQuality = accept,
            supportFormats = formats,
            dash = dash,
            durl = durl,
            timelengthMs = d.optLong("timelength", 0L)
        )
    }

    private fun parseStreams(arr: JSONArray?): List<DashStream> {
        val out = ArrayList<DashStream>()
        if (arr == null) return out
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            val seg = s.optJSONObject("SegmentBase")
            val backups = ArrayList<String>()
            s.optJSONArray("backupUrl")?.let { b -> for (j in 0 until b.length()) backups.add(b.optString(j)) }
            out.add(
                DashStream(
                    id = s.optInt("id", 0),
                    baseUrl = s.optString("baseUrl", s.optString("base_url", "")),
                    backupUrls = backups,
                    bandwidth = s.optLong("bandwidth", 0L),
                    codecid = s.optInt("codecid", 0),
                    codecs = s.optString("codecs", ""),
                    width = s.optInt("width", 0),
                    height = s.optInt("height", 0),
                    frameRate = s.optString("frameRate", s.optString("frame_rate", "")),
                    initRange = seg?.optString("Initialization", "") ?: "",
                    indexRange = seg?.optString("indexRange", "") ?: ""
                )
            )
        }
        return out
    }

    /** Resolves b23.tv short link by reading Location header (no auto redirect). */
    suspend fun resolveShort(url: String): String? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Referer", "https://www.bilibili.com/").build()
        val noRedirect = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
        noRedirect.newCall(req).execute().use { resp ->
            resp.header("Location")
        }
    }

    private fun checkCode(j: JSONObject) {
        val code = j.optInt("code", 0)
        if (code != 0) throw ApiException(code, j.optString("message", ""))
    }

    companion object {
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
