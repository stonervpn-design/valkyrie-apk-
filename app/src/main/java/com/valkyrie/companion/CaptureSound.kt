package com.valkyrie.companion

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Capture-sound engine. Decodes an audio/video clip to PCM (Android MediaCodec),
 * hands the lead-in to the pure-Python melody extractor (capture_sound.py via
 * Chaquopy), and pushes the resulting Flipper Music Format tone to the Flipper
 * SD /ext/sounds over the existing BLE storage RPC. The Flipper piezo is
 * monophonic, so this is melody->tone, not audio playback.
 */
object CaptureSound {
    const val SOUNDS_DIR = "/ext/sounds"
    const val ACTIVE_PATH = "/ext/apps_data/valkyrie_companion/capture_sound.txt"

    data class Pcm(val bytes: ByteArray, val sampleRate: Int, val channels: Int)
    data class Tone(
        val ok: Boolean, val rtttl: String?, val fmf: String?,
        val notes: Int, val letters: String?, val error: String?,
    )
    data class YtAudio(
        val ok: Boolean, val url: String?, val headers: Map<String, String>,
        val title: String?, val error: String?,
    )

    val pythonReady: Boolean get() = PythonRuntime.isReady

    /** Decode the first [maxSeconds] of a local audio track (MP3, or MP4 audio) to 16-bit PCM. */
    fun decodeToPcm(ctx: Context, uri: Uri, maxSeconds: Double = 20.0): Pcm {
        val extractor = MediaExtractor()
        extractor.setDataSource(ctx, uri, null)
        return decodeExtractor(extractor, maxSeconds)
    }

    /** Decode the first [maxSeconds] of an HTTP(S) audio stream (e.g. a resolved YouTube
     *  audio URL) to 16-bit PCM — streamed, not downloaded. Call off the main thread. */
    fun decodeToPcmUrl(url: String, headers: Map<String, String>, maxSeconds: Double = 20.0): Pcm {
        // YouTube audio URLs are range-based DASH streams; MediaExtractor streaming them
        // directly often reads 0 frames (empty PCM -> "no melody detected"). Download the
        // leading chunk to a temp file and decode locally — far more reliable. Cap the
        // download so a long track doesn't pull the whole file; we only analyse the lead-in.
        val tmp = File.createTempFile("valkyriecap_", ".audio")
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            headers.forEach { (k, v) -> runCatching { conn.setRequestProperty(k, v) } }
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            var got = 0L
            val cap = 6L * 1024 * 1024
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (got < cap) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); got += n
                    }
                }
            }
            runCatching { conn.disconnect() }
            Log.i("CaptureSound", "yt audio downloaded $got bytes -> ${tmp.absolutePath}")
            val extractor = MediaExtractor()
            extractor.setDataSource(tmp.absolutePath)
            return decodeExtractor(extractor, maxSeconds)
        } finally {
            runCatching { tmp.delete() }
        }
    }

    private fun decodeExtractor(extractor: MediaExtractor, maxSeconds: Double): Pcm {
        var track = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; format = f; break }
        }
        val fmt = format ?: run { extractor.release(); throw IllegalArgumentException("no audio track in that file") }
        extractor.selectTrack(track)
        val mime = fmt.getString(MediaFormat.KEY_MIME)!!
        val sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(fmt, null, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        val out = ByteArrayOutputStream()
        val maxUs = (maxSeconds * 1_000_000).toLong()
        var inEos = false
        var outEos = false
        try {
            while (!outEos) {
                if (!inEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val ib = codec.getInputBuffer(inIdx)!!
                        val sz = extractor.readSampleData(ib, 0)
                        val pts = extractor.sampleTime
                        if (sz < 0 || pts >= maxUs) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sz, pts, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    if (info.size > 0) {
                        val ob = codec.getOutputBuffer(outIdx)!!
                        ob.position(info.offset)
                        val chunk = ByteArray(info.size)
                        ob.get(chunk)
                        out.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outEos = true
                }
            }
        } finally {
            try { codec.stop() } catch (_: Throwable) {}
            codec.release()
            extractor.release()
        }
        return Pcm(out.toByteArray(), sampleRate, channels)
    }

    /** Run the melody extractor in Chaquopy. Returns tone strings or an error (never throws). */
    fun convert(pcm: Pcm, name: String): Tone = try {
        val py = PythonRuntime.module("capture_sound")
        val js = py.callAttr("convert_json", pcm.bytes, pcm.sampleRate, pcm.channels, 16, name).toString()
        val o = JSONObject(js)
        if (o.optBoolean("ok")) {
            val letters = o.optJSONArray("letters")
                ?.let { a -> (0 until a.length()).joinToString(" ") { a.optString(it) } }
            Log.i("CaptureSound", "convert: pcm=${pcm.bytes.size}B sr=${pcm.sampleRate} ch=${pcm.channels} -> notes=${o.optInt("n_notes")}")
            Tone(true, o.optString("rtttl"), o.optString("fmf"), o.optInt("n_notes"), letters, null)
        } else {
            Tone(false, null, null, 0, null, o.optString("error", "convert failed"))
        }
    } catch (t: Throwable) {
        Tone(false, null, null, 0, null, t.message ?: "python error")
    }

    /** Resolve a YouTube/site URL to a direct audio-stream URL + headers via yt-dlp
     *  (Chaquopy). Never throws. Reliability tracks yt-dlp vs YouTube changes. */
    fun ytResolve(pageUrl: String): YtAudio = try {
        val py = PythonRuntime.module("yt_fetch")
        val o = JSONObject(py.callAttr("audio_json", pageUrl).toString())
        if (o.optBoolean("ok")) {
            val h = HashMap<String, String>()
            o.optJSONObject("headers")?.let { jh -> jh.keys().forEach { k -> h[k] = jh.optString(k) } }
            YtAudio(true, o.optString("url"), h, o.optString("title"), null)
        } else {
            YtAudio(false, null, emptyMap(), null, o.optString("error", "yt-dlp failed"))
        }
    } catch (t: Throwable) {
        YtAudio(false, null, emptyMap(), null, t.message ?: "python error")
    }

    fun sanitize(name: String): String {
        val s = name.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(24)
        return s.ifEmpty { "ValkyrieCap" }
    }

    /** Push the .fmf to /ext/sounds; returns the stored base name (no extension) or null. */
    suspend fun push(fle: FlipperBle, name: String, fmf: String): String? {
        val safe = sanitize(name)
        fle.storageMkdir(SOUNDS_DIR)
        val ok = fle.storageWrite("$SOUNDS_DIR/$safe.fmf", fmf.toByteArray(Charsets.US_ASCII))
        return if (ok) safe else null
    }

    /** Mark which /ext/sounds file the firmware should play on a Sub-GHz capture. */
    suspend fun setActive(fle: FlipperBle, baseName: String): Boolean {
        fle.storageMkdir("/ext/apps_data/valkyrie_companion")
        return fle.storageWrite(ACTIVE_PATH, "$SOUNDS_DIR/$baseName.fmf\n".toByteArray(Charsets.US_ASCII))
    }

    /** List the .fmf tone base-names already on the Flipper SD. */
    suspend fun listSounds(fle: FlipperBle): List<String> =
        fle.storageList(SOUNDS_DIR)
            ?.filter { !it.isDir && it.name.endsWith(".fmf", true) }
            ?.map { it.name.dropLast(4) }
            ?.sorted()
            ?: emptyList()
}
