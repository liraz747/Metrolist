package com.metrolist.music.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Sealed class representing the current state of the app update process.
 */
sealed class UpdateState {
    data object Idle : UpdateState()
    data object Checking : UpdateState()
    data class Available(val versionName: String, val changelog: String) : UpdateState()
    data class Downloading(val progress: Float) : UpdateState()
    data class Downloaded(val file: File) : UpdateState()
    data object Installing : UpdateState()
    data class Error(val message: String) : UpdateState()
}

/**
 * Data class containing release information from GitHub.
 */
data class ReleaseInfo(
    val versionName: String,
    val changelog: String,
    val downloadUrl: String
)

/**
 * Manages app updates including checking, downloading, and installing APKs.
 */
object AppUpdateManager {
    private val client = HttpClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    
    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()
    
    private var downloadJob: Job? = null
    private var cachedReleaseInfo: ReleaseInfo? = null
    
    /**
     * Check for available updates from GitHub releases.
     */
    suspend fun checkForUpdate(): Result<ReleaseInfo> = withContext(Dispatchers.IO) {
        _updateState.value = UpdateState.Checking
        runCatching {
            val response = client.get("https://api.github.com/repos/mostafaalagamy/Metrolist/releases/latest")
                .bodyAsText()
            val json = JSONObject(response)
            val versionName = json.getString("name")
            val changelog = json.optString("body", "No changelog available")
            val downloadUrl = Updater.getLatestDownloadUrl()
            
            ReleaseInfo(versionName, changelog, downloadUrl).also {
                cachedReleaseInfo = it
                _updateState.value = UpdateState.Available(versionName, changelog)
            }
        }.onFailure { e ->
            _updateState.value = UpdateState.Error(e.message ?: "Failed to check for updates")
        }
    }
    
    /**
     * Download the update APK with progress tracking.
     * The download continues in the background even if the UI is dismissed.
     */
    fun startDownload(context: Context) {
        val releaseInfo = cachedReleaseInfo ?: run {
            _updateState.value = UpdateState.Error("No update available")
            return
        }
        
        downloadJob?.cancel()
        downloadJob = scope.launch {
            try {
                val result = downloadUpdate(context, releaseInfo.downloadUrl)
                result.onSuccess { file ->
                    _updateState.value = UpdateState.Downloaded(file)
                }.onFailure { e ->
                    if (e !is CancellationException) {
                        _updateState.value = UpdateState.Error(e.message ?: "Download failed")
                    }
                }
            } catch (e: CancellationException) {
                // Download was cancelled, reset state
                _updateState.value = UpdateState.Idle
            } catch (e: Exception) {
                _updateState.value = UpdateState.Error(e.message ?: "Download failed")
            }
        }
    }
    
    private suspend fun downloadUpdate(context: Context, url: String): Result<File> = 
        withContext(Dispatchers.IO) {
            runCatching {
                val updatesDir = File(context.externalCacheDir, "updates").apply {
                    if (!exists()) mkdirs()
                    // Clean old APKs
                    listFiles()?.forEach { it.delete() }
                }
                
                val apkFile = File(updatesDir, "update.apk")
                
                client.prepareGet(url).execute { response ->
                    val contentLength = response.headers["Content-Length"]?.toLongOrNull() ?: -1L
                    val channel = response.bodyAsChannel()
                    
                    apkFile.outputStream().use { output ->
                        var downloadedBytes = 0L
                        val buffer = ByteArray(8 * 1024)
                        
                        while (!channel.isClosedForRead) {
                            val bytesRead = channel.readAvailable(buffer)
                            if (bytesRead <= 0) continue
                            
                            output.write(buffer, 0, bytesRead)
                            downloadedBytes += bytesRead
                            
                            val progress = if (contentLength > 0) {
                                (downloadedBytes.toFloat() / contentLength).coerceIn(0f, 1f)
                            } else {
                                -1f // Indeterminate
                            }
                            _updateState.value = UpdateState.Downloading(progress)
                        }
                    }
                }
                
                apkFile
            }
        }
    
    /**
     * Trigger the APK installation using Android's package installer.
     */
    fun installUpdate(context: Context, apkFile: File) {
        _updateState.value = UpdateState.Installing
        
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.FileProvider",
                apkFile
            )
        } else {
            Uri.fromFile(apkFile)
        }
        
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        
        context.startActivity(intent)
    }
    
    /**
     * Cancel an ongoing download.
     */
    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _updateState.value = UpdateState.Idle
    }
    
    /**
     * Reset the update state to idle.
     */
    fun resetState() {
        downloadJob?.cancel()
        downloadJob = null
        _updateState.value = UpdateState.Idle
    }
    
    /**
     * Get the currently cached release info if available.
     */
    fun getCachedReleaseInfo(): ReleaseInfo? = cachedReleaseInfo
}
