package com.yasinjahantigh.logarhythm.data.download

import com.yasinjahantigh.logarhythm.domain.model.DownloadErrorKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface YtdlpUpdateState {
    data object Idle : YtdlpUpdateState
    data object Updating : YtdlpUpdateState
    data class Ready(val version: String) : YtdlpUpdateState
    data class UpToDate(val version: String?) : YtdlpUpdateState
    data class Failed(val kind: DownloadErrorKind) : YtdlpUpdateState
    data class RolledBack(val kind: DownloadErrorKind) : YtdlpUpdateState
}

/**
 * We Listen! removed the embedded yt-dlp/YouTube downloader from the APK.
 * This shim preserves the existing UI/state contract while never starting
 * a Python/FFmpeg runtime or touching the network.
 */
@Singleton
class YtDlpRuntime @Inject constructor() {

    private val _updateState = MutableStateFlow<YtdlpUpdateState>(YtdlpUpdateState.Idle)
    val updateState: StateFlow<YtdlpUpdateState> = _updateState.asStateFlow()

    private val _version = MutableStateFlow<String?>(null)
    val version: StateFlow<String?> = _version.asStateFlow()

    suspend fun ensureReady() = Unit

    suspend fun currentVersion(): String? = null

    suspend fun updateAndVerify(): YtdlpUpdateState {
        _updateState.value = YtdlpUpdateState.Failed(DownloadErrorKind.RUNTIME)
        return _updateState.value
    }
}
