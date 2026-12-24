package com.guitartar.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

class AudioRecorder(private val scope: CoroutineScope) {
    private val _elapsedSec = MutableStateFlow(0.0)
    val elapsedSec: StateFlow<Double> = _elapsedSec.asStateFlow()

    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private var job: Job? = null
    private var record: AudioRecord? = null
    private var stopRequested = false
    private var startedAtNs = 0L
    private var generation = 0

    @SuppressLint("MissingPermission")
    fun start(onFinished: (Result<FloatArray>) -> Unit) {
        cancel()
        stopRequested = false
        _elapsedSec.value = 0.0
        _level.value = 0f
        val myGeneration = ++generation

        job = scope.launch(Dispatchers.IO) {
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuffer <= 0) {
                if (myGeneration == generation) _level.value = 0f
                onFinished(Result.failure(IllegalStateException("设备不支持麦克风录音")))
                return@launch
            }
            val audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, 4096) * 2,
            )
            var result: Result<FloatArray> = Result.failure(IllegalStateException("录音失败"))
            try {
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    result = Result.failure(IllegalStateException("无法初始化麦克风，请检查权限或设备占用"))
                } else {
                    record = audioRecord
                    audioRecord.startRecording()
                    startedAtNs = System.nanoTime()
                    val chunks = ArrayList<ShortArray>()
                    val buffer = ShortArray(maxOf(minBuffer / 2, 1024).coerceAtMost(8192))
                    while (isActive && !stopRequested) {
                        val read = audioRecord.read(buffer, 0, buffer.size)
                        if (read > 0) {
                            chunks.add(buffer.copyOf(read))
                            var peak = 0f
                            for (i in 0 until read) {
                                val v = abs(buffer[i].toInt()).toFloat() / 32768f
                                if (v > peak) peak = v
                            }
                            if (myGeneration == generation) {
                                _level.value = peak
                                _elapsedSec.value = (System.nanoTime() - startedAtNs) / 1_000_000_000.0
                            }
                        } else if (read < 0) {
                            result = Result.failure(IllegalStateException("麦克风读取失败（错误码 $read）"))
                            break
                        }
                    }
                    if (stopRequested) {
                        if (chunks.isEmpty()) {
                            result = Result.failure(IllegalStateException("录音太短，请弹奏至少 3 秒后再停止"))
                        } else {
                            val total = chunks.sumOf { it.size }
                            val pcm = FloatArray(total)
                            var offset = 0
                            for (chunk in chunks) {
                                for (i in chunk.indices) {
                                    pcm[offset++] = chunk[i] / 32768f
                                }
                            }
                            result = if (pcm.size >= MIN_SAMPLES) {
                                Result.success(pcm)
                            } else {
                                Result.failure(IllegalStateException("录音太短，请弹奏至少 3 秒后再停止"))
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                result = Result.failure(t)
            } finally {
                if (record === audioRecord) record = null
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
                if (myGeneration == generation) {
                    _level.value = 0f
                }
            }
            if (isActive && myGeneration == generation) {
                onFinished(result)
            }
        }
    }

    fun stop() {
        stopRequested = true
        runCatching { record?.stop() }
    }

    fun cancel() {
        generation++
        stopRequested = true
        job?.cancel()
        job = null
        runCatching { record?.stop() }
        record = null
        _elapsedSec.value = 0.0
        _level.value = 0f
    }

    private companion object {
        const val SAMPLE_RATE = 22050
        const val MIN_SAMPLES = SAMPLE_RATE * 2 // ~2 seconds minimum
    }
}
