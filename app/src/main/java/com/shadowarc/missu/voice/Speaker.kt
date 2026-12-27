package com.shadowarc.missu.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shadowarc.missu.Prefs
import com.shadowarc.missu.core.SentenceSplitter
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Offline female-leaning voice through the phone's TTS engine (Google/Samsung voice packs), anime-style pitch, sentence-by-sentence queue. */
class Speaker(ctx: Context, private val prefs: Prefs, private val onSpeaking: (Boolean) -> Unit) {
    var ready by mutableStateOf(false); private set
    var engineName by mutableStateOf(""); private set
    private val pending = AtomicInteger(0)
    private val counter = AtomicInteger(0)
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(ctx.applicationContext) { status ->
            val t = tts ?: return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) { onSpeaking(true) }
                    override fun onDone(id: String?) { if (pending.decrementAndGet() <= 0) { pending.set(0); onSpeaking(false) } }
                    @Deprecated("deprecated in API") override fun onError(id: String?) { if (pending.decrementAndGet() <= 0) { pending.set(0); onSpeaking(false) } }
                })
                engineName = t.defaultEngine ?: ""
                ready = true
            }
        }
    }

    /** installed voices of a language, offline ones first */
    fun voices(lang: String): List<Voice> = try {
        (tts?.voices ?: emptySet()).filter { it.locale.language == lang && !it.features.contains("notInstalled") }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))
    } catch (e: Exception) { emptyList() }

    fun hasOfflineHindi() = voices("hi").any { !it.isNetworkConnectionRequired }

    private fun pickVoice(hindi: Boolean): Voice? {
        val list = voices(if (hindi) "hi" else "en")
        val saved = if (hindi) prefs.hindiVoice else prefs.englishVoice
        return list.firstOrNull { it.name == saved }
            ?: (if (!hindi) list.firstOrNull { it.locale.country == "IN" && !it.isNetworkConnectionRequired } else null)
            ?: list.firstOrNull()
    }

    /** next voice in the list (user taps "voice badlo" until it sounds right — Android does not tell gender) */
    fun cycleVoice(hindi: Boolean): String {
        val list = voices(if (hindi) "hi" else "en"); if (list.isEmpty()) return ""
        val cur = if (hindi) prefs.hindiVoice else prefs.englishVoice
        val next = list[((list.indexOfFirst { it.name == cur }) + 1) % list.size].name
        if (hindi) prefs.hindiVoice = next else prefs.englishVoice = next
        return next
    }

    /** speak one sentence; calls queue up so the LLM can stream sentences while earlier ones are already playing */
    fun speak(text: String) {
        val t = tts ?: return
        if (!ready || text.isBlank()) return
        val hindi = SentenceSplitter.isHindi(text) || prefs.devanagari && text.any { it in '\u0900'..'\u097F' }
        val v = pickVoice(hindi)
        if (v != null) t.setVoice(v) else t.setLanguage(if (hindi) Locale("hi", "IN") else Locale("en", "IN"))
        t.setPitch(prefs.pitch); t.setSpeechRate(prefs.rate)
        pending.incrementAndGet()
        if (t.speak(text, TextToSpeech.QUEUE_ADD, null, "m${counter.incrementAndGet()}") != TextToSpeech.SUCCESS) { if (pending.decrementAndGet() <= 0) { pending.set(0); onSpeaking(false) } }
    }

    fun stop() { tts?.stop(); pending.set(0); onSpeaking(false) }
    fun shutdown() { try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}; tts = null; ready = false }
}
