package com.universestudent.ai

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gemini Nano through ML Kit's Prompt API. Everything runs on the phone (AICore); nothing is
 * sent to a server. On phones without Gemini Nano every caller falls back to simpler built-in
 * logic, so [ask] simply returns null there.
 */
object OnDeviceAi {
    enum class State(val label: String) {
        CHECKING("Checking…"),
        READY("Ready: Gemini Nano runs on this phone"),
        DOWNLOADABLE("Available to download"),
        DOWNLOADING("Downloading the on-device model…"),
        UNAVAILABLE("Not supported on this phone, so the basic built-in helper is used"),
    }

    private val model: GenerativeModel? by lazy { runCatching { Generation.getClient() }.getOrNull() }
    private val _state = MutableStateFlow(State.CHECKING)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _progress = MutableStateFlow<Long?>(null)
    /** Bytes downloaded so far while [State.DOWNLOADING]. */
    val progress: StateFlow<Long?> = _progress.asStateFlow()

    suspend fun refresh(): State {
        val m = model ?: return State.UNAVAILABLE.also { _state.value = it }
        val s = runCatching { m.checkStatus() }.getOrNull()
        val st = when (s) {
            FeatureStatus.AVAILABLE -> State.READY
            FeatureStatus.DOWNLOADABLE -> State.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> State.DOWNLOADING
            else -> State.UNAVAILABLE
        }
        _state.value = st
        return st
    }

    fun download(scope: CoroutineScope) {
        val m = model ?: return
        scope.launch {
            _state.value = State.DOWNLOADING
            runCatching {
                m.download().collect { d ->
                    when (d) {
                        is DownloadStatus.DownloadProgress -> _progress.value = d.totalBytesDownloaded
                        is DownloadStatus.DownloadCompleted -> { _state.value = State.READY; _progress.value = null }
                        is DownloadStatus.DownloadFailed -> { _state.value = State.DOWNLOADABLE; _progress.value = null }
                        else -> Unit
                    }
                }
            }.onFailure { refresh() }
        }
    }

    /** One answer from Gemini Nano, or null when it isn't available or takes too long. */
    suspend fun ask(prompt: String, timeoutMs: Long = 20_000): String? {
        val m = model ?: return null
        if (_state.value != State.READY && refresh() != State.READY) return null
        return withTimeoutOrNull(timeoutMs) {
            runCatching { m.generateContent(prompt).candidates.firstOrNull()?.text?.trim() }.getOrNull()
        }?.takeIf { it.isNotBlank() }
    }

    val ready get() = _state.value == State.READY
}
