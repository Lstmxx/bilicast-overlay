package com.bilicast.overlay.core.error

data class AppError(
    val code: String,
    val message: String,
    val actions: List<String> = emptyList(),
    val title: String = ""
)

object ErrorCatalog {
    const val NETWORK = "E1001"
    const val NO_TV = "E1002"
    const val FORMAT_UNSUPPORTED = "E1003"
    const val URL_EXPIRED = "E1004"
    const val COPYRIGHT = "E1005"
    const val PAID = "E1006"
    const val NOT_LOGIN = "E1007"
    const val RISK_CONTROL = "E1008"
    const val KILLED = "E1009"
    const val DIFFERENT_NET = "E1010"
    const val FETCH_TIMEOUT = "E1011"
    const val TV_NO_RESPONSE = "E1012"
    const val STORAGE = "E1013"
    const val TV_BUSY = "E1014"
    const val UNKNOWN = "E1999"
    const val SEEK_FAILED = "E2001"
    const val SEEK_LOCKED = "E2002"
    const val NOT_SEEKABLE = "E2003"
    const val DISCONNECTED = "E2004"
    const val UNSUPPORTED_LINK = "E2005"
    const val EMPTY_CLIPBOARD = "E2006"

    private val map = mapOf(
        NETWORK to AppError(NETWORK, "当前没有可用网络", listOf("重试")),
        NO_TV to AppError(NO_TV, "请确认手机和电视连的是同一个 Wi-Fi，且路由器未开启「AP 隔离」", listOf("重新搜索", "手动输入 IP"), "没搜到电视"),
        FORMAT_UNSUPPORTED to AppError(FORMAT_UNSUPPORTED, "这台电视不支持当前的视频格式，已尝试切换为兼容格式", listOf("重试")),
        URL_EXPIRED to AppError(URL_EXPIRED, "播放地址已失效，请重新投屏", listOf("重新投屏")),
        COPYRIGHT to AppError(COPYRIGHT, "该视频受版权或地区限制，无法获取播放地址", listOf("知道了")),
        PAID to AppError(PAID, "该内容需要购买或大会员权益，本工具无法代你获取", listOf("知道了")),
        NOT_LOGIN to AppError(NOT_LOGIN, "登录已过期，请重新扫码登录", listOf("去登录"), "需要登录"),
        RISK_CONTROL to AppError(RISK_CONTROL, "请求被 B 站风控拦截，请稍后再试", listOf("稍后重试")),
        KILLED to AppError(KILLED, "投屏中断了（系统清理了后台），是否重新开始？", listOf("重新开始", "结束")),
        DIFFERENT_NET to AppError(DIFFERENT_NET, "手机与电视不在同一网络，无法投屏", listOf("知道了")),
        FETCH_TIMEOUT to AppError(FETCH_TIMEOUT, "获取播放地址超时", listOf("重试", "降清晰度")),
        TV_NO_RESPONSE to AppError(TV_NO_RESPONSE, "电视没有响应，请确认电视已开机且屏幕未被其他投屏占用", listOf("重试", "换设备")),
        STORAGE to AppError(STORAGE, "手机存储空间不足，无法准备播放", listOf("知道了")),
        TV_BUSY to AppError(TV_BUSY, "电视正在被其他设备使用，请先停止后再投", listOf("重试")),
        UNKNOWN to AppError(UNKNOWN, "出了问题：未知异常（错误码 E1999）", listOf("重试", "复制错误码")),
        SEEK_FAILED to AppError(SEEK_FAILED, "电视无响应，已恢复到原进度", listOf("重试", "知道了"), "无法跳转"),
        SEEK_LOCKED to AppError(SEEK_LOCKED, "该内容暂不支持跳转，可试试快退/快进 10 秒", listOf("知道了"), "不支持拖动进度"),
        NOT_SEEKABLE to AppError(NOT_SEEKABLE, "该内容不支持拖动进度", listOf("知道了")),
        DISCONNECTED to AppError(DISCONNECTED, "电视可能已停止播放。重连后会自动恢复到原来的进度。", listOf("重连", "重新投屏"), "连接已断开"),
        UNSUPPORTED_LINK to AppError(UNSUPPORTED_LINK, "暂不支持该类型内容（仅支持视频/番剧）", listOf("知道了")),
        EMPTY_CLIPBOARD to AppError(EMPTY_CLIPBOARD, "请先在 B 站「分享 → 复制链接」，或手动粘贴链接", listOf("手动粘贴链接"), "没找到 B 站链接")
    )

    fun get(code: String): AppError = map[code] ?: UNKNOWN_ERR
    val UNKNOWN_ERR = AppError(UNKNOWN, "出了问题：未知异常（错误码 E1999）", listOf("重试", "复制错误码"))

    fun fromCode(code: Int, message: String?): AppError = when (code) {
        -101 -> map.getValue(NOT_LOGIN)
        -403, -352, -412 -> map.getValue(RISK_CONTROL)
        -404 -> map.getValue(COPYRIGHT)
        -10403, 87007, 87008 -> map.getValue(PAID)
        else -> AppError(UNKNOWN, "出了问题：${message ?: "服务返回异常"}（错误码 $code）", listOf("重试"))
    }
}
