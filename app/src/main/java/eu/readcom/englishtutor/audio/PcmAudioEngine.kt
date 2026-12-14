package eu.readcom.englishtutor.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Obousměrný PCM audio engine pro Gemini Live API:
 * - Záznam: 16 kHz, 16-bit PCM mono (s HW AcousticEchoCanceler + NoiseSuppressor pro kabinu auta)
 * - Přehrávání: 24 kHz, 16-bit PCM mono s podporou okamžitého přerušení (barge-in flush)
 */
class PcmAudioEngine {

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null

    private var recordJob: Job? = null
    private var playbackJob: Job? = null

    private val playbackQueue = LinkedBlockingQueue<ByteArray>()
    private val isMuted = AtomicBoolean(false)
    private val isRunning = AtomicBoolean(false)

    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope, onAudioChunk: (ByteArray) -> Unit) {
        if (isRunning.getAndSet(true)) return

        // 1. Inicializace nahrávání (16 kHz PCM)
        val minRecBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val recBufSize = maxOf(minRecBuf * 2, INPUT_CHUNK_BYTES * 4)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            recBufSize
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            isRunning.set(false)
            throw IllegalStateException("AudioRecord se nepodařilo inicializovat (chybí oprávnění nebo je mikrofon obsazen).")
        }
        audioRecord = recorder

        // HW potlačení ozvěny a šumu (kritické při jízdě v autě)
        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                enabled = true
            }
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                enabled = true
            }
        }

        // 2. Inicializace přehrávání (24 kHz PCM)
        val minPlayBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(OUTPUT_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minPlayBuf * 2, 16384))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            stop()
            throw IllegalStateException("AudioTrack se nepodařilo inicializovat.")
        }
        audioTrack = track
        track.play()

        // 3. Vlákno přehrávání
        playbackJob = scope.launch(Dispatchers.IO) {
            while (isActive && isRunning.get()) {
                try {
                    val chunk = playbackQueue.take()
                    if (chunk.isNotEmpty() && isRunning.get()) {
                        track.write(chunk, 0, chunk.size)
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (e: Exception) {
                    Log.e(TAG, "Playback error", e)
                }
            }
        }

        // 4. Vlákno nahrávání (~100 ms bloky = 3200 B při 16 kHz / 16-bit)
        recorder.startRecording()
        recordJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(INPUT_CHUNK_BYTES)
            while (isActive && isRunning.get()) {
                try {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0 && !isMuted.get()) {
                        onAudioChunk(buffer.copyOf(read))
                    } else if (read < 0) {
                        break
                    }
                } catch (e: Exception) {
                    if (isRunning.get()) {
                        Log.e(TAG, "Record error", e)
                    }
                    break
                }
            }
        }
        Log.i(TAG, "PCM Audio Engine started (in=16kHz, out=24kHz)")
    }

    fun enqueuePlayback(pcm24kBytes: ByteArray) {
        if (isRunning.get()) {
            playbackQueue.offer(pcm24kBytes)
        }
    }

    /** Okamžitě utne přehrávání AI při přerušení uživatelem (barge-in). */
    fun flushPlayback() {
        playbackQueue.clear()
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.play()
        } catch (e: Exception) {
            Log.w(TAG, "Flush playback warning", e)
        }
    }

    fun setMuted(muted: Boolean) {
        isMuted.set(muted)
    }

    fun stop() {
        if (!isRunning.getAndSet(false)) return
        playbackQueue.clear()
        playbackQueue.offer(ByteArray(0))

        recordJob?.cancel()
        playbackJob?.cancel()
        recordJob = null
        playbackJob = null

        try {
            echoCanceler?.release()
            noiseSuppressor?.release()
            audioRecord?.stop()
            audioRecord?.release()
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping audio engine", e)
        } finally {
            echoCanceler = null
            noiseSuppressor = null
            audioRecord = null
            audioTrack = null
        }
        Log.i(TAG, "PCM Audio Engine stopped")
    }

    companion object {
        private const val TAG = "PcmAudio"
        const val INPUT_SAMPLE_RATE = 16_000
        const val OUTPUT_SAMPLE_RATE = 24_000
        private const val INPUT_CHUNK_BYTES = 3200 // 100 ms @ 16kHz 16-bit mono
    }
}
