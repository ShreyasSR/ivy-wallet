package com.ivy.data.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.ivy.base.threading.DispatchersProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.math.abs

class Recording(val wav: ByteArray, val seconds: Double, val peak: Int)

/** Records the microphone as 16 kHz mono WAV. The caller must hold RECORD_AUDIO. */
class VoiceRecorder @Inject constructor(
    private val dispatchers: DispatchersProvider
) {
    @Volatile
    private var stopRequested = false

    /** Call before [record], so that a [stop] which comes before it starts isn't lost. */
    fun prepare() {
        stopRequested = false
    }

    fun stop() {
        stopRequested = true
    }

    /** Records until [stop] is called or [MAX_SECONDS] pass. Null if the microphone fails. */
    @SuppressLint("MissingPermission")
    suspend fun record(): Recording? = withContext(dispatchers.io) {
        val minBuffer = AudioRecord.getMinBufferSize(
            RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) return@withContext null
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, CHUNK_SAMPLES * 2)
        )
        try {
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return@withContext null
            recorder.startRecording()

            val pcm = ByteArrayOutputStream()
            val chunk = ShortArray(CHUNK_SAMPLES)
            var samples = 0
            var peak = 0
            while (!stopRequested && samples < RATE * MAX_SECONDS) {
                currentCoroutineContext().ensureActive()
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) return@withContext null
                val bytes = ByteBuffer.allocate(read * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until read) {
                    bytes.putShort(chunk[i])
                    peak = maxOf(peak, abs(chunk[i].toInt()))
                }
                pcm.write(bytes.array())
                samples += read
            }
            Recording(wav(pcm.toByteArray()), samples.toDouble() / RATE, peak)
        } finally {
            recorder.release()
        }
    }

    @Suppress("MagicNumber") // the WAV header
    private fun wav(pcm: ByteArray): ByteArray =
        ByteBuffer.allocate(HEADER_BYTES + pcm.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(HEADER_BYTES - 8 + pcm.size)
            put("WAVEfmt ".toByteArray())
            putInt(16) // size of the format block
            putShort(1) // PCM
            putShort(1) // mono
            putInt(RATE)
            putInt(RATE * 2) // bytes per second
            putShort(2) // bytes per frame
            putShort(16) // bits per sample
            put("data".toByteArray())
            putInt(pcm.size)
            put(pcm)
        }.array()

    companion object {
        const val MAX_SECONDS = 10
        private const val RATE = 16_000
        private const val CHUNK_SAMPLES = 1_600
        private const val HEADER_BYTES = 44
    }
}
