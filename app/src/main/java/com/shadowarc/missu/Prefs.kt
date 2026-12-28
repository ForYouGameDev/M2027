package com.shadowarc.missu

import android.content.Context

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("missu", Context.MODE_PRIVATE)
    var modelId: String? get() = sp.getString("model", null); set(v) { sp.edit().putString("model", v).apply() }
    var customModelFile: String? get() = sp.getString("custom_model", null); set(v) { sp.edit().putString("custom_model", v).apply() }
    var pitch: Float get() = sp.getFloat("pitch", 1.25f); set(v) { sp.edit().putFloat("pitch", v).apply() }
    var rate: Float get() = sp.getFloat("rate", 1.05f); set(v) { sp.edit().putFloat("rate", v).apply() }
    var hindiVoice: String? get() = sp.getString("hi_voice", null); set(v) { sp.edit().putString("hi_voice", v).apply() }
    var englishVoice: String? get() = sp.getString("en_voice", null); set(v) { sp.edit().putString("en_voice", v).apply() }
    var devanagari: Boolean get() = sp.getBoolean("devanagari", true); set(v) { sp.edit().putBoolean("devanagari", v).apply() }
    var idleUnloadMin: Int get() = sp.getInt("idle_min", 10); set(v) { sp.edit().putInt("idle_min", v).apply() }
    var speakReplies: Boolean get() = sp.getBoolean("speak", true); set(v) { sp.edit().putBoolean("speak", v).apply() }
    /** User ne setup checklist band kar di / complete maan li */
    var setupDone: Boolean get() = sp.getBoolean("setup_done", false); set(v) { sp.edit().putBoolean("setup_done", v).apply() }
}
