package com.example.campernavigator.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class ZipUtilTest {
    @get:Rule val tmp = TemporaryFolder()

    private val payload = Random(42).nextBytes(300_000)

    /** Archive with a small deflated entry and a large stored one (like the graph files in a .mpk). */
    private fun writeZip(): File {
        val zip = tmp.newFile("pack.mpk")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("manifest.json"))
            out.write("""{"type":"countrypack"}""".toByteArray())
            out.closeEntry()
            val stored = ZipEntry("graph/edges").apply {
                method = ZipEntry.STORED
                size = payload.size.toLong()
                compressedSize = payload.size.toLong()
                crc = CRC32().also { it.update(payload) }.value
            }
            out.putNextEntry(stored)
            out.write(payload)
            out.closeEntry()
        }
        return zip
    }

    @Test
    fun intactArchiveIsExtracted() {
        val target = tmp.newFolder("out")
        ZipUtil.unzip(writeZip(), target)
        assertArrayEquals(payload, File(target, "graph/edges").readBytes())
        assertEquals("""{"type":"countrypack"}""", File(target, "manifest.json").readText())
    }

    @Test
    fun corruptStoredEntryIsDetected() {
        val zip = writeZip()
        // flip bytes in the middle of the stored entry (its data is in the archive as is)
        val bytes = zip.readBytes()
        val at = bytes.indexOfSequence(payload.copyOfRange(150_000, 150_016))
        check(at > 0)
        RandomAccessFile(zip, "rw").use { f ->
            f.seek(at.toLong())
            f.write(ByteArray(16) { (payload[150_000 + it].toInt() xor 0x5a).toByte() })
        }
        val target = tmp.newFolder("out")
        try {
            ZipUtil.unzip(zip, target)
            fail("corrupt entry not detected")
        } catch (e: ZipUtil.CorruptEntryException) {
            assertEquals("graph/edges", e.entryName)
        }
        assertFalse("corrupt file must not stay behind", File(target, "graph/edges").exists())
    }

    private fun ByteArray.indexOfSequence(seq: ByteArray): Int {
        outer@ for (i in 0..size - seq.size) {
            for (j in seq.indices) if (this[i + j] != seq[j]) continue@outer
            return i
        }
        return -1
    }
}
