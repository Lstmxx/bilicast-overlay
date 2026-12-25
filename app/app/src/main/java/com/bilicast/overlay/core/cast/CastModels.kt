package com.bilicast.overlay.core.cast

import com.bilicast.overlay.core.error.AppError

data class CastDevice(
    val id: String,
    val name: String,
    val host: String,
    val location: String,
    val controlUrl: String,
    val renderingControlUrl: String,
    val model: String = ""
)

enum class CastState { Idle, Resolving, Preparing, Playing, Paused, Seeking, Reconnecting, Disconnected, Ended, Error }

enum class PrepStage { FETCH, PREPARE, CONNECT, START }

enum class PanelMode { None, Resolve, Progress, Control, Mini }

enum class BallState { Hidden, Idle, Loading, Casting, Error }

data class PlaybackSnapshot(
    val positionMs: Long,
    val durationMs: Long,
    val transportState: String,
    val volume: Int = -1,
    val muted: Boolean = false
)

data class CastUiState(
    val state: CastState = CastState.Idle,
    val ballState: BallState = BallState.Idle,
    val panelMode: PanelMode = PanelMode.None,
    val target: com.bilicast.overlay.core.media.VideoTarget? = null,
    val selectedPageIndex: Int = 0,
    val qualities: List<com.bilicast.overlay.core.media.QualityOption> = emptyList(),
    val selectedQn: Int = 0,
    val activeQn: Int = 0,
    val devices: List<CastDevice> = emptyList(),
    val selectedDevice: CastDevice? = null,
    val discovering: Boolean = false,
    val resolving: Boolean = false,
    val preparingStage: PrepStage? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Int = 50,
    val muted: Boolean = false,
    val seekable: Boolean = true,
    val seekLocked: Boolean = false,
    val dragging: Boolean = false,
    val dragTargetMs: Long? = null,
    val seeking: Boolean = false,
    val error: AppError? = null,
    val toast: String? = null,
    val clipboardHint: String? = null,
    val stopConfirm: Boolean = false,
    val loginRequired: Boolean = false,
    val lastClipboardText: String? = null
)
