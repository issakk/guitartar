package com.guitartar.app.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.guitartar.app.model.TabDocument
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TabPlayer(private val scope: CoroutineScope) {
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionSec = MutableStateFlow(0.0)
    val positionSec: StateFlow<Double> = _positionSec.asStateFlow()

    private val _durationSec = MutableStateFlow(0.0)
    val durationSec: StateFlow<Double> = _durationSec.asStateFlow()

    private var job: Job? = null

    fun play(document: TabDocument) {
        stop()
        if (document.notes.isEmpty()) return
        val pcm = GuitarSynth.render(document)
        if (pcm.isEmpty()) return
        _durationSec.value = pcm.size.toDouble() / GuitarSynth.SAMPLE_RATE
        _positionSec.value = 0.0
        _isPlaying.value = true
        job = scope.launch(Dispatchers.IO) {
            val minBuffer = AudioTrack.getMinBufferSize(
                GuitarSynth.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(GuitarSynth.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuffer * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            try {
                track.play()
                var offset = 0
                val chunk = 2048
                while (isActive && offset < pcm.size) {
                    val written = track.write(pcm, offset, minOf(chunk, pcm.size - offset))
                    if (written <= 0) break
                    offset += written
                    _positionSec.value = track.playbackHeadPosition.toDouble() / GuitarSynth.SAMPLE_RATE
                }
                while (isActive && track.playbackHeadPosition < pcm.size) {
                    _positionSec.value = track.playbackHeadPosition.toDouble() / GuitarSynth.SAMPLE_RATE
                    delay(30)
                }
            } catch (_: Throwable) {
                // Ignore playback failures; the UI state is reset below.
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
            if (isActive) {
                _isPlaying.value = false
                _positionSec.value = 0.0
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _isPlaying.value = false
        _positionSec.value = 0.0
    }
}
