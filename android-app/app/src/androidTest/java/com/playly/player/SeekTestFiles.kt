package com.playly.player

import java.io.File
import java.io.RandomAccessFile

/** Test audio for the seek checks: a silent mono 8 kHz WAV of the given length. */
internal object SeekTestFiles {
    fun writeSilentWav(file: File, seconds: Int) {
        val rate = 8_000
        val dataSize = rate * 2 * seconds
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0)
            fun int(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun short(v: Int) = out.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            out.writeBytes("RIFF"); int(36 + dataSize); out.writeBytes("WAVE")
            out.writeBytes("fmt "); int(16); short(1); short(1); int(rate); int(rate * 2); short(2); short(16)
            out.writeBytes("data"); int(dataSize)
            out.write(ByteArray(dataSize))
        }
    }
}
