package com.playly.player.playback

import com.playly.player.core.ErrorLog
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Measured loudness per track id, so a file is scanned once. A small TSV in the app's files;
 * NaN marks "measured, nothing usable" so silence is not scanned again and again.
 *
 * Thread-safe: lookups ([get], [has]) only read memory, under a short lock, and never touch the
 * disk, so they are safe on the main thread; before [load] has finished they know nothing
 * ([isLoaded] false). The file is read once, by a single loader on [io]; writes go through one
 * mutex on [io], each a snapshot written to a temp file and renamed over the old one.
 */
internal class LoudnessCache(
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Any()
    private val map = LinkedHashMap<String, Double>()
    private val loadMutex = Mutex()
    private val writeMutex = Mutex()

    @Volatile
    var isLoaded: Boolean = false
        private set

    fun get(key: String): Double? = synchronized(lock) { map[key] }

    fun has(key: String): Boolean = synchronized(lock) { map.containsKey(key) }

    /** Reads the file once, on [io]; later calls return at once. */
    suspend fun load() {
        if (isLoaded) return
        loadMutex.withLock {
            if (isLoaded) return
            val fromDisk = withContext(io) { read() }
            synchronized(lock) {
                // Entries put while the file was read are newer: they win and stay last.
                val fresh = LinkedHashMap(map)
                map.clear()
                map.putAll(fromDisk)
                fresh.forEach { (k, v) -> map.remove(k); map[k] = v }
                trim()
            }
            isLoaded = true
        }
    }

    /** Stores [lufs] (null = nothing usable) for [key] and saves the file, on [io]. */
    suspend fun put(key: String, lufs: Double?) {
        // Never write before the old file is in memory, or its entries would be lost.
        load()
        synchronized(lock) {
            map.remove(key)
            map[key] = lufs ?: Double.NaN
            trim()
        }
        save()
    }

    private suspend fun save() = writeMutex.withLock {
        val text = synchronized(lock) { map.entries.joinToString("\n") { "${it.key}\t${it.value}" } }
        withContext(io) {
            runCatching {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(file)) {
                    file.delete()
                    if (!tmp.renameTo(file)) error("rename failed")
                }
            }.onFailure { ErrorLog.e(TAG, "Loudness cache write failed", it) }
        }
    }

    private fun read(): LinkedHashMap<String, Double> {
        val m = LinkedHashMap<String, Double>()
        runCatching {
            if (file.exists()) file.forEachLine { line ->
                val tab = line.indexOf('\t')
                if (tab > 0) line.substring(tab + 1).toDoubleOrNull()?.let { m[line.substring(0, tab)] = it }
            }
        }.onFailure { ErrorLog.e(TAG, "Loudness cache read failed", it) }
        return m
    }

    /** Oldest first out; caller holds [lock]. */
    private fun trim() {
        val extra = map.size - MAX_ENTRIES
        if (extra <= 0) return
        val keys = map.keys.iterator()
        repeat(extra) { keys.next(); keys.remove() }
    }

    companion object {
        const val MAX_ENTRIES = 20_000
        private const val TAG = "PlaylyLevel"
    }
}
