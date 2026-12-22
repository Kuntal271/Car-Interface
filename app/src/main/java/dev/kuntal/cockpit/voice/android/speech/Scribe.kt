package dev.kuntal.cockpit.voice.android.speech

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** The words of a piece of speech, and where in it the last one ends. */
data class Transcript(val text: String, val lastWordMs: Int)

/** The service will not take this key (or its credit is used up): asking again does not help. */
class KeyRefused(message: String) : IOException(message)

/** Speech in, words out. [write] blocks; [cancel] (any thread) makes it fail at once. */
interface Scribe {
    /** [hints]: names likely to be said. [first]: nothing has come back yet in this listen, so it gives up sooner. */
    @Throws(IOException::class)
    fun write(wav: ByteArray, hints: List<String>, first: Boolean): Transcript
    fun cancel()
}

/**
 * ElevenLabs Scribe v3, one request per piece of speech (docs/SPEECH.md has what was measured and why this one). Told that the speech is
 * English with Hindi in it, which is how it writes the English words of a Hinglish sentence in Latin letters.
 */
class ElevenScribe(private val key: String, private val url: String = URL_STT) : Scribe {
    @Volatile private var open: HttpURLConnection? = null

    override fun write(wav: ByteArray, hints: List<String>, first: Boolean): Transcript {
        val c = URL(url).openConnection() as HttpURLConnection
        open = c
        try {
            val body = Form().apply {
                FIELDS.forEach { (k, v) -> field(k, v) }
                hints.forEach { field("keyterms", it) }
                file(wav)
            }
            c.requestMethod = "POST"
            c.connectTimeout = if (first) FIRST_CONNECT_MS else CONNECT_MS
            c.readTimeout = if (first) FIRST_READ_MS else READ_MS
            c.doOutput = true
            c.setRequestProperty("xi-api-key", key)
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=${body.boundary}")
            val bytes = body.bytes()
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            if (code in REFUSED) throw KeyRefused("http $code")
            if (code != HttpURLConnection.HTTP_OK) throw IOException("http $code")
            // Read to the end and closed, not disconnected: the next request of this sentence then goes over the same connection.
            return parse(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
        } catch (e: IOException) {
            c.disconnect()
            throw e
        } finally {
            if (open === c) open = null
        }
    }

    // On its own thread: closing a secure connection writes to the network, which the main thread may not do.
    override fun cancel() { open?.let { c -> Thread({ runCatching { c.disconnect() } }, "meg-ears-cancel").start() } }

    private class Form {
        val boundary: String = UUID.randomUUID().toString()
        private val out = java.io.ByteArrayOutputStream()

        fun field(name: String, value: String) = text("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")

        fun file(wav: ByteArray) {
            text("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
            out.write(wav)
            text("\r\n--$boundary--\r\n")
        }

        fun bytes(): ByteArray = out.toByteArray()
        private fun text(s: String) = out.write(s.toByteArray())
    }

    companion object {
        const val URL_STT = "https://api.elevenlabs.io/v1/speech-to-text"
        private val FIELDS = listOf(
            "model_id" to "scribe_v3", "language_code" to "en", "secondary_language_codes" to "hi",
            "timestamps_granularity" to "word", "tag_audio_events" to "false",
        )
        private const val FIRST_CONNECT_MS = 1_500
        private const val FIRST_READ_MS = 2_500
        private const val CONNECT_MS = 2_500
        private const val READ_MS = 4_000
        private const val MS = 1_000
        // Not allowed, out of credit, or forbidden here: the same answer would come next time.
        private val REFUSED = setOf(HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_PAYMENT_REQUIRED, HttpURLConnection.HTTP_FORBIDDEN)

        /** The service's answer. An answer that is not what was agreed (a proxy's error page with a 200) is a failed request. */
        fun parse(json: String): Transcript = try {
            val o = JSONObject(json)
            val words = o.optJSONArray("words")
            val last = (0 until (words?.length() ?: 0)).mapNotNull { words?.optJSONObject(it) }.lastOrNull { it.optString("type") == "word" }
            Transcript(o.getString("text").trim(), ((last?.optDouble("end", 0.0) ?: 0.0) * MS).toInt())
        } catch (e: JSONException) {
            throw IOException("not a transcript", e)
        }
    }
}
