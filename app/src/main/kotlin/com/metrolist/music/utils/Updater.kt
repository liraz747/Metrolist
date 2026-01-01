package com.metrolist.music.utils

import com.metrolist.music.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import org.json.JSONObject

import com.metrolist.music.utils.ReleaseInfo

object Updater {
    private val client = HttpClient()
    var lastCheckTime = -1L
        private set

    suspend fun getLatestVersionName(): Result<String> =
        getLatestReleaseInfo().map { it.versionName }

    suspend fun getLatestReleaseInfo(): Result<ReleaseInfo> =
        runCatching {
            val response =
                client.get("https://api.github.com/repos/liraz747/Metrolist/releases/latest")
                    .bodyAsText()
            val json = JSONObject(response)
            val versionName = json.getString("name")
            val changelog = json.optString("body", "")
            lastCheckTime = System.currentTimeMillis()
            
            val downloadUrl = getLatestDownloadUrl()
            
            ReleaseInfo(versionName, changelog, downloadUrl)
        }

    fun getLatestDownloadUrl(): String {
        val baseUrl = "https://github.com/liraz747/Metrolist/releases/latest/download/"
        val architecture = BuildConfig.ARCHITECTURE
        return if (architecture == "universal") {
            baseUrl + "Metrolist.apk"
        } else {
            baseUrl + "app-${architecture}-release.apk"
        }
    }
}
