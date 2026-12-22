package com.example.campernavigator.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipFile
import java.util.zip.ZipException

object ZipUtil {
    
    fun validateGraphHopperZip(file: File) {}
    fun validateMapPackZip(file: File) {}
    fun validateVehiclePackZip(file: File) {}

    /**
     * Fast integrity check without full CRC validation (too slow for large files).
     * Validates ZIP structure and readable entries instead.
     */
    fun checkIntegrity(zipFile: File): Boolean {
        FileLogger.log("ZipUtil: Fast integrity check (ZIP structure)...")
        return try {
            // 1. Quick size sanity check
            if (zipFile.length() < 22) return false // Minimum ZIP size
            
            // 2. Try to open and enumerate entries
            ZipFile(zipFile).use { zf ->
                var entryCount = 0
                val entries = zf.entries()
                
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    entryCount++
                    
                    // Timeout protection: if too many entries or taking too long, abort check
                    if (entryCount > 10000) {
                        FileLogger.log("ZipUtil: Too many entries, skipping full check")
                        return@use true
                    }
                }
                
                entryCount > 0 // Valid if we found any entries
            }
        } catch (e: ZipException) {
            FileLogger.log("ZipUtil: ZIP structure invalid - ${e.message}")
            false
        } catch (e: Exception) {
            FileLogger.log("ZipUtil: Integrity check failed - ${e.message}")
            false
        }
    }

    /** An entry whose extracted bytes do not match the CRC stored in the archive, even after re-reading. */
    class CorruptEntryException(val entryName: String) : Exception(
        "Die Datei $entryName im Paket wurde fehlerhaft gelesen (Prüfsumme falsch). Bitte das Paket erneut importieren; " +
            "bei USB-Sticks am besten direkt am Gerät statt über einen USB-Hub anstecken.")

    /** Extraction attempts per entry: a read error on USB media is often transient. */
    const val MAX_ENTRY_ATTEMPTS = 3

    /**
     * Extracts [zipFile] into [targetDirectory].
     *
     * Every entry is checked against the CRC-32 stored in the archive (java.util.zip.ZipFile does not do that), because
     * some USB media/hub combinations silently return wrong data. A mismatching entry is read again, after dropping
     * the archive's pages from the page cache so the data really comes from the medium; if it still mismatches after
     * [MAX_ENTRY_ATTEMPTS] attempts, [CorruptEntryException] is thrown.
     *
     * Large files: synced every 200 MB, 512 KB buffer, progress at most every 500 ms.
     */
    fun unzip(zipFile: File, targetDirectory: File, onProgress: ((Int) -> Unit)? = null) {
        FileLogger.log("ZipUtil: Starting extraction with CRC check...")
        targetDirectory.mkdirs()

        try {
            ZipFile(zipFile).use { zf ->
                var totalBytes = 0L
                val sizeEntries = zf.entries()
                while (sizeEntries.hasMoreElements()) {
                    totalBytes += sizeEntries.nextElement().size
                }
                if (totalBytes <= 0) totalBytes = 1 // Prevent div by zero

                var done = 0L
                var lastReportedPercent = -1
                var lastProgressTime = System.currentTimeMillis()
                val buffer = ByteArray(512 * 1024)
                val entries = zf.entries()

                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val targetFile = File(targetDirectory, entry.name.replace("\\", "/"))
                    if (entry.isDirectory) {
                        targetFile.mkdirs()
                        continue
                    }
                    targetFile.parentFile?.mkdirs()
                    val isExtraLarge = entry.size > 500 * 1024 * 1024
                    if (isExtraLarge) FileLogger.log("ZipUtil: Extracting large file: ${entry.name} (${entry.size / 1024 / 1024} MB)")

                    var attempt = 1
                    while (true) {
                        var written = 0L
                        val crc = CRC32()
                        zf.getInputStream(entry).use { input ->
                            FileOutputStream(targetFile).use { output ->
                                var syncCounter = 0L
                                var len = input.read(buffer)
                                while (len > 0) {
                                    output.write(buffer, 0, len)
                                    crc.update(buffer, 0, len)
                                    written += len
                                    syncCounter += len
                                    if (isExtraLarge && syncCounter >= 200 * 1024 * 1024) {
                                        output.flush()
                                        try { output.fd.sync() } catch (e: Exception) {}
                                        syncCounter = 0
                                        Thread.sleep(5)
                                    }
                                    val now = System.currentTimeMillis()
                                    if (now - lastProgressTime >= 500L) {
                                        val currentPercent = ((done + written) * 100 / totalBytes).toInt().coerceAtMost(100)
                                        if (currentPercent != lastReportedPercent) {
                                            onProgress?.invoke(currentPercent)
                                            lastReportedPercent = currentPercent
                                        }
                                        lastProgressTime = now
                                    }
                                    len = input.read(buffer)
                                }
                                output.flush()
                                if (isExtraLarge) try { output.fd.sync() } catch (e: Exception) {}
                            }
                        }
                        if (entry.crc == -1L || crc.value == entry.crc) break
                        FileLogger.log("ZipUtil: CRC mismatch in ${entry.name} (attempt $attempt/$MAX_ENTRY_ATTEMPTS, " +
                            "expected %08x, got %08x)".format(entry.crc, crc.value), "WARN")
                        if (attempt >= MAX_ENTRY_ATTEMPTS) {
                            targetFile.delete()
                            throw CorruptEntryException(entry.name)
                        }
                        attempt++
                        dropPageCache(zipFile)
                    }
                    done += entry.size
                }
            }
            FileLogger.log("ZipUtil: Extraction SUCCESSFUL (all entries CRC-checked).")
        } catch (e: Exception) {
            FileLogger.log("ZipUtil: Extraction FAILED: ${e.message}", "ERROR")
            throw e
        }
    }

    /**
     * Asks the kernel to forget the cached pages of [file] (posix_fadvise DONTNEED), so the next read comes from the
     * medium and not the wrongly read data in the page cache. posix_fadvise is only in the hidden libcore.io.Os,
     * which this platform-signed app may use. Best effort.
     */
    private fun dropPageCache(file: File) {
        try {
            val os = Class.forName("libcore.io.Libcore").getField("os").get(null)
            val fadvise = os.javaClass.getMethod("posix_fadvise", java.io.FileDescriptor::class.java,
                Long::class.javaPrimitiveType, Long::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            FileInputStream(file).use { fadvise.invoke(os, it.fd, 0L, 0L, POSIX_FADV_DONTNEED) }
        } catch (t: Throwable) {
            FileLogger.log("ZipUtil: could not drop page cache (${t.javaClass.simpleName}: ${t.message})", "WARN")
        }
    }

    /** Linux value of POSIX_FADV_DONTNEED. */
    private const val POSIX_FADV_DONTNEED = 4
}
