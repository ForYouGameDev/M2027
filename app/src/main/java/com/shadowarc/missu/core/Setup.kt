package com.shadowarc.missu.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import com.shadowarc.missu.Brain
import com.shadowarc.missu.agent.MissuAccessibilityService

/**
 * Missu ko chalane ke liye zaroori cheezein — status check + system settings / install intents.
 * Android fully auto-install nahi karne deta (user confirm chahiye), isliye har item ke liye
 * seedha sahi Settings / Play Store / TTS install screen open karte hain.
 */
object Setup {

    enum class Item {
        MIC, TTS_HINDI, STT, ACCESSIBILITY, MODEL
    }

    data class Status(
        val item: Item,
        val ok: Boolean,
        val title: String,
        val detail: String,
        /** true = button "Install / Open" dikhao */
        val canFix: Boolean = true,
    )

    fun checkAll(ctx: Context, brain: Brain): List<Status> = listOf(
        mic(ctx),
        ttsHindi(brain),
        stt(ctx),
        a11y(),
        model(brain),
    )

    fun allOk(ctx: Context, brain: Brain) = checkAll(ctx, brain).all { it.ok }

    fun missingCount(ctx: Context, brain: Brain) = checkAll(ctx, brain).count { !it.ok }

    private fun mic(ctx: Context): Status {
        val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        return Status(
            Item.MIC, ok,
            "Microphone",
            if (ok) "Permission mil gayi ✔" else "Bolo to sunne ke liye mic permission chahiye.",
        )
    }

    private fun ttsHindi(brain: Brain): Status {
        val ready = brain.speaker.ready
        val offline = brain.speaker.hasOfflineHindi()
        val ok = ready && offline
        val detail = when {
            !ready -> "TTS engine load ho raha hai… thodi der baad check karo."
            offline -> "Offline Hindi voice mili ✔ (${brain.speaker.engineName})"
            else -> "Offline Hindi voice pack nahi hai. Install dabao → Google TTS voice data me Hindi download karo."
        }
        return Status(Item.TTS_HINDI, ok, "Hindi awaaz (TTS)", detail, canFix = ready)
    }

    private fun stt(ctx: Context): Status {
        val avail = SpeechRecognizer.isRecognitionAvailable(ctx)
        // Offline pack detect reliably nahi hota; network error se pata chalta hai.
        // Yahan service present = partial OK; user ko offline pack install karne ko bolte hain.
        return Status(
            Item.STT, avail,
            "Offline sunna (STT)",
            if (avail) "Speech service mili. Offline Hindi pack ke liye Google app → Offline speech → Hindi ON karo (warna internet pe chalega)."
            else "Speech recognition service nahi mili. Google app install/update karo.",
            canFix = true,
        )
    }

    private fun a11y(): Status {
        val ok = MissuAccessibilityService.isEnabled()
        return Status(
            Item.ACCESSIBILITY, ok,
            "Phone control (Accessibility)",
            if (ok) "Missu Accessibility ON ✔" else "YouTube / scroll / screen padhne ke liye Missu ko Accessibility me ON karo.",
        )
    }

    private fun model(brain: Brain): Status {
        val ok = brain.modelReady()
        val spec = brain.selectedSpec()
        return Status(
            Item.MODEL, ok,
            "AI model",
            if (ok) "Model ready: ${spec?.label?.substringBefore(" —") ?: "custom"} ✔"
            else "Koi model download nahi hai. Models me Qwen download karo (≈1 GB).",
        )
    }

    /** System screens open karne wale intents — Activity se launch karo. */
    fun fixIntent(ctx: Context, item: Item): Intent? = when (item) {
        Item.MIC -> null // Activity permission launcher use kare
        Item.TTS_HINDI -> ttsInstallIntent(ctx)
        Item.STT -> sttSettingsIntent(ctx)
        Item.ACCESSIBILITY -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        Item.MODEL -> null // in-app Models dialog
    }

    private fun ttsInstallIntent(ctx: Context): Intent {
        // 1) Official TTS data install screen
        val install = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (install.resolveActivity(ctx.packageManager) != null) return install

        // 2) TTS settings
        val ttsSettings = Intent("com.android.settings.TTS_SETTINGS").apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (ttsSettings.resolveActivity(ctx.packageManager) != null) return ttsSettings

        // 3) Google TTS app details / Play Store
        val googleTts = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.tts")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (googleTts.resolveActivity(ctx.packageManager) != null) return googleTts

        return Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
    }

    private fun sttSettingsIntent(ctx: Context): Intent {
        // Voice input / recognizer settings
        val voice = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (voice.resolveActivity(ctx.packageManager) != null) return voice

        // Google app offline speech — deep link often fails; fall back to app details
        val google = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:com.google.android.googlequicksearchbox")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (google.resolveActivity(ctx.packageManager) != null) return google

        val play = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.googlequicksearchbox")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        if (play.resolveActivity(ctx.packageManager) != null) return play

        return Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
    }
}
