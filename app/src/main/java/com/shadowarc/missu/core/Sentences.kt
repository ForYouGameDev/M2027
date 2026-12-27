package com.shadowarc.missu.core

/** Cuts a streaming LLM answer into speakable sentences so TTS can start while the model is still writing. */
class SentenceSplitter(private val longClause: Int = 110) {
    private val buf = StringBuilder()
    private val end = Regex("[.!?।…\\n]+(?=\\s)")

    private fun clean(s: String) = s.replace(Regex("[*_`#>~]+"), "").replace(Regex("[\\p{So}\\p{Cs}\\uFE0F\\u200D]+"), " ").replace(Regex("\\s+"), " ").trim()

    /** feed streamed text, get back the sentences that are complete (a trailing "." waits for the next char: "3.5") */
    fun push(chunk: String): List<String> {
        buf.append(chunk); val out = ArrayList<String>()
        while (true) {
            val s = buf.toString()
            val m = end.find(s)
            if (m != null) {
                val cut = m.range.last + 1
                val sent = clean(s.substring(0, cut)); buf.delete(0, cut)
                if (sent.any { it.isLetterOrDigit() }) out.add(sent); continue
            }
            if (s.length > longClause) {              // long run without punctuation: cut at a comma/space so speech starts early
                val cut = (s.lastIndexOf(", ", longClause).takeIf { it > 40 } ?: s.lastIndexOf(' ', longClause).takeIf { it > 40 } ?: -1)
                if (cut > 0) { val sent = clean(s.substring(0, cut + 1)); buf.delete(0, cut + 1); if (sent.any { it.isLetterOrDigit() }) out.add(sent); continue }
            }
            break
        }
        return out
    }
    fun flush(): String? { val s = clean(buf.toString()); buf.clear(); return if (s.any { it.isLetterOrDigit() }) s else null }
    fun reset() = buf.clear()

    companion object {
        fun isHindi(s: String): Boolean { val d = s.count { it in '\u0900'..'\u097F' }; val l = s.count { it in 'A'..'Z' || it in 'a'..'z' }; return d >= l && d > 0 }
    }
}
