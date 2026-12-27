package com.shadowarc.missu.core

/** Phone-control guardrails (enforced in code, not in the model prompt). */
object Safety {
    private val SENSITIVE_PKG = Regex("paisa|phonepe|paytm|bhim|upi|bank|sbi|hdfc|icici|axis|kotak|wallet|razorpay|passwor|bitwarden|lastpass|authenticator|keepass|cred\\.club|groww|zerodha")
    private val RISKY_LABEL = Regex("(?<!\\w)(send|pay|payment|buy|purchase|order|place order|checkout|delete|remove|uninstall|install|transfer|confirm|submit|post|tweet|logout|log out|sign out|format|reset|erase|call|dial|bhejo|bhej|khareedo|hatao)(?!\\w)|भेजो|भेजें|खरीदें|डिलीट|हटाओ|पेमेंट|इंस्टॉल|कॉल|भुगतान")

    fun isSensitivePackage(pkg: String?) = pkg != null && SENSITIVE_PKG.containsMatchIn(pkg.lowercase())
    fun isRiskyLabel(label: String) = RISKY_LABEL.containsMatchIn(label.lowercase())
    fun isYes(t: String) = Regex("^(haan|han|ha|yes|yeah|yep|ok|okay|theek hai|kar do|karo|bilkul|sure|हाँ|हां|जी|ठीक है|कर दो)( ji| missu)?$").matches(QuickBot.norm(t))
    fun isNo(t: String) = Regex("^(nahi|nahin|na|no|nope|mat karo|ruko|cancel|stop|नहीं|मत करो|रुको)( ji| missu)?$").matches(QuickBot.norm(t))
    const val MAX_STEPS = 12
}
