package com.playly.player.playback.audio

/**
 * Last moments of what the sound chain sends to the speaker, mixed to mono, for the equaliser
 * spectrum. Off unless a screen [acquire]s it, so playback pays nothing otherwise. The audio
 * thread writes, the UI reads; a torn read only shows as one odd frame of the picture.
 */
object SpectrumTap {
    private const val CAPACITY = 1 shl 15
    private const val MASK = CAPACITY - 1

    /** The audio sink plays this far behind the processor; reading that far back keeps the picture in time. */
    private const val SINK_DELAY_SEC = 0.2

    private val ring = FloatArray(CAPACITY)

    @Volatile
    private var written = 0L

    @Volatile
    var sampleRate: Int = 44_100
        private set

    @Volatile
    private var users = 0

    val active: Boolean get() = users > 0

    @Synchronized
    fun acquire() {
        users++
    }

    @Synchronized
    fun release() {
        users = (users - 1).coerceAtLeast(0)
    }

    /** Audio thread: [frames] interleaved frames of [buf] with [channels] channels. */
    fun push(buf: FloatArray, frames: Int, channels: Int, rate: Int) {
        if (channels <= 0) return
        sampleRate = rate
        var w = written
        var k = 0
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += buf[k + c]
            ring[(w and MASK.toLong()).toInt()] = sum / channels
            k += channels
            w++
        }
        written = w
    }

    /** Total samples written so far; unchanged while paused. */
    val position: Long get() = written

    /**
     * Copies the [out].size samples that are being heard now into [out]. False when too
     * little has been played yet.
     */
    fun read(out: FloatArray): Boolean {
        val end = written - (SINK_DELAY_SEC * sampleRate).toLong()
        val start = end - out.size
        if (start < 0 || out.size > CAPACITY / 2) return false
        for (i in out.indices) out[i] = ring[((start + i) and MASK.toLong()).toInt()]
        return true
    }
}
