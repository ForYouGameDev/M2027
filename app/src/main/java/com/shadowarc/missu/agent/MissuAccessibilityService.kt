package com.shadowarc.missu.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.shadowarc.missu.core.Safety
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** One visible element of the current screen. Passwords are never included. */
class ScreenNode(
    val info: AccessibilityNodeInfo, val text: String, val desc: String, val viewId: String, val cls: String,
    val bounds: Rect, val clickable: Boolean, val scrollable: Boolean, val editable: Boolean, val depth: Int,
) { val label get() = if (text.isNotBlank()) text else desc }

/** Missu's eyes + fingers: reads the live screen and performs taps / scrolls / typing / back / home. User must enable it in Accessibility settings. */
class MissuAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: MissuAccessibilityService? = null
        @Volatile var lastEventMs = 0L
        fun isEnabled() = instance != null
    }

    override fun onServiceConnected() { instance = this; lastEventMs = SystemClock.uptimeMillis() }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onInterrupt() {}
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { lastEventMs = SystemClock.uptimeMillis() }

    fun currentPackage(): String? = rootInActiveWindow?.packageName?.toString()
    val screenWidth get() = resources.displayMetrics.widthPixels
    val screenHeight get() = resources.displayMetrics.heightPixels

    /** Flattened list of visible nodes, top-to-bottom. Empty on banking/password apps (Safety). */
    fun snapshot(maxNodes: Int = 500): List<ScreenNode> {
        val root = rootInActiveWindow ?: return emptyList()
        if (Safety.isSensitivePackage(root.packageName?.toString())) return emptyList()
        val out = ArrayList<ScreenNode>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || out.size >= maxNodes || depth > 40) return
            if (n.isVisibleToUser && !n.isPassword) {
                val r = Rect(); n.getBoundsInScreen(r)
                out.add(ScreenNode(n, n.text?.toString().orEmpty(), n.contentDescription?.toString().orEmpty(), n.viewIdResourceName.orEmpty(),
                    n.className?.toString().orEmpty(), r, n.isClickable, n.isScrollable, n.isEditable, depth))
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out.sortedBy { it.bounds.top }
    }

    /** best node whose text/description matches (exact > starts-with > contains); clickable ones preferred */
    fun findByText(query: String, nodes: List<ScreenNode> = snapshot()): ScreenNode? {
        val q = query.trim().lowercase(); if (q.isEmpty()) return null
        fun score(n: ScreenNode): Int {
            val l = n.label.lowercase(); if (l.isEmpty()) return 0
            val base = when { l == q -> 100; l.startsWith(q) -> 70; l.contains(q) -> 40; else -> 0 }
            return if (base == 0) 0 else base + (if (n.clickable) 10 else 0) - minOf(l.length / 10, 20)
        }
        return nodes.map { it to score(it) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    suspend fun clickNode(n: ScreenNode): Boolean {
        var cur: AccessibilityNodeInfo? = n.info
        var hops = 0
        while (cur != null && hops < 6) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            cur = cur.parent; hops++
        }
        return tapAt(n.bounds.exactCenterX(), n.bounds.exactCenterY())          // fallback: real finger tap on the centre
    }

    suspend fun tapAt(x: Float, y: Float): Boolean = gesture(Path().apply { moveTo(x, y) }, 60)

    suspend fun swipe(down: Boolean): Boolean {
        val w = screenWidth.toFloat(); val h = screenHeight.toFloat()
        val p = Path().apply { if (down) { moveTo(w / 2, h * 0.72f); lineTo(w / 2, h * 0.28f) } else { moveTo(w / 2, h * 0.28f); lineTo(w / 2, h * 0.72f) } }
        return gesture(p, 320)
    }

    private suspend fun gesture(path: Path, durationMs: Long): Boolean = suspendCancellableCoroutine { cont ->
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, durationMs)).build()
        val ok = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { if (cont.isActive) cont.resume(true) }
            override fun onCancelled(d: GestureDescription?) { if (cont.isActive) cont.resume(false) }
        }, null)
        if (!ok && cont.isActive) cont.resume(false)
    }

    suspend fun scroll(down: Boolean): Boolean {
        val sc = snapshot().filter { it.scrollable }.maxByOrNull { it.bounds.width().toLong() * it.bounds.height() }
        if (sc != null && sc.info.performAction(if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return true
        return swipe(down)
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: snapshot().firstOrNull { it.editable }?.info ?: return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun pressEnter(): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val target = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun recents() = performGlobalAction(GLOBAL_ACTION_RECENTS)

    /** wait until the screen changed (or timeout) */
    suspend fun waitForChange(timeoutMs: Long = 2500): Boolean {
        val start = lastEventMs; val t0 = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - t0 < timeoutMs) { if (lastEventMs > start) return true; delay(80) }
        return false
    }

    /** short text of what is on screen (for "screen padho") */
    fun screenSummary(maxItems: Int = 10): String {
        val pkg = currentPackage()
        if (Safety.isSensitivePackage(pkg)) return "Ye app sensitive hai (banking/password), isliye main isse padhti nahi."
        val seen = LinkedHashSet<String>()
        for (n in snapshot()) { val l = n.label.trim().replace(Regex("\\s+"), " "); if (l.length in 2..90) seen.add(l); if (seen.size >= maxItems) break }
        return if (seen.isEmpty()) "Screen par mujhe koi text nahi dikha." else "Screen par ye dikh raha hai: " + seen.joinToString(". ")
    }
}
