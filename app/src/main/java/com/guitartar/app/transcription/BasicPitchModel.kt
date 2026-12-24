package com.guitartar.app.transcription

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.nio.FloatBuffer

class BasicPitchModel(modelBytes: ByteArray) : Closeable {
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inputName: String

    init {
        val options = OrtSession.SessionOptions()
        options.setIntraOpNumThreads(4)
        session = env.createSession(modelBytes, options)
        inputName = session.inputNames.first()
    }

    data class Output(
        val note: Array<FloatArray>,
        val onset: Array<FloatArray>,
    )

    @Suppress("UNCHECKED_CAST")
    fun run(window: FloatArray): Output {
        require(window.size == BasicPitchPipeline.WINDOW_SAMPLES) { "window size mismatch" }
        val shape = longArrayOf(1, window.size.toLong(), 1)
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(window), shape)
        try {
            val runResult = session.run(mapOf(inputName to tensor))
            try {
                var note: Array<FloatArray>? = null
                var onset: Array<FloatArray>? = null
                for ((name, value) in runResult) {
                    if (value !is OnnxTensor) continue
                    val batch = value.value as? Array<Array<FloatArray>> ?: continue
                    if (batch.isEmpty()) continue
                    val frames = batch[0]
                    when {
                        name.endsWith(":1") -> note = frames
                        name.endsWith(":2") -> onset = frames
                    }
                }
                val noteFrames = note ?: error("模型未输出 note 张量")
                val onsetFrames = onset ?: error("模型未输出 onset 张量")
                return Output(noteFrames, onsetFrames)
            } finally {
                runResult.close()
            }
        } finally {
            tensor.close()
        }
    }

    override fun close() {
        session.close()
    }
}
