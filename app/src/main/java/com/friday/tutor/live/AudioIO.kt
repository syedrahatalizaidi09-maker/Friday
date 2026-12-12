package com.friday.tutor.live

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.sqrt

/** RMS level of 16-bit little-endian PCM, 0..1 */
fun pcmLevel(b: ByteArray, len: Int = b.size): Float {
    var sum = 0.0
    var n = 0
    var i = 0
    while (i + 1 < len) {
        val s = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xff)).toShort().toInt()
        sum += s.toDouble() * s
        n++
        i += 2
    }
    if (n == 0) return 0f
    return (sqrt(sum / n) / 6000.0).coerceIn(0.0, 1.0).toFloat()
}

/** Records 16 kHz mono PCM from the microphone in ~40 ms chunks. */
class MicStreamer(private val onChunk: (ByteArray, Int, Float) -> Unit) {
    @Volatile private var running = false
    private var rec: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 3200) * 2)
        } catch (e: Exception) {
            return false
        }
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return false }
        try {
            if (AcousticEchoCanceler.isAvailable()) aec = AcousticEchoCanceler.create(r.audioSessionId)?.apply { enabled = true }
            if (NoiseSuppressor.isAvailable()) ns = NoiseSuppressor.create(r.audioSessionId)?.apply { enabled = true }
        } catch (_: Exception) {}
        rec = r
        running = true
        r.startRecording()
        thread(name = "friday-mic", isDaemon = true) {
            val buf = ByteArray(1280) // 40 ms
            while (running) {
                val n = try { r.read(buf, 0, buf.size) } catch (e: Exception) { -1 }
                if (n > 0) onChunk(buf, n, pcmLevel(buf, n))
                else if (n < 0) break
            }
        }
        return true
    }

    fun stop() {
        running = false
        try { rec?.stop() } catch (_: Exception) {}
        try { rec?.release() } catch (_: Exception) {}
        try { aec?.release() } catch (_: Exception) {}
        try { ns?.release() } catch (_: Exception) {}
        rec = null
    }
}

/** Plays Friday's 24 kHz PCM voice and reports the current output level (for lip-sync). */
class VoicePlayer {
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var running = false
    @Volatile private var generation = 0
    private var track: AudioTrack? = null

    /** Current mouth-opening level 0..1 */
    @Volatile var level = 0f
        private set

    /** Approximate time (ms) when the queued audio finishes playing */
    @Volatile var playingUntil = 0L
        private set

    val isSpeaking: Boolean get() = System.currentTimeMillis() < playingUntil + 250

    fun start() {
        val rate = 24000
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(min, 9600) * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        t.play()
        running = true
        thread(name = "friday-voice", isDaemon = true) {
            while (running) {
                val chunk = try { queue.poll(100, TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { null }
                if (chunk == null) { level *= 0.6f; continue }
                val gen = generation
                // write in small slices so the level follows the voice closely
                var off = 0
                while (off < chunk.size && running && gen == generation) {
                    val n = minOf(1920, chunk.size - off) // 40 ms
                    level = pcmLevel(chunk.copyOfRange(off, off + n))
                    try { t.write(chunk, off, n) } catch (_: Exception) {}
                    off += n
                }
            }
        }
    }

    fun enqueue(pcm: ByteArray) {
        val now = System.currentTimeMillis()
        val ms = pcm.size / 48L  // 24000 Hz * 2 bytes = 48 bytes per ms
        playingUntil = maxOf(playingUntil, now) + ms
        queue.offer(pcm)
    }

    /** Friday was interrupted: drop everything that is queued. */
    fun flush() {
        generation++
        queue.clear()
        playingUntil = 0
        level = 0f
        try { track?.pause(); track?.flush(); track?.play() } catch (_: Exception) {}
    }

    fun stop() {
        running = false
        queue.clear()
        try { track?.stop() } catch (_: Exception) {}
        try { track?.release() } catch (_: Exception) {}
        track = null
        level = 0f
    }
}
