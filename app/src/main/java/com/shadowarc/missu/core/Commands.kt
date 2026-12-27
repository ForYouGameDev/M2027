package com.shadowarc.missu.core

/** Hinglish / Hindi / English phone-control commands -> typed actions (never free-form model text). */
sealed class Command {
    data class OpenApp(val app: String) : Command()
    data class Search(val app: String, val query: String, val playFirst: Boolean) : Command()
    data class ClickText(val text: String) : Command()
    data class Scroll(val down: Boolean) : Command()
    data class TypeText(val text: String) : Command()
    object Back : Command()
    object Home : Command()
    object Recents : Command()
    object ReadScreen : Command()
    object Stop : Command()
}

object Commands {
    /** canonical app key -> spoken aliases (Roman + Devanagari) */
    val APPS: Map<String, List<String>> = mapOf(
        "youtube" to listOf("youtube", "you tube", "yt", "यूट्यूब", "यू ट्यूब", "यूटयूब"),
        "whatsapp" to listOf("whatsapp", "whats app", "व्हाट्सएप", "वाट्सएप", "व्हाट्सऐप"),
        "chrome" to listOf("chrome", "browser", "google", "क्रोम", "गूगल"),
        "instagram" to listOf("instagram", "insta", "इंस्टाग्राम", "इंस्टा"),
        "facebook" to listOf("facebook", "fb", "फेसबुक"),
        "maps" to listOf("maps", "google maps", "map", "मैप", "मैप्स"),
        "playstore" to listOf("play store", "playstore", "प्ले स्टोर"),
        "spotify" to listOf("spotify", "स्पॉटिफाई"),
        "camera" to listOf("camera", "कैमरा"),
        "gallery" to listOf("gallery", "photos", "गैलरी"),
        "settings" to listOf("settings", "setting", "सेटिंग", "सेटिंग्स"),
        "calculator" to listOf("calculator", "कैलकुलेटर"),
        "clock" to listOf("clock", "alarm", "घड़ी"),
    )
    val SEARCHABLE = setOf("youtube", "chrome", "maps", "playstore")

    private val OPEN = setOf("kholo", "khol", "open", "launch", "chalu", "start", "खोलो", "खोल", "ओपन", "kholna", "kholiye", "kholdo")
    private val PLAY = setOf("laga", "lagao", "lagado", "chalao", "chala", "chalado", "play", "bajao", "baja", "चलाओ", "लगाओ", "चला", "लगा", "चलाना", "lagana")
    private val FIND = setOf("search", "dhundo", "dhoondo", "khojo", "find", "dikhao", "dikha", "show", "सर्च", "ढूंढो", "खोजो", "दिखाओ", "dhundna")
    private val FILLER = setOf("par", "pe", "pr", "mein", "me", "mai", "on", "in", "at", "ko", "ye", "yeh", "yah", "wo", "woh", "mujhe", "mere", "liye", "please", "plz", "pls",
        "zara", "jara", "ek", "kuch", "thoda", "na", "do", "de", "dena", "karo", "kar", "kardo", "and", "then", "aur", "phir", "missu",
        "app", "application", "ap", "पर", "में", "को", "ये", "वो", "प्लीज", "जरा", "मुझे", "करो", "कर", "दो", "ऐप", "एप", "से", "wala", "wale")
    private val SOFT = setOf("the", "a", "an", "to", "tum", "aap", "hi", "hey")   // only dropped when nothing else is left (song titles like "tum hi ho" keep them)
    private val GENERIC_Q = setOf("video", "videos", "वीडियो", "वीडियोज")   // alone these mean "no real query"

    private fun words(t: String) = t.split(" ").filter { it.isNotEmpty() }

    /** canonical app key mentioned in t (longest alias wins) + the text with that alias removed */
    private fun findApp(t: String): Pair<String, String>? {
        var best: Triple<String, String, Int>? = null
        for ((key, aliases) in APPS) for (a in aliases) {
            val m = Regex("(?<![\\w\\u0900-\\u097F])" + Regex.escape(a) + "(?![\\w\\u0900-\\u097F])").find(t) ?: continue
            if (best == null || a.length > best.third) best = Triple(key, t.removeRange(m.range).replace(Regex("\\s+"), " ").trim(), a.length)
        }
        return best?.let { it.first to it.second }
    }

    fun parse(text: String): Command? {
        val t = QuickBot.norm(text).replace(Regex("^(?:(?:hi|hey|hello|ok|okay)\\s+)?(?:missu\\s+)"), "")
        if (t.isEmpty() || t.length > 120) return null
        if (t in setOf("stop", "ruko", "ruk jao", "ruk", "cancel", "rukiye", "रुको", "रुक जाओ", "बस", "bas", "bas karo", "stop karo", "रुक")) return Command.Stop
        if (Regex("^(peeche|piche|wapas|back)( jao| ja| chalo| karo| kar do)?$|^पीछे( जाओ)?$|^वापस( जाओ)?$").matches(t)) return Command.Back
        if (Regex("^(home|home screen|ghar)( par| pe)?( jao| ja| chalo| karo| kholo)?$|^होम( स्क्रीन)?( जाओ)?$").matches(t)) return Command.Home
        if (Regex("^(recent|recents|recent apps|app switcher)( kholo| dikhao| karo)?$|^रीसेंट.*").matches(t)) return Command.Recents
        if (Regex("screen (padho|padh|read|par kya hai|pe kya hai|batao|dikhao)|kya dikh raha|read screen|read the screen|स्क्रीन (पढ़ो|पर क्या)|क्या दिख रहा|screen par kya|screen pe kya").containsMatchIn(t)) return Command.ReadScreen
        Regex("^(?:type karo|type kar|type|likho|likh do|likh|टाइप करो|लिखो)\\s+(.+)$").find(t)?.let { return Command.TypeText(it.groupValues[1]) }
        Regex("^(?:(neeche|niche|down|नीचे)|(upar|ऊपर|up))\\s*(scroll|jao|karo|chalo|le jao)?\\s*(karo|kar do)?$|^scroll (down|up)$|^scroll (neeche|niche|upar)$").find(t)?.let {
            val g = it.groupValues; val down = g[1].isNotEmpty() || g[5] == "down" || g[6] == "neeche" || g[6] == "niche"; return Command.Scroll(down)
        }

        val found = findApp(t)
        if (found != null) {
            val (app, rest) = found
            val toks = words(rest)
            val hasOpen = toks.any { it in OPEN }; val hasPlay = toks.any { it in PLAY }; val hasFind = toks.any { it in FIND }
            val q = toks.filter { it !in OPEN && it !in PLAY && it !in FIND && it !in FILLER }
            val query = if (q.isNotEmpty() && q.all { it in GENERIC_Q || it in SOFT }) "" else q.joinToString(" ")
            if (query.isEmpty() || app !in SEARCHABLE) return Command.OpenApp(app)
            return Command.Search(app, query, playFirst = app == "youtube" && (hasPlay || !hasFind))
        }
        Regex("^(.+?)\\s+(?:par |pe |ko )?(?:click|tap|press|dabao|dabana|daba do|क्लिक|दबाओ|टैप)(?: karo| kar do| karo na| करो)?$").find(t)?.let {
            val target = it.groupValues[1].split(" ").filter { w -> w !in FILLER }.joinToString(" ")
            if (target.isNotEmpty()) return Command.ClickText(target)
        }
        return null
    }
}
