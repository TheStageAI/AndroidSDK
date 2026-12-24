package ai.thestage.thestage_android_sdk.streams

import ai.thestage.qlip.voice_agent.AudioSink
import ai.thestage.qlip.voice_agent.AudioSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

// ----------------------------------------------------------------------
// WavFileAudio
// ----------------------------------------------------------------------
/**
 * File-backed audio for the voice agent's `audio_source` /
 * `audio_sink` config keys (`{'kind': 'file', 'path': ...}`): the
 * agent hears a WAV file instead of the microphone, and its speech
 * is written to a WAV file instead of the speaker. For scripted
 * runs and tests on a device, where nothing should play aloud.
 */
internal object WavFileAudio {

    /** Mono PCM16 WAV bytes for [pcm] in [-1, 1] at [rate]. */
    fun encode(pcm: FloatArray, rate: Int): ByteArray {
        val bb = ByteBuffer.allocate(44 + pcm.size * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2)
        bb.put("WAVEfmt ".toByteArray()).putInt(16)
        bb.putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
        bb.putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(pcm.size * 2)
        for (v in pcm) {
            bb.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        }
        return bb.array()
    }

    /**
     * Decode a PCM16 or float32 WAV to mono at [rate]: channels are
     * averaged, other rates resampled linearly.
     */
    fun decode(bytes: ByteArray, rate: Int): FloatArray {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(bytes.size >= 12 &&
            String(bytes, 0, 4) == "RIFF" &&
            String(bytes, 8, 4) == "WAVE") { "not a WAV file" }
        var format = 0
        var channels = 0
        var src_rate = 0
        var bits = 0
        var p = 12
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4)
            val len = bb.getInt(p + 4)
            val body = p + 8
            if (id == "fmt ") {
                format = bb.getShort(body).toInt() and 0xFFFF
                channels = bb.getShort(body + 2).toInt()
                src_rate = bb.getInt(body + 4)
                bits = bb.getShort(body + 14).toInt()
            } else if (id == "data") {
                require(channels > 0 && src_rate > 0) {
                    "WAV has no fmt chunk before data"
                }
                val n = minOf(len, bytes.size - body)
                val mono = __mono(bb, body, n, format, bits, channels)
                return __resample(mono, src_rate, rate)
            }
            p = body + len + (len and 1)
        }
        throw IllegalArgumentException("WAV has no data chunk")
    }

    private fun __mono(
        bb: ByteBuffer,
        off: Int,
        len: Int,
        format: Int,
        bits: Int,
        channels: Int,
    ): FloatArray {
        // 1 = PCM, 3 = IEEE float, 0xFFFE = extensible (assume the
        // sample width tells which).
        val float = format == 3 || (format == 0xFFFE && bits == 32)
        require((!float && bits == 16) || (float && bits == 32)) {
            "WAV must be 16-bit PCM or 32-bit float (got $bits-bit)"
        }
        val width = bits / 8
        val frames = len / (width * channels)
        return FloatArray(frames) { f ->
            var sum = 0f
            for (c in 0 until channels) {
                val at = off + (f * channels + c) * width
                sum += if (float) bb.getFloat(at)
                else bb.getShort(at) / 32768f
            }
            sum / channels
        }
    }

    private fun __resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || x.isEmpty()) return x
        val n = (x.size.toLong() * to / from).toInt()
        val step = from.toDouble() / to
        return FloatArray(n) { i ->
            val pos = i * step
            val k = pos.toInt().coerceAtMost(x.size - 1)
            val k1 = (k + 1).coerceAtMost(x.size - 1)
            val t = (pos - k).toFloat()
            x[k] * (1f - t) + x[k1] * t
        }
    }
}

// ----------------------------------------------------------------------
// WavFileAudioSource
// ----------------------------------------------------------------------
/**
 * Plays [path] into the agent as if spoken into the microphone, in
 * real time, then keeps sending silence so the turn ends. The agent's
 * endpointing is timed, so the file is paced at its own duration
 * rather than pushed at once. [lead_ms] of silence come first.
 */
internal class WavFileAudioSource(
    private val path: String,
    private val lead_ms: Int = 0,
) : AudioSource {

    // Private Attributes
    // ------------------------------------------------------------------
    private val __flow =
        MutableSharedFlow<FloatArray>(extraBufferCapacity = 256)
    private var __job: Job? = null

    // Public Attributes
    // ------------------------------------------------------------------
    override val stream: Flow<FloatArray> get() = __flow
    override val sample_rate: Int = RATE
    override val audio_session_id: Int = -1

    // Public Methods
    // ------------------------------------------------------------------
    override fun start() {
        if (__job != null) return
        val pcm = WavFileAudio.decode(File(path).readBytes(), RATE)
        __job = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            .launch {
                val lead = lead_ms.coerceAtLeast(0) * RATE / 1000
                val t0 = System.nanoTime()
                var sent = 0L
                var pos = -lead
                while (isActive) {
                    val frame = FloatArray(FRAME)
                    val from = maxOf(pos, 0)
                    val to = minOf(pos + FRAME, pcm.size)
                    if (to > from) {
                        System.arraycopy(
                            pcm, from, frame, from - pos, to - from,
                        )
                    }
                    __flow.emit(frame)
                    pos += FRAME
                    sent += FRAME
                    val due = t0 + sent * 1_000_000_000L / RATE
                    val wait_ms = (due - System.nanoTime()) / 1_000_000
                    if (wait_ms > 0) delay(wait_ms)
                }
            }
    }

    override fun stop() {
        __job?.cancel()
        __job = null
    }

    companion object {
        private const val RATE = 16000
        private const val FRAME = 512
    }
}

// ----------------------------------------------------------------------
// WavFileAudioSink
// ----------------------------------------------------------------------
/**
 * Writes everything the agent says to [path] (mono 16-bit WAV)
 * instead of playing it. Playback time is simulated: [drain] waits
 * as long as the queued audio would take to play, so turn timing and
 * barge-in behave as with a speaker. The file is rewritten after
 * every drained turn and on [stop]; a [flush] (barge-in) cuts the
 * recording where playback would have stopped.
 */
internal class WavFileAudioSink(
    private val path: String,
) : AudioSink {

    // Private Attributes
    // ------------------------------------------------------------------
    private val __lock = Any()
    private var __pcm = FloatArray(RATE * 10)
    private var __size = 0
    // Wall clock (ns) at which the last enqueued sample "plays out",
    // and the recording length at the time playback started.
    private var __play_end_ns = 0L
    private var __turn_start_size = 0
    private var __turn_start_ns = 0L

    // Public Attributes
    // ------------------------------------------------------------------
    override val sample_rate: Int = RATE

    // Public Methods
    // ------------------------------------------------------------------
    override fun start() {}

    override fun enqueue(samples: FloatArray) {
        if (samples.isEmpty()) return
        synchronized(__lock) {
            val now = System.nanoTime()
            if (__play_end_ns <= now) {
                __play_end_ns = now
                __turn_start_size = __size
                __turn_start_ns = now
            }
            if (__size + samples.size > __pcm.size) {
                __pcm = __pcm.copyOf(
                    maxOf(__pcm.size * 2, __size + samples.size)
                )
            }
            System.arraycopy(samples, 0, __pcm, __size, samples.size)
            __size += samples.size
            __play_end_ns += samples.size * 1_000_000_000L / RATE
        }
    }

    override suspend fun drain() {
        while (true) {
            val left_ms = synchronized(__lock) {
                (__play_end_ns - System.nanoTime()) / 1_000_000
            }
            if (left_ms <= 0) break
            delay(minOf(left_ms, 50L))
        }
        __write()
    }

    override fun flush() {
        synchronized(__lock) {
            val now = System.nanoTime()
            if (__play_end_ns > now) {
                // Keep only what "played" before the cut.
                val played = ((now - __turn_start_ns) * RATE /
                    1_000_000_000L).toInt()
                __size = minOf(__size, __turn_start_size + played)
            }
            __play_end_ns = now
        }
    }

    override fun stop() {
        flush()
        __write()
    }

    // Private Methods
    // ------------------------------------------------------------------
    private fun __write() {
        val pcm = synchronized(__lock) { __pcm.copyOf(__size) }
        val file = File(path)
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(WavFileAudio.encode(pcm, RATE))
        tmp.renameTo(file)
    }

    companion object {
        private const val RATE = 24000
    }
}
