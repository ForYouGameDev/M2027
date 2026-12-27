package com.shadowarc.missu

import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shadowarc.missu.agent.Agent
import com.shadowarc.missu.agent.MissuAccessibilityService
import com.shadowarc.missu.core.*
import com.shadowarc.missu.llm.LlmEngine
import com.shadowarc.missu.llm.ModelStore
import com.shadowarc.missu.voice.Listener
import com.shadowarc.missu.voice.Speaker
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime

class ChatMsg(val text: String, val fromUser: Boolean)

/**
 * The brain: decides per message —
 *  1) "yaad rakhna ..." -> memory,  2) phone command -> Agent,  3) small question -> QuickBot (instant, LLM keeps loading in parallel),
 *  4) everything else -> on-device LLM streamed sentence-by-sentence into the voice.
 */
class Brain(private val app: Application) {
    val prefs = Prefs(app)
    val store = ModelStore(app)
    val llm = LlmEngine(app)
    private val ui = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val messages = mutableStateListOf<ChatMsg>()
    var streaming by mutableStateOf("")
    var caption by mutableStateOf("Namaste! Main Missu hoon ☺")
    var emotion by mutableStateOf(Emotion.NEUTRAL)
    var speaking by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var level by mutableStateOf(0f)
    var needA11yHint by mutableStateOf(false)
    var downloads by mutableStateOf<Map<String, Float>>(emptyMap())
    var notice by mutableStateOf("")

    val speaker = Speaker(app, prefs) { on -> ui.post { speaking = on; if (!on && !busy && !listening) emotion = Emotion.NEUTRAL } }
    val agent = Agent(app) { q -> confirmByVoice(q) }
    private val listener = Listener(app, object : Listener.Callbacks {
        override fun onPartial(text: String) { ui.post { caption = text } }
        override fun onFinal(text: String) { ui.post { caption = text; onUser(text, true) } }
        override fun onError(message: String) { ui.post { caption = message; if (!busy) emotion = Emotion.NEUTRAL } }
        override fun onLevel(rmsDb: Float) { ui.post { level = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f) } }
        override fun onListening(on: Boolean) { ui.post { listening = on; if (on) emotion = Emotion.LISTENING } }
    })

    private val facts = mutableListOf<String>()
    private var confirmWaiter: CompletableDeferred<Boolean>? = null
    private var job: Job? = null
    @Volatile private var stopGen = false
    private val chatFile = File(app.filesDir, "chat.json")
    private val factsFile = File(app.filesDir, "facts.json")

    init {
        loadChat(); loadFacts()
        warmUp()                                                       // LLM starts loading right away, UI is usable meanwhile
        scope.launch {                                                 // idle unload: give RAM back when not chatting
            while (isActive) {
                delay(30_000)
                val min = prefs.idleUnloadMin
                if (min > 0 && llm.state == LlmEngine.State.READY && !busy && !speaking && System.currentTimeMillis() - llm.lastUsed > min * 60_000L) llm.unload()
            }
        }
    }

    // ---------- model handling
    fun selectedSpec(): ModelSpec? {
        prefs.customModelFile?.let { f -> val file = File(store.dir, f); if (file.isFile) return ModelSpec("custom", f, "", f, (file.length() shr 20).toInt(), 1, 1.5, 28, f.contains("3.5")) }
        return Models.byId(prefs.modelId) ?: Models.recommended(llm.totalRamMb())
    }
    fun specFile(spec: ModelSpec) = if (spec.id == "custom") File(store.dir, spec.file) else store.fileFor(spec)
    fun modelReady(): Boolean = selectedSpec()?.let { if (it.id == "custom") specFile(it).isFile else store.isInstalled(it) } == true

    fun warmUp() {
        val spec = selectedSpec() ?: return
        if (!modelReady() || llm.state == LlmEngine.State.LOADING || llm.state == LlmEngine.State.READY && llm.loadedId == spec.id) return
        scope.launch(Dispatchers.Default) { llm.load(spec, specFile(spec)) }
    }

    fun unloadModel(reason: String = "manual") { scope.launch { llm.unload(); notice = "Model RAM se hata diya ($reason)." } }

    fun useModel(spec: ModelSpec) {
        prefs.customModelFile = null; prefs.modelId = spec.id
        scope.launch { llm.unload(); warmUp() }
    }
    fun useCustom(file: File) { prefs.customModelFile = file.name; scope.launch { llm.unload(); warmUp() } }

    fun download(spec: ModelSpec) {
        if (downloads.containsKey(spec.id)) return
        downloads = downloads + (spec.id to 0f)
        scope.launch(Dispatchers.IO) {
            val err = store.download(spec) { d, t -> ui.post { downloads = downloads + (spec.id to if (t > 0) d.toFloat() / t else 0f) } }
            ui.post {
                downloads = downloads - spec.id
                notice = err ?: "${spec.label.substringBefore(" —")} download ho gaya ✔"
                if (err == null && prefs.modelId == null) { prefs.modelId = spec.id }
                if (err == null) warmUp()
            }
        }
    }
    fun cancelDownload() = store.cancelDownload()
    fun deleteModel(spec: ModelSpec) { scope.launch { if (llm.loadedId == spec.id) llm.unload(); store.delete(spec); notice = "Model delete ho gaya." } }
    fun importModel(uri: Uri, name: String) {
        scope.launch(Dispatchers.IO) {
            val err = store.import(uri, if (name.endsWith(".gguf")) name else "$name.gguf")
            ui.post { notice = err ?: "Import ho gaya — Models me 'Use' dabao."; }
        }
    }

    // ---------- speech input
    fun toggleListen(lang: String = "hi-IN") {
        if (listening) { listener.stop(); return }
        speaker.stop(); llm.stopGenerating(); stopGen = true
        listener.start(lang)
    }

    // ---------- main entry
    fun onUser(raw: String, viaVoice: Boolean = false) {
        val text = raw.trim(); if (text.isEmpty()) return
        speaker.stop(); stopGen = true; llm.stopGenerating()
        messages.add(ChatMsg(text, true)); saveChat()
        confirmWaiter?.let { w -> confirmWaiter = null; w.complete(Safety.isYes(text)); return }
        job?.cancel()
        job = scope.launch {
            Remember.parse(text)?.let { fact -> facts.add(fact); saveFacts(); say("Theek hai, yaad rakh lungi: $fact", Emotion.HAPPY); return@launch }
            Commands.parse(text)?.let { cmd ->
                busy = true; emotion = Emotion.THINKING
                try {
                    if (cmd is Command.Stop) { llm.stopGenerating(); speaker.stop() }
                    val r = agent.run(cmd)
                    if (r.needsAccessibility) needA11yHint = true
                    say(r.text, r.emotion)
                } finally { busy = false }
                return@launch
            }
            QuickBot.answer(text, LocalDateTime.now(), "Missu", userName())?.let { q ->
                say(q.text, q.emotion)
                warmUp()                                               // quick answer was instant; LLM loads in parallel for the next question
                return@launch
            }
            askLlm(text)
        }
    }

    private fun userName(): String? = facts.lastOrNull { it.startsWith("User's name is ") }?.removePrefix("User's name is ")

    private fun say(text: String, emo: Emotion) {
        emotion = emo; caption = text
        messages.add(ChatMsg(text, false)); saveChat()
        if (prefs.speakReplies) { val sp = SentenceSplitter(); (sp.push("$text ") + listOfNotNull(sp.flush())).forEach { speaker.speak(it) } }
    }

    private suspend fun confirmByVoice(question: String): Boolean {
        val w = CompletableDeferred<Boolean>(); confirmWaiter = w
        say(question, Emotion.CURIOUS)
        val ans = withTimeoutOrNull(25_000) { w.await() } ?: false
        confirmWaiter = null
        return ans
    }

    private suspend fun askLlm(text: String) {
        val spec = selectedSpec()
        if (spec == null || !modelReady()) { say("Mere paas abhi koi AI model nahi hai. Neeche 'Models' dabao aur ek model download karo.", Emotion.SAD); return }
        busy = true; emotion = Emotion.THINKING; stopGen = false
        try {
            if (llm.state != LlmEngine.State.READY || llm.loadedId != spec.id) {
                warmUp()
                val t0 = System.currentTimeMillis(); var filler = false
                while ((llm.state == LlmEngine.State.LOADING || llm.state == LlmEngine.State.UNLOADED || llm.state == LlmEngine.State.UNLOADING) && System.currentTimeMillis() - t0 < 150_000) {
                    delay(200)
                    if (!filler && System.currentTimeMillis() - t0 > 3000) { filler = true; caption = "Ek second, soch rahi hoon…"; if (prefs.speakReplies) speaker.speak("Ek second, soch rahi hoon.") }
                }
                if (llm.state != LlmEngine.State.READY) { say("Model load nahi ho paaya: ${llm.error.ifBlank { "pata nahi kyu" }}. Chhota model try karo.", Emotion.SAD); return }
            }
            val now = LocalDateTime.now()
            val history = messages.dropLast(1).takeLast(8).map { (if (it.fromUser) "user" else "assistant") to it.text }
            val msgs: List<Pair<String, String>> = buildList {
                add("system" to Persona.system(now, facts, prefs.devanagari)); addAll(history); add("user" to text)
            }
            val splitter = SentenceSplitter(); val sb = StringBuilder()
            val out = llm.chat(msgs, spec.thinkOff, 200) { piece ->
                if (stopGen) return@chat false
                sb.append(piece)
                val snapshot = sb.toString(); ui.post { streaming = snapshot; caption = snapshot.takeLast(160) }
                if (prefs.speakReplies) splitter.push(piece).forEach { speaker.speak(it) }           // Missu starts talking while the model is still writing
                true
            }
            if (!stopGen && prefs.speakReplies) splitter.flush()?.let { speaker.speak(it) }
            val finalText = (if (out.startsWith("ERR:")) "Kuch gadbad ho gayi (${out.removePrefix("ERR:").trim()})." else sb.toString())
                .replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "").trim()
            streaming = ""
            if (finalText.isNotEmpty()) { messages.add(ChatMsg(finalText, false)); saveChat(); emotion = Emotions.forText(finalText); caption = finalText }
        } finally { busy = false; streaming = "" }
    }

    // ---------- persistence (plain JSON files)
    private fun saveChat() {
        try {
            val a = JSONArray(); messages.takeLast(80).forEach { a.put(JSONObject().put("t", it.text).put("u", it.fromUser)) }; chatFile.writeText(a.toString())
        } catch (_: Exception) {}
    }
    private fun loadChat() {
        try {
            if (chatFile.isFile) { val a = JSONArray(chatFile.readText()); for (i in 0 until a.length()) { val o = a.getJSONObject(i); messages.add(ChatMsg(o.getString("t"), o.getBoolean("u"))) } }
        } catch (_: Exception) {}
    }
    private fun saveFacts() {
        try { factsFile.writeText(JSONArray(facts.takeLast(60)).toString()) } catch (_: Exception) {}
    }
    private fun loadFacts() {
        try { if (factsFile.isFile) { val a = JSONArray(factsFile.readText()); for (i in 0 until a.length()) facts.add(a.getString(i)) } } catch (_: Exception) {}
    }
    fun clearChat() { messages.clear(); chatFile.delete(); caption = "Chat saaf ho gayi." }
    fun factsList(): List<String> = facts.toList()
    fun forget(i: Int) { if (i in facts.indices) { facts.removeAt(i); saveFacts() } }

    fun a11yEnabled() = MissuAccessibilityService.isEnabled()

    /** screen closed by the user: stop talking/listening/generating and give the model's RAM back (speaker stays usable for next start) */
    fun onClose() {
        job?.cancel(); agent.cancel(); stopGen = true; llm.stopGenerating(); listener.stop(); speaker.stop()
        runBlocking { withTimeoutOrNull(4000) { llm.unload() } }
    }

    /** app is closing: stop everything, then free the model */
    fun shutdown() {
        job?.cancel(); agent.cancel(); stopGen = true; llm.stopGenerating(); listener.stop(); speaker.shutdown()
        runBlocking { llm.unload() }
    }
}
