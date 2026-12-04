package com.epicscanner.offline.data.update

import org.json.JSONObject

object UpdatePolicy {

    fun isHttpsUrl(url: String): Boolean =
        url.trim().startsWith("https://", ignoreCase = true)

    fun parseManifestJson(rawJson: String): AppUpdateManifest {
        val obj = JSONObject(rawJson)
        val latestVersionCode = obj.getInt("latestVersionCode")
        val latestVersionName = obj.getString("latestVersionName").trim()
        val minRequired = obj.optInt("minRequiredVersionCode", latestVersionCode)
        val apkUrl = obj.getString("apkUrl").trim()
        val sha256 = obj.optString("apkSha256", "").trim().lowercase().ifEmpty { null }
        val sizeBytes = if (obj.has("apkSizeBytes") && !obj.isNull("apkSizeBytes")) {
            obj.getLong("apkSizeBytes").takeIf { it > 0L }
        } else {
            null
        }
        val notes = obj.optString("releaseNotes", "A new version of EPIC Scanner is available.").trim()
        val forceUpdate = obj.optBoolean("forceUpdate", true)

        require(latestVersionCode > 0) { "Invalid latestVersionCode: $latestVersionCode" }
        require(latestVersionName.isNotEmpty()) { "Missing latestVersionName" }
        require(isHttpsUrl(apkUrl)) { "Update APK URL must use HTTPS" }
        if (sha256 != null) {
            require(sha256.length == 64 && sha256.all { it in '0'..'9' || it in 'a'..'f' }) {
                "Invalid apkSha256 format"
            }
        }

        return AppUpdateManifest(
            latestVersionCode = latestVersionCode,
            latestVersionName = latestVersionName,
            minRequiredVersionCode = minRequired,
            apkUrl = apkUrl,
            apkSha256 = sha256,
            apkSizeBytes = sizeBytes,
            releaseNotes = notes,
            forceUpdate = forceUpdate,
        )
    }

    fun toJsonString(manifest: AppUpdateManifest): String {
        return JSONObject().apply {
            put("latestVersionCode", manifest.latestVersionCode)
            put("latestVersionName", manifest.latestVersionName)
            put("minRequiredVersionCode", manifest.minRequiredVersionCode)
            put("apkUrl", manifest.apkUrl)
            put("apkSha256", manifest.apkSha256)
            put("apkSizeBytes", manifest.apkSizeBytes)
            put("releaseNotes", manifest.releaseNotes)
            put("forceUpdate", manifest.forceUpdate)
        }.toString()
    }

    fun requiresMandatoryUpdate(manifest: AppUpdateManifest, currentVersionCode: Int): Boolean {
        if (manifest.latestVersionCode <= currentVersionCode) return false
        return manifest.forceUpdate || currentVersionCode < manifest.minRequiredVersionCode
    }
}
