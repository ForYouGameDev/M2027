package com.shadowarc.missu.core

/** Bounded affect state that drives the avatar face + voice style (a design device, not a claim of real feelings). */
enum class Emotion { NEUTRAL, HAPPY, CURIOUS, SAD, SURPRISED, PLAYFUL, THINKING, LISTENING, SLEEPY }

object Emotions {
    /** Light, deterministic mood from the words Missu is about to say. */
    fun forText(t: String): Emotion {
        val s = t.lowercase()
        return when {
            Regex("sorry|maaf|nahi kar (paayi|payi|saki)|dukh|sad|afsos|माफ़|माफ").containsMatchIn(s) -> Emotion.SAD
            Regex("wow|kamaal|zabardast|amazing|congrat|badhai|बधाई|शानदार|😍|🎉").containsMatchIn(s) -> Emotion.SURPRISED
            Regex("hehe|haha|lol|😜|😉|chalo na|mazaak").containsMatchIn(s) -> Emotion.PLAYFUL
            s.trimEnd().endsWith("?") -> Emotion.CURIOUS
            s.contains("!") || s.contains("☺") || Regex("thanks|shukriya|great|badiya|accha|achha|mast|खुश").containsMatchIn(s) -> Emotion.HAPPY
            else -> Emotion.NEUTRAL
        }
    }
}
