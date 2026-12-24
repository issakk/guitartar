package com.guitartar.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.guitartar.app.audio.AudioRecorder
import com.guitartar.app.audio.PcmDecoder
import com.guitartar.app.model.TabDocument
import com.guitartar.app.playback.TabPlayer
import com.guitartar.app.tab.FretboardAssigner
import com.guitartar.app.tab.TempoEstimator
import com.guitartar.app.transcription.BasicPitchPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AppScreen {
    data object Home : AppScreen
    data object Recording : AppScreen
    data class Analyzing(val progress: Float, val stage: String) : AppScreen
    data class Result(val document: TabDocument) : AppScreen
    data class Error(val message: String, val canRetry: Boolean = true) : AppScreen
}

class GuitarTarViewModel(application: Application) : AndroidViewModel(application) {
    private val _screen = MutableStateFlow<AppScreen>(AppScreen.Home)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _quantize = MutableStateFlow(true)
    val quantize: StateFlow<Boolean> = _quantize.asStateFlow()

    val player = TabPlayer(viewModelScope)
    val isPlaying: StateFlow<Boolean> = player.isPlaying
    val positionSec: StateFlow<Double> = player.positionSec
    val playbackDurationSec: StateFlow<Double> = player.durationSec

    private val recorder = AudioRecorder(viewModelScope)
    val recordingElapsedSec: StateFlow<Double> = recorder.elapsedSec
    val recordingLevel: StateFlow<Float> = recorder.level

    private var lastUri: Uri? = null
    private var analysisJob: Job? = null

    fun updateQuantize(value: Boolean) {
        _quantize.value = value
    }

    fun analyze(uri: Uri, quantize: Boolean) {
        analysisJob?.cancel()
        recorder.cancel()
        player.stop()
        lastUri = uri
        _quantize.value = quantize
        val context = getApplication<Application>()
        launchAnalysis {
            PcmDecoder.decodeToMonoFloat(context, uri, TARGET_SAMPLE_RATE) { progress ->
                _screen.value = AppScreen.Analyzing(0.05f + progress * 0.25f, "解码音频")
            }
        }
    }

    fun startRecording() {
        analysisJob?.cancel()
        player.stop()
        lastUri = null
        _screen.value = AppScreen.Recording
        recorder.start { result ->
            viewModelScope.launch {
                if (_screen.value !is AppScreen.Recording) return@launch
                result.onSuccess { pcm ->
                    if (pcm.isEmpty()) {
                        _screen.value = AppScreen.Error("录音为空，请重试", canRetry = false)
                    } else {
                        launchAnalysis { pcm }
                    }
                }.onFailure { error ->
                    _screen.value = AppScreen.Error(error.message ?: "录音失败", canRetry = false)
                }
            }
        }
    }

    fun stopRecording() {
        recorder.stop()
    }

    fun cancelRecording() {
        recorder.cancel()
        goHome()
    }

    private fun launchAnalysis(decode: suspend () -> FloatArray) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _screen.value = AppScreen.Analyzing(0f, "准备音频")
            try {
                val document = withContext(Dispatchers.Default) {
                    val pcm = decode()
                    if (pcm.isEmpty()) error("音频解码为空，无法分析")
                    analyzeSamples(pcm, _quantize.value)
                }
                _screen.value = AppScreen.Result(document)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _screen.value = AppScreen.Error(t.message ?: "分析失败", canRetry = lastUri != null)
            }
        }
    }

    private fun analyzeSamples(pcm: FloatArray, quantize: Boolean): TabDocument {
        val context = getApplication<Application>()
        _screen.value = AppScreen.Analyzing(0.32f, "加载模型")
        val modelBytes = context.assets.open("nmp.onnx").use { it.readBytes() }
        val transcription = BasicPitchPipeline(modelBytes).use { pipeline ->
            pipeline.transcribe(pcm) { progress ->
                _screen.value = AppScreen.Analyzing(0.35f + progress * 0.5f, "识别音符")
            }
        }
        _screen.value = AppScreen.Analyzing(0.88f, "估计节拍")
        val tempo = TempoEstimator.estimate(
            onsetEnvelope = transcription.onsetEnvelope,
            frameRate = transcription.frameRate,
            firstNoteSec = transcription.notes.minOfOrNull { it.startSec },
        )
        _screen.value = AppScreen.Analyzing(0.93f, "分配弦与品位")
        return FretboardAssigner.assign(
            notes = transcription.notes,
            tempo = tempo,
            quantize = quantize,
            durationSec = transcription.durationSec,
        )
    }

    fun retry() {
        val uri = lastUri ?: return
        analyze(uri, _quantize.value)
    }

    fun goHome() {
        analysisJob?.cancel()
        recorder.cancel()
        player.stop()
        _screen.value = AppScreen.Home
    }

    fun togglePlayback() {
        val doc = (_screen.value as? AppScreen.Result)?.document ?: return
        if (player.isPlaying.value) {
            player.stop()
        } else {
            player.play(doc)
        }
    }

    override fun onCleared() {
        recorder.cancel()
        player.stop()
        super.onCleared()
    }

    private companion object {
        const val TARGET_SAMPLE_RATE = 22050
    }
}
