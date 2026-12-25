package com.bilicast.overlay.core.media

sealed interface ParsedLink {
    data class Bvid(val bvid: String) : ParsedLink
    data class Avid(val aid: Long) : ParsedLink
    data class Ep(val epId: Long) : ParsedLink
    data class Short(val url: String) : ParsedLink
    data class FullUrl(val url: String) : ParsedLink
    data object Unsupported : ParsedLink
    data object None : ParsedLink
}

object LinkParser {
    private val urlRegex = Regex("https?://[^\\s，。！？、）)】\\]\"'<>]+", RegexOption.IGNORE_CASE)
    private val bvRegex = Regex("BV[0-9A-Za-z]{10}")
    private val avRegex = Regex("(?:^|[/=])av(\\d+)", RegexOption.IGNORE_CASE)
    private val epRegex = Regex("ep(\\d+)", RegexOption.IGNORE_CASE)
    private val b23Regex = Regex("https?://b23\\.tv/[0-9A-Za-z]+")

    fun parse(rawInput: String?): ParsedLink {
        if (rawInput.isNullOrBlank()) return ParsedLink.None
        val text = rawInput.take(500).trim()
        val urls = urlRegex.findAll(text).map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }.toList()
        for (u in urls) {
            when {
                b23Regex.matches(u) || u.contains("b23.tv") -> return ParsedLink.Short(u)
                u.contains("/bangumi/play/ep") -> epRegex.find(u)?.groupValues?.get(1)?.toLongOrNull()?.let { return ParsedLink.Ep(it) }
                u.contains("bilibili.com/video") || u.contains("bilibili.tv/video") -> {
                    bvRegex.find(u)?.let { return ParsedLink.Bvid(it.value) }
                    avRegex.find(u)?.groupValues?.get(1)?.toLongOrNull()?.let { return ParsedLink.Avid(it) }
                    return ParsedLink.FullUrl(u)
                }
                u.contains("bilibili.com") -> {
                    epRegex.find(u)?.groupValues?.get(1)?.toLongOrNull()?.let { return ParsedLink.Ep(it) }
                    bvRegex.find(u)?.let { return ParsedLink.Bvid(it.value) }
                    return ParsedLink.FullUrl(u)
                }
            }
        }
        bvRegex.find(text)?.let { return ParsedLink.Bvid(it.value) }
        avRegex.find(text)?.groupValues?.get(1)?.toLongOrNull()?.let { return ParsedLink.Avid(it) }
        epRegex.find(text)?.groupValues?.get(1)?.toLongOrNull()?.let { return ParsedLink.Ep(it) }
        return ParsedLink.None
    }
}
