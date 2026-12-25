package com.bilicast.overlay.core.auth

import com.bilicast.overlay.core.error.AppError
import com.bilicast.overlay.core.error.ErrorCatalog
import com.bilicast.overlay.core.net.ApiException
import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.util.Logx
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface AuthState {
    data object Unknown : AuthState
    data object LoggedOut : AuthState
    data class LoggedIn(
        val uname: String,
        val face: String,
        val mid: Long,
        val isVip: Boolean,
        val vipLabel: String
    ) : AuthState
}

enum class QrStatus { IDLE, GENERATING, WAITING, SCANNED, SUCCESS, EXPIRED, ERROR }

data class QrUiState(
    val status: QrStatus = QrStatus.IDLE,
    val qrUrl: String = "",
    val qrKey: String = "",
    val message: String = "",
    val error: AppError? = null,
    val deadlineMs: Long = 0L
)

class AuthRepository(private val api: BiliApi, private val cookies: CookieJarStore) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Unknown)
    val state: StateFlow<AuthState> = _state
    private val _qr = MutableStateFlow(QrUiState())
    val qr: StateFlow<QrUiState> = _qr

    suspend fun refresh(): AuthState {
        return try {
            val nav = api.nav()
            val s = if (nav.isLogin) {
                val vip = nav.vipStatus == 1
                val label = when {
                    !vip -> "非大会员"
                    nav.vipType == 2 -> "年度大会员"
                    else -> "大会员"
                }
                AuthState.LoggedIn(nav.uname, nav.face, nav.mid, vip, label)
            } else {
                AuthState.LoggedOut
            }
            _state.value = s
            s
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logx.e("Auth", "refresh failed", e)
            if (_state.value == AuthState.Unknown) _state.value = AuthState.LoggedOut
            _state.value
        }
    }

    fun isVip(): Boolean = (_state.value as? AuthState.LoggedIn)?.isVip == true
    fun isLoggedIn(): Boolean = _state.value is AuthState.LoggedIn

    suspend fun startQr() {
        _qr.value = QrUiState(status = QrStatus.GENERATING)
        try {
            val g = api.qrGenerate()
            _qr.value = QrUiState(
                status = QrStatus.WAITING,
                qrUrl = g.url,
                qrKey = g.qrKey,
                deadlineMs = System.currentTimeMillis() + 180_000L
            )
        } catch (e: Exception) {
            Logx.e("Auth", "qr generate failed", e)
            _qr.value = QrUiState(status = QrStatus.ERROR, message = "二维码生成失败，请检查网络", error = ErrorCatalog.get(ErrorCatalog.NETWORK))
        }
    }

    /** Poll once; caller loops every 2s. */
    suspend fun pollQr() {
        val cur = _qr.value
        if (cur.status != QrStatus.WAITING && cur.status != QrStatus.SCANNED) return
        if (cur.qrKey.isEmpty()) return
        if (System.currentTimeMillis() > cur.deadlineMs) {
            _qr.value = cur.copy(status = QrStatus.EXPIRED, message = "二维码已过期")
            return
        }
        try {
            val r = api.qrPoll(cur.qrKey)
            when (r.code) {
                86101 -> _qr.value = cur.copy(status = QrStatus.WAITING, message = "请使用 B 站 App 扫码")
                86090 -> _qr.value = cur.copy(status = QrStatus.SCANNED, message = "已扫码，请在手机上确认")
                86038 -> _qr.value = cur.copy(status = QrStatus.EXPIRED, message = "二维码已过期")
                0 -> {
                    _qr.value = cur.copy(status = QrStatus.SUCCESS, message = "登录成功")
                    refresh()
                }
                else -> _qr.value = cur.copy(message = r.message.ifBlank { "等待扫码" })
            }
        } catch (e: Exception) {
            Logx.e("Auth", "qr poll failed", e)
        }
    }

    suspend fun loginWithCookie(raw: String): Boolean {
        cookies.saveRawCookieString(raw)
        val s = refresh()
        return s is AuthState.LoggedIn
    }

    fun logout() {
        cookies.clear()
        _state.value = AuthState.LoggedOut
        _qr.value = QrUiState()
    }
}
