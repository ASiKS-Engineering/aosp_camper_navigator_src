package com.example.campernavigator.worker

import android.R
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.campernavigator.country.CountryPack
import com.example.campernavigator.country.CountryPackStore
import com.example.campernavigator.util.ZipUtil
import com.example.campernavigator.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class MapImportWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    companion object {
        const val KEY_REGION_ID = "REGION_ID"
        const val KEY_URI = "URI"
        const val KEY_PROGRESS = "PROGRESS"
        const val KEY_ERROR_MESSAGE = "ERROR_MESSAGE"
        const val KEY_DISCOVERED_ID = "DISCOVERED_ID"
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val channelId = "MAP_IMPORT"
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId,
                "Karten Import",
                android.app.NotificationManager.IMPORTANCE_LOW
            )
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setContentTitle("Karten-Import")
            .setContentText("Turbo-Installation (Pi 5 Safe)...")
            .setSmallIcon(R.drawable.stat_sys_download)
            .setOngoing(true)
            .build()
        return ForegroundInfo(43, notification, 
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
    }

    private fun getDirectFileFromUri(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it) }
        }
        if (uri.scheme == "content") {
            val docId = try {
                android.provider.DocumentsContract.getDocumentId(uri)
            } catch (e: Exception) {
                uri.path
            } ?: return null

            val split = docId.split(":")
            if (split.size >= 2) {
                val type = split[0]
                val relativePath = split[1]

                val possiblePaths = mutableListOf<String>()
                if ("primary".equals(type, ignoreCase = true)) {
                    possiblePaths.add("/storage/emulated/0/$relativePath")
                    possiblePaths.add("/sdcard/$relativePath")
                } else {
                    possiblePaths.add("/storage/$type/$relativePath")
                    possiblePaths.add("/mnt/media_rw/$type/$relativePath")
                    possiblePaths.add("/mnt/user/0/primary/$relativePath")
                }

                for (p in possiblePaths) {
                    val f = File(p)
                    if (f.exists() && f.canRead()) {
                        return f
                    }
                }
            }
        }
        return null
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            setForeground(getForegroundInfo())
        } catch (e: Exception) {
            FileLogger.log("MapImportWorker: Could not start foreground service: ${e.message}")
        }

        val uriString = inputData.getString(KEY_URI) ?: return@withContext Result.failure()

        val lockFile = File(applicationContext.cacheDir, "import_map.lock")
        val countriesDir = File(applicationContext.filesDir, CountryPackStore.ROOT)
        val tempExtractDir = File(countriesDir, ".import_tmp")
        // MOVE tempZip to filesDir as cacheDir might have size quotas
        val tempZip = File(applicationContext.filesDir, "import_turbo.zip")

        // 1. LOCK-MECHANISMUS: Abbrechen, falls bereits eine Instanz läuft
        if (lockFile.exists() && System.currentTimeMillis() - lockFile.lastModified() < 3600000) {
            FileLogger.log("MapImportWorker: Import process already running. Killing duplicate worker.")
            return@withContext Result.failure() // Nicht Result.success() aufrufen, da WorkManager sonst den Task als beendet markiert!
        }
        lockFile.createNewFile()

        return@withContext try {
            countriesDir.mkdirs()
            // Clean up leftover extraction dir; keep a valid cached ZIP for resume
            tempExtractDir.deleteRecursively()
            tempExtractDir.mkdirs()

            val hasResumableZip = tempZip.exists() && tempZip.length() > 4000000000L && ZipUtil.checkIntegrity(tempZip)
            if (tempZip.exists() && !hasResumableZip) tempZip.delete()

            val usableSpaceMb = countriesDir.usableSpace / (1024 * 1024)
            FileLogger.log("MapImportWorker: Storage space available on /data: ${usableSpaceMb} MB")

            // DIRECT ZIP EXTRACTION FROM NVME: Use ZipFile for large ZIP64 archives directly on NVMe
            val parsedUri = Uri.parse(uriString)
            val directFile = getDirectFileFromUri(applicationContext, parsedUri)

            if (directFile != null && directFile.exists() && directFile.canRead()) {
                FileLogger.log("MapImportWorker: Direct ZIP64 extraction from NVMe file: ${directFile.absolutePath}")
                if (tempZip.exists()) tempZip.delete()
                if (!ZipUtil.checkIntegrity(directFile)) throw Exception("ZIP integrity check failed.")
                checkManifest(directFile)
                ZipUtil.unzip(directFile, tempExtractDir) { progress ->
                    lockFile.setLastModified(System.currentTimeMillis())
                    setProgressAsync(workDataOf(KEY_PROGRESS to progress))
                }
            } else {
                if (hasResumableZip) {
                    FileLogger.log("MapImportWorker: Valid ZIP found in cache. Skipping copy.")
                } else {
                    FileLogger.log("MapImportWorker: ContentResolver fallback copy & extract...")
                    copyFromContentResolver(parsedUri, tempZip, lockFile)
                }
                setProgressAsync(workDataOf(KEY_PROGRESS to 30))
                if (!ZipUtil.checkIntegrity(tempZip)) throw Exception("ZIP integrity check failed.")
                checkManifest(tempZip)

                ZipUtil.unzip(tempZip, tempExtractDir) { progress ->
                    lockFile.setLastModified(System.currentTimeMillis())
                    setProgressAsync(workDataOf(KEY_PROGRESS to (30 + (progress * 70 / 100))))
                }
            }

            // 5. FINALISIERUNG: the pack is laid out as in the .mpk (manifest.json, graph/, maps/, config/, rules/)
            val manifestFile = File(tempExtractDir, "manifest.json")
            val manifest = JSONObject(manifestFile.readText())
            CountryPack.check(manifest)?.let { throw Exception(it) }
            val pack = CountryPack(tempExtractDir, manifest)
            if (!File(pack.graphDir, "nodes").isFile) throw Exception("Das Länderpaket enthält keine Routing-Daten (graph/).")
            if (!pack.modelFile.isFile) throw Exception("Das Länderpaket enthält kein Routing-Modell (config/custom_model.json).")
            if (!pack.mbtiles.isFile) FileLogger.log("MapImportWorker: ${pack.code} has no map tiles", "WARN")

            // Swap in: the old pack's files may still be memory-mapped by the routing engine; on Linux they stay
            // valid until unmapped, so the old directory is moved aside and deleted, and the engine reloads.
            val finalDir = File(countriesDir, pack.code)
            val oldDir = File(countriesDir, ".old_${pack.code}")
            oldDir.deleteRecursively()
            if (finalDir.exists() && !finalDir.renameTo(oldDir)) throw Exception("Vorhandene Karte ${pack.code} konnte nicht ersetzt werden.")
            if (!tempExtractDir.renameTo(finalDir)) {
                oldDir.renameTo(finalDir)
                throw Exception("Länderkarte ${pack.code} konnte nicht abgelegt werden.")
            }
            oldDir.deleteRecursively()

            FileLogger.log("IMPORT COMPLETED: ${pack.code} (${pack.packageId})")
            if (tempZip.exists()) tempZip.delete()
            Result.success(workDataOf(KEY_DISCOVERED_ID to pack.code))
        } catch (e: Exception) {
            // A copy with a bad entry must not be resumed: the next import reads the medium again.
            if (e is ZipUtil.CorruptEntryException) tempZip.delete()
            FileLogger.log("IMPORT ERROR: ${e.message}", "ERROR")
            Result.failure(workDataOf(KEY_ERROR_MESSAGE to (e.message ?: "Unbekannter Fehler")))
        } finally {
            lockFile.delete()
            tempExtractDir.deleteRecursively()
        }
    }

    /** Rejects packs this app cannot use before spending minutes on extracting them. */
    private fun checkManifest(zip: File) {
        val text = java.util.zip.ZipFile(zip).use { zf ->
            val entry = zf.getEntry("manifest.json")
                ?: throw Exception("Kein Länderpaket: manifest.json fehlt. Bitte ein Länderpaket (CountryPack_…mpk) wählen.")
            zf.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
        }
        CountryPack.check(JSONObject(text))?.let { throw Exception(it) }
    }

    private suspend fun copyFromContentResolver(uri: Uri, target: File, lockFile: File) {
        var pfd: android.os.ParcelFileDescriptor? = null
        try {
            pfd = applicationContext.contentResolver.openFileDescriptor(uri, "r")
                ?: throw Exception("Quelldatei konnte nicht geoeffnet werden.")
            val totalSize = pfd.statSize
            FileInputStream(pfd.fileDescriptor).use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var bytesRead: Int
                    var totalRead = 0L
                    var syncCounter = 0L
                    var lastProgressTime = System.currentTimeMillis()

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        totalRead += bytesRead
                        syncCounter += bytesRead

                        if (syncCounter >= 100 * 1024 * 1024) {
                            output.flush()
                            output.fd.sync()
                            syncCounter = 0
                            delay(2)
                        }

                        val now = System.currentTimeMillis()
                        if (totalSize > 0 && now - lastProgressTime >= 400L) {
                            val currentProgress = (totalRead * 30 / totalSize).toInt().coerceIn(0, 30)
                            setProgressAsync(workDataOf(KEY_PROGRESS to currentProgress))
                            lastProgressTime = now
                        }

                        if (now - lockFile.lastModified() > 1000L) {
                            lockFile.setLastModified(now)
                        }
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
        } finally {
            pfd?.close()
        }
    }
}
