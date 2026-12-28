package com.psi.proofmewrong.utils

import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight best-effort update check against the public GitHub releases API.
 * Mirrors the DiskUsage NG pattern: never blocks startup, silently returns null on failure.
 */
object UpdateChecker {

    const val RELEASES_LATEST_URL =
        "https://api.github.com/repos/bartman081523/psi-proof-me-wrong/releases/latest"
    const val RELEASES_PAGE_URL =
        "https://github.com/bartman081523/psi-proof-me-wrong/releases/latest"

    data class ReleaseInfo(
        val tagName: String,
        val versionName: String
    )

    class ReleaseHttpResponse(val code: Int, val body: String?)

    fun fetchLatestRelease(): ReleaseInfo? {
        return try {
            val response = get(RELEASES_LATEST_URL)
            if (response.code != 200) return null
            parseLatestRelease(response.body)
        } catch (_: Throwable) {
            null
        }
    }

    internal fun get(url: String): ReleaseHttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "PsiProofMeWrong")
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }
            ReleaseHttpResponse(code, body)
        } finally {
            connection.disconnect()
        }
    }

    fun parseLatestRelease(json: String?): ReleaseInfo? {
        if (json.isNullOrBlank()) return null
        if (jsonBooleanField(json, "draft") == true) return null
        if (jsonBooleanField(json, "prerelease") == true) return null
        val tag = jsonStringField(json, "tag_name") ?: return null
        val version = parseVersionName(tag) ?: return null
        return ReleaseInfo(tagName = tag, versionName = version)
    }

    fun parseVersionName(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        val trimmed = tag.trim().removePrefix("v").removePrefix("V")
        val numeric = trimmed.takeWhile { it.isDigit() || it == '.' }
        if (numeric.isEmpty() || !numeric[0].isDigit() || numeric.endsWith(".")) return null
        val parts = numeric.split('.')
        if (parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
        return numeric
    }

    fun compareVersions(a: String, b: String): Int {
        val left = a.trim().removePrefix("v").removePrefix("V").split('.')
        val right = b.trim().removePrefix("v").removePrefix("V").split('.')
        val size = maxOf(left.size, right.size)
        for (i in 0 until size) {
            val l = left.getOrNull(i)?.toLongOrNull() ?: 0L
            val r = right.getOrNull(i)?.toLongOrNull() ?: 0L
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    fun isNewerVersion(current: String, latest: String?): Boolean {
        val latestParsed = parseVersionName(latest) ?: return false
        val currentParsed = parseVersionName(current) ?: return false
        return compareVersions(latestParsed, currentParsed) > 0
    }

    fun checkForUpdate(currentVersionName: String): ReleaseInfo? {
        val latest = fetchLatestRelease() ?: return null
        return if (isNewerVersion(currentVersionName, latest.versionName)) latest else null
    }

    private val stringFieldPattern = Regex("\"((?:\\\\.|[^\"\\\\])*)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
    private val booleanFieldPattern = Regex("\"((?:\\\\.|[^\"\\\\])*)\"\\s*:\\s*(true|false)")

    private fun jsonStringField(json: String, key: String): String? {
        for (match in stringFieldPattern.findAll(json)) {
            if (unescapeJsonString(match.groupValues[1]) == key) {
                return unescapeJsonString(match.groupValues[2])
            }
        }
        return null
    }

    private fun jsonBooleanField(json: String, key: String): Boolean? {
        for (match in booleanFieldPattern.findAll(json)) {
            if (unescapeJsonString(match.groupValues[1]) == key) {
                return match.groupValues[2].toBoolean()
            }
        }
        return null
    }

    private fun unescapeJsonString(value: String): String {
        if (!value.contains('\\')) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c != '\\' || i + 1 >= value.length) {
                out.append(c)
                i++
                continue
            }
            when (val next = value[i + 1]) {
                '"', '\\', '/' -> out.append(next)
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                else -> out.append(next)
            }
            i += 2
        }
        return out.toString()
    }
}
