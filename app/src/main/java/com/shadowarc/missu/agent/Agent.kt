package com.shadowarc.missu.agent

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.shadowarc.missu.core.Command
import com.shadowarc.missu.core.Emotion
import com.shadowarc.missu.core.Safety
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.net.URLEncoder

class AgentResult(val text: String, val ok: Boolean = true, val needsAccessibility: Boolean = false, val emotion: Emotion = Emotion.HAPPY)

/** Runs typed commands on the phone. Fast path = Android intents (open app / search URL); screen reading + tapping = AccessibilityService. */
class Agent(private val ctx: Context, private val confirm: suspend (String) -> Boolean) {
    @Volatile private var cancelled = false
    fun cancel() { cancelled = true }

    private val PKG = mapOf(
        "youtube" to "com.google.android.youtube", "whatsapp" to "com.whatsapp", "chrome" to "com.android.chrome", "instagram" to "com.instagram.android",
        "facebook" to "com.facebook.katana", "maps" to "com.google.android.apps.maps", "playstore" to "com.android.vending", "spotify" to "com.spotify.music",
    )
    private val NAMES = mapOf("youtube" to "YouTube", "whatsapp" to "WhatsApp", "chrome" to "Chrome", "instagram" to "Instagram", "facebook" to "Facebook", "maps" to "Maps",
        "playstore" to "Play Store", "spotify" to "Spotify", "camera" to "Camera", "gallery" to "Gallery", "settings" to "Settings", "calculator" to "Calculator", "clock" to "Clock")
    private val NEED_A11Y = "Is kaam ke liye Accessibility service on karni hogi: Settings → Accessibility → Missu."
    private val VIDEO_DESC = Regex("(second|minute|hour|सेकंड|मिनट|घंटे).{0,90}(view|व्यू|देखा|watch)|(views|व्यू).{0,70}(ago|पहले)", RegexOption.IGNORE_CASE)
    private val AD = Regex("sponsored|\\bad\\b|विज्ञापन|shorts", RegexOption.IGNORE_CASE)

    private fun svc() = MissuAccessibilityService.instance

    private fun start(i: Intent): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        (svc() ?: ctx).startActivity(i); true                       // an accessibility service may start apps even from the background
    } catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false }

    suspend fun run(cmd: Command): AgentResult {
        cancelled = false
        return try {
            when (cmd) {
                is Command.OpenApp -> openApp(cmd.app)
                is Command.Search -> search(cmd)
                is Command.ClickText -> clickText(cmd.text)
                is Command.Scroll -> withSvc { AgentResult(if (it.scroll(cmd.down)) (if (cmd.down) "Neeche scroll kar diya." else "Upar scroll kar diya.") else "Scroll nahi ho paaya.") }
                is Command.TypeText -> withSvc {
                    if (Safety.isSensitivePackage(it.currentPackage())) AgentResult("Ye sensitive app hai — yahan main type nahi karungi.", false)
                    else if (it.typeText(cmd.text)) AgentResult("Likh diya: ${cmd.text}") else AgentResult("Koi text box select nahi mila. Pehle text box par tap karo.", false, emotion = Emotion.SAD)
                }
                Command.Back -> withSvc { it.back(); AgentResult("Peeche aa gayi.") }
                Command.Home -> withSvc { it.home(); AgentResult("Home par.") }
                Command.Recents -> withSvc { it.recents(); AgentResult("Recent apps.") }
                Command.ReadScreen -> withSvc { AgentResult(it.screenSummary(), emotion = Emotion.CURIOUS) }
                Command.Stop -> { cancel(); AgentResult("Ruk gayi.", emotion = Emotion.NEUTRAL) }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { AgentResult("Kuch gadbad ho gayi: ${e.message}", false, emotion = Emotion.SAD) }
    }

    private inline fun withSvc(block: (MissuAccessibilityService) -> AgentResult): AgentResult {
        val s = svc() ?: return AgentResult(NEED_A11Y, false, needsAccessibility = true, emotion = Emotion.SAD)
        return block(s)
    }

    // ---- open app
    private fun openApp(app: String): AgentResult {
        val i: Intent? = when (app) {
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "settings" -> Intent(Settings.ACTION_SETTINGS)
            "clock" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            "gallery" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            "calculator" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
            else -> PKG[app]?.let { ctx.packageManager.getLaunchIntentForPackage(it) } ?: launcherByLabel(NAMES[app] ?: app)
        }
        val name = NAMES[app] ?: app
        return if (i != null && start(i)) AgentResult("$name khol diya.") else AgentResult("$name is phone me nahi mila.", false, emotion = Emotion.SAD)
    }

    private fun launcherByLabel(label: String): Intent? {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val ri = pm.queryIntentActivities(main, 0).firstOrNull { it.loadLabel(pm).toString().contains(label, ignoreCase = true) } ?: return null
        return pm.getLaunchIntentForPackage(ri.activityInfo.packageName)
    }

    // ---- search (+ play first YouTube result)
    private suspend fun search(c: Command.Search): AgentResult {
        val q = URLEncoder.encode(c.query, "UTF-8")
        val (uri, pkg) = when (c.app) {
            "youtube" -> "https://www.youtube.com/results?search_query=$q" to PKG["youtube"]
            "maps" -> "geo:0,0?q=$q" to PKG["maps"]
            "playstore" -> "market://search?q=$q" to PKG["playstore"]
            else -> "https://www.google.com/search?q=$q" to null
        }
        val withPkg = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { if (pkg != null) setPackage(pkg) }
        if (!start(withPkg) && !start(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))) return AgentResult("${NAMES[c.app] ?: c.app} khul nahi paaya.", false, emotion = Emotion.SAD)
        if (c.app != "youtube" || !c.playFirst) return AgentResult("${NAMES[c.app] ?: c.app} par '${c.query}' search kar diya.")
        return playFirstYoutube(c.query)
    }

    private suspend fun playFirstYoutube(query: String): AgentResult {
        val s = svc() ?: return AgentResult("YouTube par '$query' search khol diya. Pehla video apne aap chalane ke liye Accessibility service on karo.", true, needsAccessibility = true)
        var cand: ScreenNode? = null
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline && !cancelled) {
            delay(600)
            if (s.currentPackage() != PKG["youtube"]) continue
            cand = s.snapshot().firstOrNull { n ->
                n.desc.length > 25 && VIDEO_DESC.containsMatchIn(n.desc) && !AD.containsMatchIn(n.desc) && n.bounds.top > s.screenHeight * 0.10
            }
            if (cand != null) break
        }
        if (cancelled) return AgentResult("Ruk gayi.", emotion = Emotion.NEUTRAL)
        if (cand == null) return AgentResult("Search khul gaya, par pehla video pehchan nahi paayi. Video ka naam bolo: '<naam> par click karo'.", false, emotion = Emotion.SAD)
        val title = cand.desc.substringBefore(" - ").take(70)
        if (!s.clickNode(cand)) return AgentResult("Video par tap nahi ho paaya.", false, emotion = Emotion.SAD)
        s.waitForChange(3000)
        return AgentResult("Chala diya: $title", emotion = Emotion.HAPPY)
    }

    // ---- click by visible text
    private suspend fun clickText(text: String): AgentResult {
        val s = svc() ?: return AgentResult(NEED_A11Y, false, needsAccessibility = true, emotion = Emotion.SAD)
        if (Safety.isSensitivePackage(s.currentPackage())) return AgentResult("Ye banking/password type app hai — yahan main click nahi karungi.", false)
        val node = s.findByText(text) ?: return AgentResult("'$text' naam ka button screen par nahi mila.", false, emotion = Emotion.SAD)
        if (Safety.isRiskyLabel(node.label) && !confirm("'${node.label}' dabaun? Ye wapas nahi hota. Haan ya nahi?")) return AgentResult("Theek hai, nahi dabaya.", emotion = Emotion.NEUTRAL)
        return if (s.clickNode(node)) AgentResult("'${node.label.take(40)}' daba diya.") else AgentResult("Click nahi ho paaya.", false, emotion = Emotion.SAD)
    }
}
