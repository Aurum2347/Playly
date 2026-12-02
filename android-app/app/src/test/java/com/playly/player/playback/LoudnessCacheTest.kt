package com.playly.player.playback

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.1 fix stage 7: the loudness cache is thread-safe and never reads the disk on lookups. */
class LoudnessCacheTest {
    private fun tempFile(text: String? = null): File {
        val dir = Files.createTempDirectory("loud").toFile()
        return File(dir, "loudness.tsv").also { f -> text?.let { f.writeText(it) } }
    }

    @Test
    fun lookupsBeforeLoadKnowNothingAndDoNotReadTheFile() {
        val cache = LoudnessCache(tempFile("a\t-9.5\nb\tNaN"))
        assertFalse(cache.isLoaded)
        assertNull(cache.get("a"))
        assertFalse(cache.has("b"))
        runBlocking { cache.load() }
        assertTrue(cache.isLoaded)
        assertEquals(-9.5, cache.get("a")!!, 1e-9)
        assertTrue(cache.has("b") && cache.get("b")!!.isNaN())
    }

    @Test
    fun putKeepsTheOldEntriesAndWritesAtomically() {
        val file = tempFile("a\t-9.5\nbroken line\n")
        val cache = LoudnessCache(file)
        runBlocking { cache.put("c", -12.0) }
        val again = LoudnessCache(file)
        runBlocking { again.load() }
        assertEquals(-9.5, again.get("a")!!, 1e-9)
        assertEquals(-12.0, again.get("c")!!, 1e-9)
        assertFalse(File(file.parentFile, file.name + ".tmp").exists())
    }

    @Test
    fun concurrentPutsAndLookupsLoseNothing() {
        val file = tempFile()
        val cache = LoudnessCache(file, Dispatchers.IO)
        runBlocking(Dispatchers.Default) {
            (0 until 64).map { i ->
                async {
                    cache.put("t$i", if (i % 8 == 0) null else -i.toDouble())
                    cache.has("t$i")
                }
            }.awaitAll().forEach { assertTrue(it) }
        }
        val again = LoudnessCache(file)
        runBlocking { again.load() }
        for (i in 0 until 64) assertTrue("t$i", again.has("t$i"))
        assertTrue(again.get("t8")!!.isNaN())
        assertEquals(-3.0, again.get("t3")!!, 1e-9)
    }
}
