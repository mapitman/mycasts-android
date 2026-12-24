package com.bugzapperlabs.mycasts.wear.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

// The enclosure URL comes from a third-party feed, so the size it can write is capped.
private const val MAX_EPISODE_BYTES = 1L shl 30
private const val BUFFER_BYTES = 64 * 1024

/** Downloads one episode to [download]'s target (issue #324). The bytes go to a temporary file that
 *  is renamed only once complete, so a partial file is never mistaken for an episode. */
class EpisodeFileDownloader(
    private val client: OkHttpClient = OkHttpClient(),
    private val maxBytes: Long = MAX_EPISODE_BYTES,
) {
    suspend fun download(url: String, target: File) = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val temporary = File.createTempFile("episode", ".part", target.parentFile)
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) throw IOException("HTTP ${response.code}")
                temporary.outputStream().use { output ->
                    val input = body.byteStream()
                    val buffer = ByteArray(BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) throw IOException("Episode is larger than $maxBytes bytes")
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (!temporary.renameTo(target)) throw IOException("Could not move the download into place")
        } finally {
            temporary.delete()
        }
    }
}
