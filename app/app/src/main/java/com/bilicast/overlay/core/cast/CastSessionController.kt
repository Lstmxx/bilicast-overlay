package com.bilicast.overlay.core.cast

import com.bilicast.overlay.core.auth.AuthRepository
import com.bilicast.overlay.core.error.AppError
import com.bilicast.overlay.core.error.ErrorCatalog
import com.bilicast.overlay.core.media.LinkParser
import com.bilicast.overlay.core.media.ParsedLink
import com.bilicast.overlay.core.media.QualitySelector
import com.bilicast.overlay.core.media.StreamBundle
import com.bilicast.overlay.core.media.VideoRepository
import com.bilicast.overlay.core.media.VideoTarget
import com.bilicast.overlay.core.net.ApiException
import com.bilicast.overlay.core.net.BiliApi
import com.bilicast.overlay.core.net.DashStream
import com.bilicast.overlay.core.net.PlayUrlData
import com.bilicast.overlay.core.relay.RelayManager
import com.bilicast.overlay.core.relay.RelaySession
import com.bilicast.overlay.data.SettingsStore
import com.bilicast.overlay.util.Logx
import com.bilicast.overlay.util.NetUtils
import com.bilicast.overlay.util.TimeFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

class CastSessionController(
    private val api: BiliApi,
    private val auth: AuthRepository,
    private val videoRepo: VideoRepository,
    private val dlna: DlnaController,
    private val relay: RelayManager,
    private val settings: SettingsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _ui = MutableStateFlow(CastUiState())
    val ui: StateFlow<CastUiState> = _ui

    private var playData: PlayUrlData? = null
    private var playKey: String = ""
    private var relaySession: RelaySession? = null
    private var pollJob: Job? = null
    private var prevState: CastState = CastState.Playing
    private var seekFromMs = 0L
    private var seekTargetMs = 0L
    private var seekStartAt = 0L
    private var consecutiveSeekFailures = 0
    private var consecutivePollFailures = 0
    private var seekLocked = false
    private var volumeBeforeMute = 50
    private var busy = false

    // ---------- Panel ----------
    fun openResolvePanel() {
        _ui.update { it.copy(panelMode = PanelMode.Resolve, stopConfirm = false, error = null) }
    }

    fun openControlPanel() {
        val s = _ui.value
        if (s.state == CastState.Idle) return
        _ui.update { it.copy(panelMode = PanelMode.Control, stopConfirm = false) }
    }

    fun minimize() {
        _ui.update { s ->
            s.copy(
                panelMode = PanelMode.Mini, stopConfirm = false,
                error = if (s.error?.code == ErrorCatalog.SEEK_FAILED) null else s.error
            )
        }
    }

    fun expandControl() {
        val s = _ui.value
        if (s.state == CastState.Idle) return
        _ui.update { it.copy(panelMode = PanelMode.Control) }
    }

    fun closePanel() {
        _ui.update { it.copy(panelMode = PanelMode.None, stopConfirm = false) }
    }

    fun dismissError() {
        _ui.update { it.copy(error = null) }
    }

    fun clearToast() {
        _ui.update { it.copy(toast = null) }
    }

    fun showToast(msg: String) {
        _ui.update { it.copy(toast = msg) }
    }

    private fun effectiveQn(): Int {
        val st = _ui.value
        return if (st.selectedQn == 0) st.qualities.firstOrNull { it.available }?.qn ?: 64 else st.selectedQn
    }

    // ---------- Resolve ----------
    fun resolveFromText(text: String?) {
        scope.launch {
            _ui.update { it.copy(panelMode = PanelMode.Resolve, resolving = true, ballState = BallState.Loading, error = null, stopConfirm = false) }
            val link = LinkParser.parse(text)
            if (link is ParsedLink.None) {
                _ui.update { it.copy(resolving = false, ballState = BallState.Idle, error = ErrorCatalog.get(ErrorCatalog.EMPTY_CLIPBOARD)) }
                return@launch
            }
            try {
                val t = videoRepo.resolve(link)
                _ui.update { it.copy(target = t, selectedPageIndex = 0, qualities = emptyList(), selectedQn = settings.defaultQuality) }
                fetchAndApply(t, settings.defaultQuality)
                settings.addHistory(t.title, t.bvid.ifEmpty { "ep${t.epId}" })
                _ui.update { it.copy(resolving = false, ballState = BallState.Idle, error = null, loginRequired = !auth.isLoggedIn(), durationMs = t.durationMs) }
                if (_ui.value.devices.isEmpty()) refreshDevices()
            } catch (e: Exception) {
                Logx.e("Cast", "resolve failed", e)
                val err = mapError(e)
                _ui.update { it.copy(resolving = false, ballState = BallState.Idle, error = err, loginRequired = err.code == ErrorCatalog.NOT_LOGIN) }
            }
        }
    }

    private suspend fun fetchAndApply(t: VideoTarget, qnHint: Int) {
        val p = api.playUrl(t.bvid, t.cid, 116, epId = t.epId)
        playData = p
        playKey = "${t.bvid}:${t.cid}:${qnHint}"
        val opts = QualitySelector.buildOptions(p, auth.isVip(), auth.isLoggedIn())
        val defQn = when {
            settings.defaultQuality == 0 -> 0
            else -> opts.firstOrNull { it.available && it.qn == settings.defaultQuality }?.qn ?: 0
        }
        _ui.update { it.copy(target = t, qualities = opts, selectedQn = defQn) }
    }

    fun selectQuality(qn: Int) {
        _ui.update { it.copy(selectedQn = qn) }
        if (qn > 0) settings.lastQuality = qn
    }

    fun selectPage(index: Int) {
        scope.launch {
            val t = _ui.value.target ?: return@launch
            if (t.kind != com.bilicast.overlay.core.media.VideoKind.UGC) return@launch
            val nt = t.selectCid(index)
            _ui.update { it.copy(target = nt, selectedPageIndex = index, resolving = true, error = null) }
            try {
                playData = null
                fetchAndApply(nt, _ui.value.selectedQn)
                _ui.update { it.copy(resolving = false) }
            } catch (e: Exception) {
                _ui.update { it.copy(resolving = false, error = mapError(e)) }
            }
        }
    }

    fun selectEpisode(epId: Long) {
        scope.launch {
            val t = _ui.value.target ?: return@launch
            val nt = t.selectEp(epId)
            _ui.update { it.copy(target = nt, resolving = true, error = null) }
            try {
                playData = null
                fetchAndApply(nt, _ui.value.selectedQn)
                _ui.update { it.copy(resolving = false) }
            } catch (e: Exception) {
                _ui.update { it.copy(resolving = false, error = mapError(e)) }
            }
        }
    }

    // ---------- Devices ----------
    fun refreshDevices() {
        scope.launch {
            _ui.update { it.copy(discovering = true, error = null) }
            try {
                val found = dlna.discover()
                _ui.update { s ->
                    val merged = LinkedHashMap<String, CastDevice>()
                    s.devices.forEach { merged[it.id] = it }
                    found.forEach { merged[it.id] = it }
                    val list = merged.values.toList()
                    val sel = s.selectedDevice ?: list.firstOrNull { it.location == settings.lastDeviceLocation } ?: list.firstOrNull()
                    s.copy(devices = list, selectedDevice = sel, discovering = false, error = if (list.isEmpty() && s.target != null) ErrorCatalog.get(ErrorCatalog.NO_TV) else s.error)
                }
            } catch (e: Exception) {
                _ui.update { it.copy(discovering = false, error = mapError(e)) }
            }
        }
    }

    fun addManualDevice(input: String) {
        scope.launch {
            _ui.update { it.copy(discovering = true, error = null) }
            try {
                val dev = dlna.manual(input)
                if (dev == null) {
                    _ui.update { it.copy(discovering = false, error = ErrorCatalog.get(ErrorCatalog.NO_TV)) }
                } else {
                    _ui.update { s ->
                        val list = s.devices.filter { it.id != dev.id } + dev
                        s.copy(devices = list, selectedDevice = dev, discovering = false, error = null)
                    }
                }
            } catch (e: Exception) {
                _ui.update { it.copy(discovering = false, error = mapError(e)) }
            }
        }
    }

    fun selectDevice(dev: CastDevice) {
        _ui.update { it.copy(selectedDevice = dev) }
    }

    // ---------- Cast ----------
    fun startCast() {
        scope.launch { startCastInternal(null) }
    }

    fun reconnect() {
        scope.launch {
            val st = _ui.value
            if (st.state != CastState.Disconnected && st.state != CastState.Error) return@launch
            _ui.update { it.copy(state = CastState.Reconnecting, ballState = BallState.Loading, error = null) }
            startCastInternal(st.positionMs)
        }
    }

    fun retry() {
        scope.launch {
            _ui.update { it.copy(error = null) }
            startCastInternal(null)
        }
    }

    private suspend fun startCastInternal(resumeAtMs: Long?) {
        if (busy) return
        val st = _ui.value
        val target = st.target ?: return
        val device = st.selectedDevice ?: run {
            _ui.update { it.copy(error = ErrorCatalog.get(ErrorCatalog.NO_TV)) }
            return
        }
        if (st.state != CastState.Idle && st.state != CastState.Error && st.state != CastState.Ended &&
            st.state != CastState.Disconnected && st.state != CastState.Reconnecting
        ) return
        busy = true
        try {
            pollJob?.cancel()
            relaySession?.let { relay.remove(it) }
            relaySession = null
            consecutiveSeekFailures = 0
            consecutivePollFailures = 0
            seekLocked = false
            _ui.update {
                it.copy(
                    state = CastState.Preparing, panelMode = PanelMode.Progress, ballState = BallState.Loading,
                    preparingStage = PrepStage.FETCH, error = null, seeking = false, seekLocked = false,
                    positionMs = resumeAtMs ?: 0L, stopConfirm = false
                )
            }
            // FETCH
            val qn = effectiveQn()
            var p = playData
            if (p == null) {
                p = api.playUrl(target.bvid, target.cid, 116, epId = target.epId)
                playData = p
            }
            val bundle = buildBundle(p, qn)
            // PREPARE
            _ui.update { it.copy(preparingStage = PrepStage.PREPARE) }
            relay.ensureStarted()
            val session = relay.create(bundle)
            relaySession = session
            if (!session.isProgressive) session.prepare()
            val ip = NetUtils.localIpv4() ?: throw IllegalStateException("手机未连接 Wi-Fi，无法中转投屏")
            val mime = if (session.isProgressive) "video/mp4" else "application/vnd.apple.mpegurl"
            val url = if (session.isProgressive) {
                "http://$ip:${relay.port}/s/${session.token}/video.mp4"
            } else {
                "http://$ip:${relay.port}/s/${session.token}/index.m3u8"
            }
            Logx.i("Cast", "relay url=$url progressive=${session.isProgressive}")
            // CONNECT
            _ui.update { it.copy(preparingStage = PrepStage.CONNECT, durationMs = if (session.durationMs > 0) session.durationMs else bundle.durationMs) }
            dlna.setUri(device, url, target.title, mime)
            // START
            _ui.update { it.copy(preparingStage = PrepStage.START) }
            dlna.play(device)
            delay(600)
            val vol = try { dlna.getVolume(device) } catch (_: Exception) { 50 }
            val dur = if (session.durationMs > 0) session.durationMs else bundle.durationMs
            if (resumeAtMs != null && resumeAtMs > 1000) {
                try { dlna.seek(device, TimeFormat.dlnaTime(resumeAtMs)) } catch (_: Exception) {}
            }
            _ui.update {
                it.copy(
                    state = CastState.Playing, panelMode = PanelMode.Control, ballState = BallState.Casting,
                    preparingStage = null, positionMs = resumeAtMs ?: 0L, durationMs = dur,
                    volume = vol, muted = false, error = null, seeking = false, seekable = true,
                    dragTargetMs = null, dragging = false, activeQn = qn
                )
            }
            settings.bumpStat("cast_success")
            settings.lastQuality = qn
            settings.lastDeviceLocation = device.location
            settings.lastDeviceName = device.name
            startPolling()
        } catch (e: Exception) {
            Logx.e("Cast", "startCast failed", e)
            relaySession?.let { relay.remove(it) }
            relaySession = null
            val err = mapError(e)
            _ui.update { it.copy(state = CastState.Error, ballState = BallState.Error, error = err, preparingStage = null, panelMode = PanelMode.Progress) }
        } finally {
            busy = false
        }
    }

    private fun buildBundle(p: PlayUrlData, qn: Int): StreamBundle {
        val dash = p.dash
        if (dash == null || dash.video.isEmpty()) {
            val durl = p.durl.firstOrNull() ?: throw ApiException(-404, "未获取到可用播放地址")
            val dummy = DashStream(qn, "", emptyList(), 0, 7, "avc1", 0, 0, "", "", "")
            return StreamBundle(qn, "$qn", dummy, null, p.timelengthMs, progressiveUrl = durl)
        }
        return QualitySelector.select(p, qn)
    }

    // ---------- Control ----------
    fun togglePlayPause() {
        scope.launch {
            val st = _ui.value
            val dev = st.selectedDevice ?: return@launch
            when (st.state) {
                CastState.Playing -> {
                    _ui.update { it.copy(state = CastState.Paused) }
                    try {
                        dlna.pause(dev)
                        settings.bumpStat("pause")
                    } catch (e: Exception) {
                        _ui.update { it.copy(state = CastState.Playing, error = ErrorCatalog.get(ErrorCatalog.TV_NO_RESPONSE)) }
                    }
                }
                CastState.Paused -> {
                    _ui.update { it.copy(state = CastState.Playing) }
                    try {
                        dlna.play(dev)
                    } catch (e: Exception) {
                        _ui.update { it.copy(state = CastState.Paused, error = ErrorCatalog.get(ErrorCatalog.TV_NO_RESPONSE)) }
                    }
                }
                else -> {}
            }
        }
    }

    fun seekTo(targetMs: Long) {
        scope.launch {
            val st = _ui.value
            val dev = st.selectedDevice ?: return@launch
            if (st.state != CastState.Playing && st.state != CastState.Paused) return@launch
            if (seekLocked) {
                _ui.update { it.copy(dragging = false, dragTargetMs = null, toast = "该内容暂不支持跳转，可试试快退/快进 10 秒") }
                return@launch
            }
            if (!st.seekable) {
                _ui.update { it.copy(error = ErrorCatalog.get(ErrorCatalog.NOT_SEEKABLE), dragging = false, dragTargetMs = null) }
                return@launch
            }
            val clamped = targetMs.coerceIn(0L, max(st.durationMs - 1000L, 0L))
            seekFromMs = st.positionMs
            seekTargetMs = clamped
            seekStartAt = System.currentTimeMillis()
            prevState = st.state
            _ui.update { it.copy(state = CastState.Seeking, seeking = true, positionMs = clamped, dragging = false, dragTargetMs = null, error = null) }
            try {
                dlna.seek(dev, TimeFormat.dlnaTime(clamped))
            } catch (e: Exception) {
                Logx.e("Cast", "seek failed immediately", e)
                consecutiveSeekFailures++
                val locked = consecutiveSeekFailures >= 2
                if (locked) seekLocked = true
                val err = if (locked) null
                else AppError(ErrorCatalog.SEEK_FAILED, "电视无响应，已恢复到 ${TimeFormat.mmss(seekFromMs)}", listOf("重试", "知道了"), "无法跳转")
                _ui.update { it.copy(state = prevState, seeking = false, positionMs = seekFromMs, seekLocked = seekLocked, error = err, toast = if (locked) "该内容暂不支持跳转，可试试快退/快进 10 秒" else it.toast) }
            }
        }
    }

    fun skip(deltaMs: Long) {
        val st = _ui.value
        if (st.state != CastState.Playing && st.state != CastState.Paused) return
        if (seekLocked) {
            _ui.update { it.copy(toast = "该内容暂不支持跳转，可试试快退/快进 10 秒") }
            return
        }
        seekTo(st.positionMs + deltaMs)
    }

    fun setDragging(dragging: Boolean, targetMs: Long?) {
        _ui.update { it.copy(dragging = dragging, dragTargetMs = targetMs) }
    }

    fun setVolume(v: Int) {
        val vol = v.coerceIn(0, 100)
        scope.launch {
            val st = _ui.value
            val dev = st.selectedDevice ?: return@launch
            val old = st.volume
            _ui.update { it.copy(volume = vol, muted = false) }
            try {
                dlna.setVolume(dev, vol)
                if (st.muted) dlna.setMute(dev, false)
            } catch (e: Exception) {
                _ui.update { it.copy(volume = old, error = ErrorCatalog.get(ErrorCatalog.TV_NO_RESPONSE)) }
            }
        }
    }

    fun toggleMute() {
        scope.launch {
            val st = _ui.value
            val dev = st.selectedDevice ?: return@launch
            val targetMute = !st.muted
            if (targetMute) {
                volumeBeforeMute = if (st.volume > 0) st.volume else 50
                _ui.update { it.copy(muted = true, volume = 0) }
            } else {
                _ui.update { it.copy(muted = false, volume = volumeBeforeMute) }
            }
            try {
                dlna.setMute(dev, targetMute)
                if (!targetMute) dlna.setVolume(dev, volumeBeforeMute)
            } catch (e: Exception) {
                _ui.update { it.copy(muted = st.muted, volume = st.volume, error = ErrorCatalog.get(ErrorCatalog.TV_NO_RESPONSE)) }
            }
        }
    }

    fun requestStop() {
        _ui.update {
            if (it.panelMode == PanelMode.Mini) it.copy(panelMode = PanelMode.Control, stopConfirm = true)
            else it.copy(stopConfirm = true)
        }
    }

    fun cancelStop() {
        _ui.update { it.copy(stopConfirm = false) }
    }

    fun confirmStop() {
        scope.launch { doStop() }
    }

    private suspend fun doStop() {
        pollJob?.cancel()
        pollJob = null
        val dev = _ui.value.selectedDevice
        if (dev != null) {
            try { dlna.stop(dev) } catch (e: Exception) { Logx.e("Cast", "stop failed", e) }
        }
        relaySession?.let { relay.remove(it) }
        relaySession = null
        playData = null
        playKey = ""
        settings.bumpStat("cast_stop")
        _ui.update {
            CastUiState(
                state = CastState.Idle, ballState = BallState.Idle, panelMode = PanelMode.None,
                devices = it.devices, selectedDevice = it.selectedDevice, toast = "已停止",
                volume = it.volume
            )
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(1500)
                val st = _ui.value
                val dev = st.selectedDevice ?: continue
                if (st.state == CastState.Idle || st.state == CastState.Ended) continue
                try {
                    val (pos, dur, trRaw) = dlna.positionInfo(dev)
                    val tr = trRaw.ifBlank { dlna.transportState(dev) }
                    consecutivePollFailures = 0
                    handlePoll(pos, dur, tr)
                } catch (e: Exception) {
                    consecutivePollFailures++
                    if (consecutivePollFailures >= 3) {
                        _ui.update { s ->
                            if (s.state == CastState.Playing || s.state == CastState.Paused || s.state == CastState.Seeking) {
                                s.copy(state = CastState.Disconnected, ballState = BallState.Error, seeking = false, error = ErrorCatalog.get(ErrorCatalog.DISCONNECTED))
                            } else s
                        }
                    }
                }
            }
        }
    }

    private fun handlePoll(pos: Long, dur: Long, transport: String) {
        val st = _ui.value
        val tr = transport.uppercase()
        when (st.state) {
            CastState.Seeking -> {
                val elapsed = System.currentTimeMillis() - seekStartAt
                if (abs(pos - seekTargetMs) <= 2500L) {
                    consecutiveSeekFailures = 0
                    settings.bumpStat("seek_success")
                    val nextState = if (tr.contains("PAUSED")) CastState.Paused else CastState.Playing
                    _ui.update {
                        it.copy(
                            state = nextState, seeking = false, positionMs = pos,
                            durationMs = if (dur > 0) dur else it.durationMs,
                            toast = "已跳转到 ${TimeFormat.hhmmss(pos)}", error = null
                        )
                    }
                } else if (elapsed > 2600L) {
                    consecutiveSeekFailures++
                    val locked = consecutiveSeekFailures >= 2
                    if (locked) seekLocked = true
                    settings.bumpStat("seek_fail")
                    val err = if (locked) null
                    else AppError(ErrorCatalog.SEEK_FAILED, "电视无响应，已恢复到 ${TimeFormat.mmss(seekFromMs)}", listOf("重试", "知道了"), "无法跳转")
                    _ui.update {
                        it.copy(
                            state = prevState, seeking = false, positionMs = seekFromMs,
                            seekLocked = seekLocked, error = err,
                            toast = if (locked) "该内容暂不支持跳转，可试试快退/快进 10 秒" else it.toast
                        )
                    }
                }
            }
            CastState.Disconnected -> {
                // keep state; user triggers reconnect
            }
            CastState.Reconnecting -> {
                _ui.update { it.copy(state = CastState.Playing, ballState = BallState.Casting, error = null, positionMs = pos) }
            }
            CastState.Playing, CastState.Paused -> {
                val duration = if (dur > 0) dur else st.durationMs
                var nextState = st.state
                if (tr.contains("STOPPED") && st.state == CastState.Playing && duration > 0 && pos >= duration - 2500L) {
                    nextState = CastState.Ended
                    settings.bumpStat("cast_complete")
                } else if (tr.contains("PAUSED") && st.state == CastState.Playing) {
                    nextState = CastState.Paused
                } else if (tr.contains("PLAYING") && st.state == CastState.Paused) {
                    nextState = CastState.Playing
                }
                _ui.update {
                    it.copy(
                        state = nextState, positionMs = pos, durationMs = duration,
                        ballState = if (nextState == CastState.Ended) BallState.Casting else it.ballState,
                        toast = if (nextState == CastState.Ended) "播放结束" else it.toast
                    )
                }
            }
            else -> {}
        }
    }

    private fun mapError(e: Exception): AppError {
        return when (e) {
            is ApiException -> when (e.apiCode) {
                -101 -> ErrorCatalog.get(ErrorCatalog.NOT_LOGIN)
                -404 -> ErrorCatalog.get(ErrorCatalog.COPYRIGHT)
                -400 -> ErrorCatalog.get(ErrorCatalog.UNSUPPORTED_LINK)
                -403, -352, -412 -> ErrorCatalog.get(ErrorCatalog.RISK_CONTROL)
                -10403, 87007, 87008 -> ErrorCatalog.get(ErrorCatalog.PAID)
                else -> ErrorCatalog.fromCode(e.apiCode, e.message)
            }
            is java.io.IOException -> ErrorCatalog.get(ErrorCatalog.NETWORK)
            else -> {
                val msg = e.message ?: ""
                if (msg.contains("Wi-Fi") || msg.contains("local ip")) ErrorCatalog.get(ErrorCatalog.DIFFERENT_NET)
                else AppError(ErrorCatalog.UNKNOWN, "出了问题：${msg.ifBlank { "未知异常" }}（错误码 E1999）", listOf("重试"))
            }
        }
    }

    fun release() {
        pollJob?.cancel()
        relaySession?.let { relay.remove(it) }
        relaySession = null
    }
}
