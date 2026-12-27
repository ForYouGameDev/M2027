package com.shadowarc.missu.core

import java.time.LocalDateTime

/** Instant answers for small things — no LLM wait, ~0 RAM. Returns null when unsure so the LLM handles it. */
data class QuickReply(val text: String, val intent: String, val emotion: Emotion = Emotion.HAPPY)

object QuickBot {
    private val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    private val DAYS_HI = listOf("Somvaar", "Mangalvaar", "Budhvaar", "Guruvaar", "Shukravaar", "Shanivaar", "Ravivaar")
    private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

    fun norm(t: String): String =
        t.lowercase().replace("’", "'")
            .replace(Regex("[^\\w\\s+\\-*/().%^×÷=\\u0900-\\u097F]"), " ")
            .replace(Regex("\\s+"), " ").trim()

    fun clock(n: LocalDateTime): String {
        val h = n.hour % 12
        return "${if (h == 0) 12 else h}:${n.minute.toString().padStart(2, '0')} ${if (n.hour < 12) "AM" else "PM"}"
    }

    private fun partOfDay(n: LocalDateTime) = when (n.hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; in 17..20 -> "evening"; else -> "night" }
    private fun has(t: String, vararg words: String) = words.any { Regex("(?<!\\w)$it(?!\\w)").containsMatchIn(t) }
    private fun rx(p: String) = Regex(p)

    // ---- safe arithmetic: recursive-descent parser (no eval)
    private class P(val s: String) {
        var i = 0
        fun peek() = if (i < s.length) s[i] else '\u0000'
        fun expr(): Double { var v = term(); while (peek() == '+' || peek() == '-') { val o = s[i++]; val r = term(); v = if (o == '+') v + r else v - r }; return v }
        fun term(): Double { var v = pow(); while (peek() == '*' || peek() == '/' || peek() == '%') { val o = s[i++]; val r = pow(); v = when (o) { '*' -> v * r; '/' -> { require(r != 0.0); v / r }; else -> { require(r != 0.0); v % r } } }; return v }
        fun pow(): Double { val b = unary(); if (peek() == '^') { i++; val e = pow(); require(kotlin.math.abs(e) <= 10 && kotlin.math.abs(b) <= 1e6); return Math.pow(b, e) }; return b }
        fun unary(): Double { if (peek() == '-') { i++; return -unary() }; if (peek() == '+') { i++; return unary() }; return atom() }
        fun atom(): Double {
            if (peek() == '(') { i++; val v = expr(); require(peek() == ')'); i++; return v }
            val st = i; while (peek().isDigit() || peek() == '.') i++
            require(i > st); return s.substring(st, i).toDouble()
        }
    }
    private fun fmt(x: Double): String { require(!x.isNaN() && !x.isInfinite()); val r = Math.round(x * 1e6) / 1e6; return if (r == Math.floor(r) && kotlin.math.abs(r) < 1e15) r.toLong().toString() else r.toString() }

    private fun math(t: String): String? {
        rx("(\\d+(?:\\.\\d+)?)\\s*%\\s*(?:of|ka|ke|ki)\\s*(\\d+(?:\\.\\d+)?)").find(t)?.let {
            val a = it.groupValues[1].toDouble(); val b = it.groupValues[2].toDouble(); return "${it.groupValues[1]}% of ${it.groupValues[2]} = ${fmt(a * b / 100)}"
        }
        var s = " $t "
        listOf(" plus " to "+", " minus " to "-", " times " to "*", " multiplied by " to "*", " into " to "*", " divided by " to "/", " by " to "/", "×" to "*", "÷" to "/").forEach { s = s.replace(it.first, it.second) }
        s = s.replace(Regex("(?<=\\d)\\s*x\\s*(?=\\d)"), "*")
        s = s.replace(Regex("\\b(what|whats|is|are|calculate|kitna|kitne|hota|hoga|hai|hain|kya|batao|bata|do|equal|equals|answer|solve|ka|the|of)\\b|="), " ")
        s = s.replace(Regex("\\s+"), "")
        if (!Regex("[\\d+\\-*/().%^]+").matches(s) || !Regex("\\d").containsMatchIn(s) || !Regex("[+\\-*/%^]").containsMatchIn(s.trimStart('-', '+'))) return null
        return try { val p = P(s); val v = p.expr(); require(p.i == s.length); "$s = ${fmt(v)}" } catch (e: Exception) { null }
    }

    fun answer(text: String, now: LocalDateTime = LocalDateTime.now(), name: String = "Missu", user: String? = null): QuickReply? {
        val raw = text.trim(); val t = norm(raw)
        if (t.isEmpty() || raw.length > 70 || t.split(" ").size > 9) return null
        val who = if (!user.isNullOrBlank() && user.lowercase() !in listOf("unknown", "guest", "owner")) " $user" else ""

        math(t)?.let { return QuickReply("$it ✔", "math", Emotion.HAPPY) }

        val timeQ = rx("(?<!\\w)(what(?:'s| is| s)?|tell me|current|abhi|ab)\\s*(the\\s*)?(current\\s*)?time(?!\\w)").containsMatchIn(t) ||
            rx("(?<!\\w)time\\s*(kya|kitna|batao|bata|ho gaya|hua|hai)(?!\\w)").containsMatchIn(t) ||
            rx("(?<!\\w)kitne baje|kya baj|baj raha|bajne|समय क्या|टाइम क्या|कितने बजे|क्या समय|अभी समय|कितना बजा|समय बताओ|टाइम बताओ").containsMatchIn(t) ||
            t in listOf("time", "samay", "टाइम", "समय", "waqt")
        if (timeQ) return QuickReply("Abhi ${clock(now)} ho rahe hain. ⏰", "time")

        val dateQ = rx("(?<!\\w)(aaj|aj|today|todays|today's)\\b.*\\b(date|tarikh|tareekh|din|day|kaunsa|konsa|kaun sa)\\b|\\b(date|tarikh|tareekh)\\s*(kya|batao|bata|today|aaj)|what('?s| is)? (the )?(date|day)|aaj (ki )?(date|tarikh)|आज.*(तारीख|दिन|तिथि)|तारीख").containsMatchIn(t)
        if (dateQ) {
            val d = now.toLocalDate(); val wd = d.dayOfWeek.value - 1
            val askedDay = (has(t, "din", "day", "kaunsa", "konsa", "kaun sa") && !has(t, "date", "tarikh", "tareekh")) || "दिन" in t
            return if (askedDay) QuickReply("Aaj ${DAYS_HI[wd]} (${DAYS[wd]}) hai. 📅", "day")
            else QuickReply("Aaj ${DAYS[wd]}, ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]} ${d.year} hai. 📅", "date")
        }
        if (rx("which year|kaun sa saal|konsa saal|konsa sal|kaunsa saal|what year|current year|कौन सा साल|कौनसा साल").containsMatchIn(t)) return QuickReply("Abhi ${now.year} chal raha hai.", "year")
        if (rx("which month|kaun sa mahina|konsa mahina|kaunsa mahina|what month|current month|कौन सा महीना|कौनसा महीना").containsMatchIn(t)) return QuickReply("Abhi ${MONTHS[now.monthValue - 1]} ka mahina hai.", "month")

        if (rx("(good )?(morning|afternoon|evening|night)( missu| dear| didi)?|gm|gn").matches(t) || t == "suprabhat" || t == "शुभ प्रभात") {
            if ("night" in t || t == "gn") return QuickReply("Good night$who! Meethe sapne. 🌙", "bye", Emotion.SLEEPY)
            return QuickReply("Good ${if ("morning" in t) "morning" else partOfDay(now)}$who! ☺", "greet")
        }
        if (rx("(hi+|hii+|hello+|hey+|hola|namaste|namaskar|नमस्ते|नमस्कार|हेलो|हाय|ram ram|sat sri akal|salaam|assalamualaikum|yo)( missu| there| ji| dear| didi)?").matches(t))
            return QuickReply("Namaste$who! Main Missu hoon. Bolo, kya madad karoon? ☺", "greet")
        if (rx("how are you|how r u|kaise ho|kaisi ho|kaise hain|kya haal|kya hal|aap kaise|tum kaise|कैसी हो|कैसे हो|क्या हाल").containsMatchIn(t))
            return QuickReply("Main bilkul theek hoon, thanks! Tum batao, aaj kaisa din ja raha hai? ☺", "howru")
        if (rx("who are you|your name|tumhara naam|tera naam|aapka naam|aap kaun|tum kaun|tu kaun|कौन हो|तुम्हारा नाम|आपका नाम").containsMatchIn(t))
            return QuickReply("Main Missu hoon — tumhari AI dost, jo seekhti rehti hai. ☺ (Main ek AI character hoon, insaan nahi.)", "who")
        if (rx("(?<!\\w)(thanks|thank you|thankyou|thx|shukriya|dhanyavad|dhanyawad|tysm|shukriyaa)(?!\\w)|धन्यवाद|शुक्रिया").containsMatchIn(t))
            return QuickReply("Koi baat nahi! ☺ Aur kuch chahiye to batao.", "thanks")
        if (rx("(?<!\\w)(bye|byee+|goodbye|alvida|tata|see you|chalo bye|phir milte|good night|shubh ratri)(?!\\w)|अलविदा|शुभ रात्रि").containsMatchIn(t))
            return if ("night" in t || "ratri" in t) QuickReply("Good night! Meethe sapne. 🌙", "bye", Emotion.SLEEPY) else QuickReply("Bye! Phir milte hain. ☺", "bye")
        if (rx("kya kar rahi ho|kya kar rhi ho|what are you doing|kya chal raha|kya kar rahi|क्या कर रही हो").containsMatchIn(t))
            return QuickReply("Bas tumse baat kar rahi hoon! ☺ Tum batao?", "doing", Emotion.PLAYFUL)
        return null
    }
}
