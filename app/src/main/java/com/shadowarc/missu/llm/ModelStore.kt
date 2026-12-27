package com.shadowarc.missu.llm

import android.content.Context
import android.net.Uri
import com.shadowarc.missu.core.ModelSpec
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Model files in app-private storage + resumable download (HuggingFace) + import of a GGUF you already have. */
class ModelStore(private val ctx: Context) {
    val dir: File = File(ctx.filesDir, "models").apply { mkdirs() }
    @Volatile private var cancel = false

    fun fileFor(spec: ModelSpec) = File(dir, spec.file)
    fun isInstalled(spec: ModelSpec) = fileFor(spec).let { it.isFile && it.length() >= spec.minBytes }
    fun delete(spec: ModelSpec) { fileFor(spec).delete(); File(dir, spec.file + ".part").delete() }
    fun cancelDownload() { cancel = true }
    fun freeStorageMb(): Long = dir.usableSpace shr 20

    /** returns null on success, else an error text. onProgress(downloadedBytes, totalBytes). Resumes a half download. */
    fun download(spec: ModelSpec, onProgress: (Long, Long) -> Unit): String? {
        cancel = false
        if (freeStorageMb() < spec.sizeMb + 200) return "Storage kam hai: ${spec.sizeMb + 200} MB free chahiye."
        val part = File(dir, spec.file + ".part")
        try {
            var have = if (part.exists()) part.length() else 0L
            val c = URL(spec.url).openConnection() as HttpURLConnection
            c.connectTimeout = 20000; c.readTimeout = 30000; c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "MissuAI-Android")
            if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
            val code = c.responseCode
            if (code == 416) { part.renameTo(fileFor(spec)); return null }                 // already complete
            if (code != 200 && code != 206) return "Download fail (HTTP $code). Internet / link check karo."
            if (code == 200) have = 0L                                                       // server ignored Range -> restart
            val total = have + c.contentLengthLong.coerceAtLeast(0)
            FileOutputStream(part, have > 0).use { out ->
                c.inputStream.use { inp ->
                    val buf = ByteArray(256 * 1024); var done = have; var lastTick = 0L
                    while (true) {
                        if (cancel) return "Download roka gaya (baad me resume ho jayega)."
                        val n = inp.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val now = System.currentTimeMillis(); if (now - lastTick > 300) { lastTick = now; onProgress(done, total) }
                    }
                    onProgress(done, total)
                }
            }
            if (part.length() < spec.minBytes) return "File adhoori hai (${part.length() shr 20} MB). Dobara try karo."
            if (!part.renameTo(fileFor(spec))) return "File save nahi hui."
            return null
        } catch (e: Exception) { return "Download error: ${e.message}" }
    }

    /** copy a .gguf picked with the system file picker into the model folder */
    fun import(uri: Uri, name: String): String? = try {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        ctx.contentResolver.openInputStream(uri)!!.use { inp -> FileOutputStream(File(dir, safe)).use { inp.copyTo(it, 256 * 1024) } }
        null
    } catch (e: Exception) { "Import fail: ${e.message}" }

    fun importedFiles(): List<File> = dir.listFiles { f -> f.isFile && f.name.endsWith(".gguf") }?.toList() ?: emptyList()
}
