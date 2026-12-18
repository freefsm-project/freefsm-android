package org.freefsm.android.updates

import android.util.JsonReader
import android.util.JsonToken
import java.io.IOException
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private const val LATEST = "https://api.github.com/repos/freefsm-project/freefsm-android/releases/latest"

internal suspend fun checkGitHub(installed: String): CheckResult = withContext(Dispatchers.IO) {
    try {
        val request = URL(LATEST).openConnection() as HttpsURLConnection
        request.instanceFollowRedirects = false
        request.useCaches = false
        request.connectTimeout = 10_000
        request.readTimeout = 10_000
        request.setRequestProperty("User-Agent", "FreeFSM-Android")
        request.setRequestProperty("Accept", "application/vnd.github+json")
        suspendCancellableCoroutine<CheckResult> { pending ->
            pending.invokeOnCancellation { Dispatchers.IO.dispatch(pending.context, Runnable { request.disconnect() }) }
            try {
                if (pending.isActive) pending.resume(fetch(request, installed))
            } finally {
                request.disconnect()
            }
        }
    } catch (_: IOException) {
        Unavailable
    } catch (_: SecurityException) {
        Unavailable
    }
}

private fun fetch(request: HttpsURLConnection, installed: String): CheckResult {
    if (request.responseCode != 200) return Unavailable
    return request.inputStream.use { readRelease(it, installed) }
}

internal fun readRelease(input: InputStream, installed: String): CheckResult {
    try {
        // Bound even compressed or chunked responses before parsing.
        val bytes = ByteArray(512 * 1024)
        var count = 0
        while (count < bytes.size) {
            val next = input.read(bytes, count, bytes.size - count)
            if (next < 0) break
            count += next
        }
        if (count == bytes.size) return Unavailable
        val json = JsonReader(bytes.inputStream(0, count).reader())
        var tag: String? = null
        var draft: Boolean? = null
        var prerelease: Boolean? = null
        var notes = ""
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "tag_name" -> tag = json.nextString()
                "draft" -> draft = json.nextBoolean()
                "prerelease" -> prerelease = json.nextBoolean()
                "body" -> if (json.peek() == JsonToken.NULL) json.nextNull() else notes = json.nextString()
                else -> json.skipValue()
            }
        }
        json.endObject()
        if (json.peek() != JsonToken.END_DOCUMENT) return Unavailable
        return stableRelease(installed, tag ?: return Unavailable, draft != false, prerelease != false, notes)
    } catch (_: IOException) {
        return Unavailable
    } catch (_: IllegalStateException) {
        return Unavailable
    }
}
