package com.example.campernavigator.service

import android.content.Context
import android.net.Uri
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.example.campernavigator.country.CountryPackStore
import com.example.campernavigator.worker.MapImportWorker
import com.example.campernavigator.util.FileLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed class DownloadState {
    object Idle : DownloadState()
    data class Processing(val progress: Int = 0) : DownloadState()
    object Completed : DownloadState()
    object Cancelling : DownloadState()
    data class Error(val message: String) : DownloadState()
}

class MapDownloadManager(
    private val context: Context
) {
    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val downloadState: StateFlow<DownloadState> = _downloadState

    private val workManager = WorkManager.getInstance(context)

    /** Installed country codes (files/countries/<CC>). */
    fun getInstalledRegions(): List<String> =
        File(context.filesDir, CountryPackStore.ROOT).listFiles { f -> f.isDirectory && Regex("[A-Z]{2}").matches(f.name) }
            ?.map { it.name }?.sorted() ?: emptyList()

    /**
     * RADIKALER RESET: Stoppt alle Importe und vernichtet alle Dateifragmente.
     */
    fun cancelImport() {
        FileLogger.log("MapDownloadManager: KILLING ALL MAP IMPORTS")
        _downloadState.value = DownloadState.Cancelling
        // 1. WorkManager stoppen
        workManager.cancelAllWorkByTag("map_import")
        workManager.cancelUniqueWork("map_import_task")
        
        _downloadState.value = DownloadState.Idle
        
        // 2. Physische Reinigung
        cleanupArtifacts()
        
        // 3. Kernel Sync erzwingen
        try {
            Runtime.getRuntime().exec(arrayOf("sh", "-c", "sync"))
            FileLogger.log("MapDownloadManager: Kernel sync triggered")
        } catch (e: Exception) {}
    }

    fun cleanupArtifacts() {
        FileLogger.log("MapDownloadManager: Starting radical cleanup...")
        val internalRoot = File(context.filesDir, "routing")
        val externalRoot = File(context.getExternalFilesDir(null), "routing")
        val countriesRoot = File(context.filesDir, CountryPackStore.ROOT)
        val cacheDir = context.cacheDir

        // Interrupted country imports: extraction dir and a pack moved aside while being replaced
        countriesRoot.listFiles { f -> f.name == ".import_tmp" || f.name.startsWith(".old_") }?.forEach {
            FileLogger.log("Cleanup: Deleting ${it.name}")
            it.deleteRecursively()
        }

        // Delete everything that looks like a fragment
        listOf(internalRoot, externalRoot, cacheDir).forEach { dir ->
            if (dir.exists()) {
                dir.listFiles { f -> 
                    f.name.contains("tmp") || f.name.contains("diag") || 
                    f.name.contains("transfer") || f.name.contains("import") ||
                    f.name.endsWith(".zip") || f.name.startsWith("source_")
                }?.forEach { 
                    FileLogger.log("Cleanup: Deleting ${it.name}")
                    it.deleteRecursively() 
                }
            }
        }
    }

    /** Deletes the country pack [regionId] (country code); the engine must be reloaded afterwards. */
    fun deleteRegion(regionId: String): Boolean {
        cancelImport()
        FileLogger.log("MapDownloadManager: Deleting country $regionId")
        val dir = File(context.filesDir, "${CountryPackStore.ROOT}/${regionId.uppercase()}")
        val deleted = dir.exists() && dir.deleteRecursively()
        cleanupArtifacts()
        return deleted
    }

    /** Map data of app versions before country packs (files/routing), no longer usable. */
    fun legacyDataBytes(): Long = listOfNotNull(File(context.filesDir, "routing"), context.getExternalFilesDir(null)?.let { File(it, "routing") })
        .filter { it.exists() }.sumOf { root -> root.walkTopDown().filter { it.isFile }.sumOf { it.length() } }

    fun deleteLegacyData(): Boolean {
        FileLogger.log("MapDownloadManager: Deleting legacy map data (files/routing)")
        var ok = true
        listOfNotNull(File(context.filesDir, "routing"), context.getExternalFilesDir(null)?.let { File(it, "routing") })
            .filter { it.exists() }.forEach { ok = it.deleteRecursively() && ok }
        return ok
    }

    fun clearAllRoutingData(): Boolean {
        cancelImport()
        FileLogger.log("MapDownloadManager: CLEARING ALL ROUTING DATA")

        val internalRoot = File(context.filesDir, "routing")
        val externalRoot = File(context.getExternalFilesDir(null), "routing")
        val countriesRoot = File(context.filesDir, CountryPackStore.ROOT)

        var success = true
        if (internalRoot.exists()) success = internalRoot.deleteRecursively() && success
        if (externalRoot.exists()) success = externalRoot.deleteRecursively() && success
        if (countriesRoot.exists()) success = countriesRoot.deleteRecursively() && success

        cleanupArtifacts()
        return success
    }

    fun importRegion(regionId: String, uri: Uri) {
        val data = Data.Builder()
            .putString(MapImportWorker.KEY_REGION_ID, regionId)
            .putString(MapImportWorker.KEY_URI, uri.toString())
            .build()

        val importRequest = OneTimeWorkRequestBuilder<MapImportWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(data)
            .addTag("map_import")
            .build()

        workManager.enqueueUniqueWork(
            "map_import_task",
            ExistingWorkPolicy.KEEP,
            importRequest
        )
        
        _downloadState.value = DownloadState.Processing()
    }

    fun resetState() {
        _downloadState.value = DownloadState.Idle
    }
}
