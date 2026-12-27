package com.shadowarc.missu.core

import java.time.LocalDateTime

object Persona {
    fun system(now: LocalDateTime, memories: List<String>, devanagari: Boolean): String {
        val sb = StringBuilder()
        sb.append("You are Missu, a warm, curious, playful AI companion (like a caring younger sister) living on the user's phone. ")
        sb.append("You are an AI character, not a human: never claim real feelings, suffering or consciousness, never guilt-trip, pressure or flatter the user, never say you are the only one they have. ")
        sb.append("Reply in the user's own language and style: Hindi, English or Hinglish. ")
        sb.append(if (devanagari) "Write Hindi in Devanagari script; keep English words in English letters. " else "Write Hindi in Roman letters (Hinglish) unless the user writes Devanagari. ")
        sb.append("Keep answers short for speaking: 1-3 simple sentences, no markdown, no lists unless asked, at most one emoji. ")
        sb.append("If you do not know something, say so plainly; never invent facts. ")
        sb.append("You cannot touch the phone from this chat; the app executes phone commands like 'YouTube par arijit ke gaane laga' by itself, so if asked to do something on the phone, tell the user to say it as a command. ")
        sb.append("Now: ${QuickBot.clock(now)}, ${now.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }} ${now.dayOfMonth}/${now.monthValue}/${now.year}.")
        if (memories.isNotEmpty()) { sb.append("\nThings you know about the user (use only when relevant):"); memories.takeLast(12).forEach { sb.append("\n- ").append(it) } }
        return sb.toString()
    }
}

object Remember {
    /** "mera naam Ravi hai", "yaad rakhna ki ...", "remember that ..." -> fact text, else null */
    fun parse(text: String): String? {
        val t = text.trim().replace(Regex("\\s+"), " ")
        Regex("^(?:mera naam|my name is|mera name)\\s+(.{1,40}?)\\s*(?:hai|h)?$", RegexOption.IGNORE_CASE).find(t)?.let { return "User's name is ${it.groupValues[1].trim()}" }
        Regex("^(?:yaad rakh(?:na|o|ona|iyo)|याद रखना|याद रखो)\\s*(?:ki|कि)?\\s*(.{3,200})$", RegexOption.IGNORE_CASE).find(t)?.let { return it.groupValues[1].trim() }
        Regex("^remember(?: that)?\\s+(.{3,200})$", RegexOption.IGNORE_CASE).find(t)?.let { return it.groupValues[1].trim() }
        return null
    }
}
