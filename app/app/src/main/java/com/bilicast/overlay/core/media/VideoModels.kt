package com.bilicast.overlay.core.media

import com.bilicast.overlay.core.error.ErrorCatalog
import com.bilicast.overlay.core.net.ApiException
import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.core.net.PlayUrlData
import com.bilicast.overlay.core.net.DashStream
import com.bilicast.overlay.core.net.DashData

enum class VideoKind { UGC, PGC }

data class PageItem(val index: Int, val cid: Long, val part: String, val durationMs: Long)
data class EpItem(val epId: Long, val cid: Long, val title: String, val longTitle: String, val durationMs: Long)

data class VideoTarget(
    val kind: VideoKind,
    val bvid: String,
    val aid: Long,
    val cid: Long,
    val epId: Long,
    val title: String,
    val ownerName: String,
    val coverUrl: String,
    val durationMs: Long,
    val pages: List<PageItem>,
    val episodes: List<EpItem>
) {
    fun selectCid(pageIndex: Int = 0): VideoTarget = if (kind == VideoKind.UGC && pages.isNotEmpty()) {
        val p = pages.getOrElse(pageIndex) { pages.first() }
        copy(cid = p.cid, durationMs = if (p.durationMs > 0) p.durationMs else durationMs)
    } else this

    fun selectEp(epId: Long): VideoTarget {
        val e = episodes.firstOrNull { it.epId == epId } ?: return this
        return copy(epId = e.epId, cid = e.cid, aid = 0L, durationMs = e.durationMs, title = "${title} · ${e.title}")
    }
}

class VideoRepository(private val api: BiliApi) {
    private var cache: Pair<String, VideoTarget>? = null

    suspend fun resolve(parsed: ParsedLink): VideoTarget {
        return when (parsed) {
            is ParsedLink.Short -> {
                val loc = api.resolveShort(parsed.url)
                if (loc.isNullOrBlank()) throw ApiException(-404, "短链解析失败")
                resolve(LinkParser.parse(loc))
            }
            is ParsedLink.Bvid -> fromView(api.view(parsed.bvid))
            is ParsedLink.Avid -> fromView(api.viewByAid(parsed.aid))
            is ParsedLink.Ep -> fromPgc(parsed.epId)
            is ParsedLink.FullUrl -> {
                val p = LinkParser.parse(parsed.url)
                if (p is ParsedLink.FullUrl || p is ParsedLink.None) throw ApiException(-400, "暂不支持该类型内容")
                resolve(p)
            }
            else -> throw ApiException(-400, "暂不支持该类型内容")
        }.also { cache = (parsed.toString()) to it }
    }

    fun cached(): VideoTarget? = cache?.second

    private fun fromView(v: com.bilicast.overlay.core.net.VideoViewData): VideoTarget {
        val pages = v.pages.map { PageItem(it.index, it.cid, it.part, it.durationMs) }
        return VideoTarget(
            kind = VideoKind.UGC,
            bvid = v.bvid,
            aid = v.aid,
            cid = v.cid,
            epId = 0L,
            title = v.title,
            ownerName = v.ownerName,
            coverUrl = v.pic,
            durationMs = v.durationMs,
            pages = pages,
            episodes = emptyList()
        )
    }

    private suspend fun fromPgc(epId: Long): VideoTarget {
        val pgc = api.pgcSeason(epId)
        val eps = pgc.episodes.map { EpItem(it.epId, it.cid, it.title, it.longTitle, it.durationMs) }
        val cur = eps.firstOrNull { it.epId == epId } ?: eps.firstOrNull() ?: throw ApiException(-404, "番剧信息不存在")
        return VideoTarget(
            kind = VideoKind.PGC,
            bvid = "",
            aid = 0L,
            cid = cur.cid,
            epId = cur.epId,
            title = "${pgc.title} · ${cur.title}",
            ownerName = "番剧",
            coverUrl = pgc.cover,
            durationMs = cur.durationMs,
            pages = emptyList(),
            episodes = eps
        )
    }
}

data class QualityOption(
    val qn: Int,
    val label: String,
    val available: Boolean,
    val reason: String,
    val isVipOnly: Boolean = false
)

data class StreamBundle(
    val qn: Int,
    val label: String,
    val video: DashStream,
    val audio: DashStream?,
    val durationMs: Long,
    val progressiveUrl: String? = null
)

object QualitySelector {
    private val candidates = listOf(
        116 to "1080P60",
        112 to "1080P+",
        80 to "1080P",
        64 to "720P",
        32 to "480P",
        16 to "360P"
    )
    private val vipQns = setOf(116, 112, 80)

    fun buildOptions(play: PlayUrlData, isVip: Boolean, isLogin: Boolean): List<QualityOption> {
        val dash = play.dash
        return candidates.map { (qn, label) ->
            val avc = dash?.video?.firstOrNull { it.id == qn && it.codecid == 7 }
            val any = dash?.video?.firstOrNull { it.id == qn }
            when {
                avc != null -> QualityOption(qn, label, true, "", isVipOnly = qn in vipQns && isVip)
                any != null -> QualityOption(qn, label, false, "仅 HEVC/AV1 编码，电视兼容性差")
                !isLogin -> QualityOption(qn, label, false, "需登录")
                qn in vipQns && !isVip -> QualityOption(qn, label, false, "需大会员")
                play.acceptQuality.contains(qn) -> QualityOption(qn, label, false, "该视频未提供此清晰度")
                else -> QualityOption(qn, label, false, "该视频未提供此清晰度")
            }
        }
    }

    fun defaultQuality(options: List<QualityOption>): Int = options.firstOrNull { it.available }?.qn ?: 64

    fun select(play: PlayUrlData, qn: Int): StreamBundle {
        val dash: DashData = play.dash ?: throw IllegalStateException("no dash")
        val video = dash.video.firstOrNull { it.id == qn && it.codecid == 7 }
            ?: dash.video.firstOrNull { it.id == qn }
            ?: dash.video.maxByOrNull { it.bandwidth }
            ?: throw IllegalStateException("no video stream")
        val audio = dash.audio.filter { it.codecs.startsWith("mp4a") }.maxByOrNull { it.bandwidth }
            ?: dash.audio.maxByOrNull { it.bandwidth }
        val label = candidates.firstOrNull { it.first == qn }?.second ?: "${qn}"
        return StreamBundle(qn, label, video, audio, if (dash.durationMs > 0) dash.durationMs else play.timelengthMs)
    }
}
