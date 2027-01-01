package com.mutx163.qingyu.platform.ai

import android.content.Context
import android.media.MediaRecorder
import java.io.File

class AiVoiceInput(private val context: Context) : AutoCloseable {
    companion object { private val cleaned = java.util.concurrent.atomic.AtomicBoolean() }
    init {
        if (cleaned.compareAndSet(false, true)) context.cacheDir.listFiles { file -> file.name.startsWith("ai-voice-") && file.extension == "m4a" }?.forEach { it.delete() }
    }
    private var recorder: MediaRecorder? = null
    private var audio: File? = null
    val recording get() = recorder != null

    fun start() {
        check(recorder == null) { "ai_recording_busy" }
        val file = File.createTempFile("ai-voice-", ".m4a", context.cacheDir)
        audio = file
        try {
            val media = MediaRecorder(context)
            recorder = media
            media.setAudioSource(MediaRecorder.AudioSource.MIC)
            media.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            media.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            media.setAudioSamplingRate(44100)
            media.setAudioEncodingBitRate(128000)
            media.setOutputFile(file.absolutePath)
            media.prepare()
            media.start()
        } catch (error: Exception) { close(); throw error }
    }

    fun stop(): File {
        val media = checkNotNull(recorder) { "ai_not_recording" }
        try { media.stop() }
        catch (error: Exception) { audio?.delete(); audio = null; throw error }
        finally { media.release(); recorder = null }
        return checkNotNull(audio).also { audio = null }
    }

    override fun close() {
        recorder?.release()
        recorder = null
        audio?.delete()
        audio = null
    }
}
