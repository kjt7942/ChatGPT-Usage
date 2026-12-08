package com.guberdev.codexusage

import org.json.JSONObject

internal data class GitHubUpdate(val version: String, val apkUrl: String) {
    companion object {
        private const val REPO = "kjt7942/ChatGPT-Usage"
        private const val ASSET = "ChatGPT-Usage.apk"
        private val releaseTag = Regex("""v(\d{1,5}\.\d{1,5}\.\d{1,5})""")

        fun find(currentVersion: String): GitHubUpdate? {
            val response = try {
                CodexHttp.request("GET", "https://api.github.com/repos/$REPO/releases/latest")
            } catch (error: HttpStatusException) {
                if (error.statusCode == 404) return null
                throw error
            }
            val release = JSONObject(response)
            val tag = release.getString("tag_name")
            val version = releaseTag.matchEntire(tag)?.groupValues?.get(1) ?: return null
            val current = currentVersion.split('.').mapNotNull(String::toIntOrNull)
            if (current.size != 3) return null
            val candidate = version.split('.').map(String::toInt)
            val difference = candidate.zip(current).firstOrNull { (a, b) -> a != b }
            if (difference == null || difference.first < difference.second) return null
            val assets = release.optJSONArray("assets") ?: return null
            if ((0 until assets.length()).none {
                assets.optJSONObject(it)?.optString("name") == ASSET
            }) return null
            return GitHubUpdate(version, "https://github.com/$REPO/releases/download/$tag/$ASSET")
        }
    }
}
