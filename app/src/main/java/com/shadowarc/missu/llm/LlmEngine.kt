package com.shadowarc.missu.llm

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shadowarc.missu.core.ModelSpec
import com.shadowarc.missu.core.Models
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/** Loads / runs / UNLOADS the on-device model. All native calls run on one thread; unload really frees the RAM. */
class LlmEngine(private val ctx: Context) {
    enum class State { UNLOADED, LOADING, READY, UNLOADING, ERROR }

    var state by mutableStateOf(State.UNLOADED); private set
    var error by mutableStateOf(""); private set
    var loadedId by mutableStateOf<String?>(null); private set
    var ctxSize by mutableStateOf(0); private set
    var lastLoadMs by mutableStateOf(0L); private set
    @Volatile var lastUsed = System.currentTimeMillis()

    private var handle = 0L
    private val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "missu-llm").apply { priority = Thread.NORM_PRIORITY } }.asCoroutineDispatcher()

    fun totalRamMb(): Int { val mi = ActivityManager.MemoryInfo(); (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi); return (mi.totalMem shr 20).toInt() }
    fun availRamMb(): Int { val mi = ActivityManager.MemoryInfo(); (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi); return (mi.availMem shr 20).toInt() }

    /** resident memory of this app process (model weights + KV cache show up here) */
    fun rssMb(): Int = try {
        File("/proc/self/status").readLines().firstOrNull { it.startsWith("VmRSS:") }?.split(Regex("\\s+"))?.get(1)?.toInt()?.div(1024) ?: 0
    } catch (e: Exception) { 0 }

    suspend fun load(spec: ModelSpec, file: File): Boolean = withContext(dispatcher) {
        if (handle != 0L && loadedId == spec.id) { state = State.READY; return@withContext true }
        freeNow()
        state = State.LOADING; error = ""
        val t0 = System.currentTimeMillis()
        val nCtx = Models.ctxFor(spec, availRamMb())
        val cores = Runtime.getRuntime().availableProcessors()
        val threads = (cores / 2).coerceIn(2, 6)                     // octa-core: use the 4 fast cores, leave the rest for UI/voice
        val h = try { Native.load(file.absolutePath, nCtx, threads, true) } catch (e: Throwable) { error = "native: ${e.message}"; 0L }
        if (h == 0L) { if (error.isEmpty()) error = Native.lastError(); state = State.ERROR; return@withContext false }
        handle = h; loadedId = spec.id; ctxSize = nCtx; lastLoadMs = System.currentTimeMillis() - t0
        lastUsed = System.currentTimeMillis(); state = State.READY
        true
    }

    /** messages = (role, content) pairs; onToken gets valid UTF-8 text pieces and returns false to stop. */
    suspend fun chat(messages: List<Pair<String, String>>, thinkOff: Boolean, maxNew: Int, onToken: (String) -> Boolean): String = withContext(dispatcher) {
        val h = handle
        if (h == 0L) return@withContext "ERR: model not loaded"
        lastUsed = System.currentTimeMillis()
        val prefix = if (thinkOff) "<think>\n\n</think>\n\n" else ""
        val out = Native.chat(h, messages.map { it.first }.toTypedArray(), messages.map { it.second }.toTypedArray(), prefix, maxNew, 0.7f,
            TokenCallback { bytes -> onToken(String(bytes, Charsets.UTF_8)) })
        lastUsed = System.currentTimeMillis()
        out
    }

    fun stopGenerating() { val h = handle; if (h != 0L) Native.stop(h) }

    /** Free the model from RAM (called on close, idle timeout, low memory). */
    suspend fun unload() = withContext(dispatcher) { freeNow() }

    private fun freeNow() {
        if (handle != 0L) { state = State.UNLOADING; Native.free(handle); handle = 0L }
        loadedId = null; ctxSize = 0; state = State.UNLOADED
    }
}
