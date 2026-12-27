package com.shadowarc.missu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shadowarc.missu.Brain
import com.shadowarc.missu.core.FitLevel
import com.shadowarc.missu.core.Models
import com.shadowarc.missu.llm.LlmEngine
import kotlinx.coroutines.delay

private val INK = Color(0xFF526789)
private val SOFT = Color(0xFF8B9BB7)

@Composable
fun MissuScreen(brain: Brain, onMic: () -> Unit, onOpenA11y: () -> Unit, onPickModel: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var showModels by remember { mutableStateOf(false) }
    var showVoice by remember { mutableStateOf(false) }
    var rss by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { rss = brain.llm.rssMb(); delay(1500) } }
    val listState = rememberLazyListState()
    LaunchedEffect(brain.messages.size, brain.streaming) { if (brain.messages.isNotEmpty()) listState.animateScrollToItem(brain.messages.size) }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFDCEAFA), Color(0xFFE9E9FB), Color(0xFFD7E8F8)))).padding(horizontal = 12.dp),
    ) {
        MissuAvatar(brain.emotion, brain.speaking, Modifier.fillMaxWidth().height(250.dp))

        val st = brain.llm.state
        val llmText = when (st) {
            LlmEngine.State.READY -> "🧠 AI ready · app RAM $rss MB"
            LlmEngine.State.LOADING -> "🧠 AI load ho raha hai…"
            LlmEngine.State.UNLOADING -> "🧠 AI unload ho raha hai…"
            LlmEngine.State.ERROR -> "🧠 AI error"
            LlmEngine.State.UNLOADED -> if (brain.modelReady()) "🧠 AI unloaded (0 MB)" else "🧠 model nahi hai"
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(llmText) { showModels = true }
            Chip(if (brain.a11yEnabled()) "👆 phone control ON" else "👆 phone control OFF", onClick = onOpenA11y)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Models") { showModels = true }
            Chip("Voice") { showVoice = true }
            if (st == LlmEngine.State.READY) Chip("⏏ Unload") { brain.unloadModel() }
            Chip("🗑 Chat") { brain.clearChat() }
        }
        if (brain.needA11yHint) Text("Phone control ke liye 'phone control OFF' dabao → Missu ko Accessibility me ON karo.", fontSize = 12.sp, color = Color(0xFFB0577A), modifier = Modifier.padding(top = 4.dp))
        if (brain.notice.isNotBlank()) Text(brain.notice, fontSize = 12.sp, color = SOFT, modifier = Modifier.padding(top = 4.dp))

        Text(brain.caption, fontSize = 17.sp, color = INK, fontWeight = FontWeight.Medium, maxLines = 4, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(brain.messages.takeLast(40)) { m -> Bubble(m.text, m.fromUser) }
            if (brain.streaming.isNotEmpty()) item { Bubble(brain.streaming, false) }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                text, { text = it }, Modifier.weight(1f), placeholder = { Text("Missu se baat karo…") }, maxLines = 3, shape = RoundedCornerShape(22.dp),
            )
            Button(onClick = { val t = text; text = ""; brain.onUser(t) }, enabled = text.isNotBlank(), shape = RoundedCornerShape(18.dp)) { Text("➤") }
            Button(onClick = onMic, shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = if (brain.listening) Color(0xFFE88AA8) else Color(0xFF8FB0E8))) { Text(if (brain.listening) "⏹" else "🎙") }
        }
    }

    if (showModels) ModelsDialog(brain, onPickModel) { showModels = false }
    if (showVoice) VoiceDialog(brain) { showVoice = false }
}

@Composable private fun Chip(label: String, onClick: () -> Unit) {
    Text(label, fontSize = 12.sp, color = INK, modifier = Modifier.background(Color(0xCCFFFFFF), RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp))
}

@Composable private fun Bubble(t: String, user: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
        Text(t, fontSize = 15.sp, color = INK, modifier = Modifier.widthIn(max = 300.dp)
            .background(if (user) Color(0xFFCFE0FA) else Color(0xDDFFFFFF), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

@Composable
private fun ModelsDialog(brain: Brain, onPick: () -> Unit, onClose: () -> Unit) {
    val total = remember { brain.llm.totalRamMb() }
    val selected = brain.selectedSpec()
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClose) { Text("Band karo") } },
        title = { Text("AI model (Qwen)") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("Phone RAM: ${total / 1024.0}".take(18) + " GB · sirf physical RAM gini jaati hai (extended RAM slow hoti hai).", fontSize = 12.sp, color = SOFT) }
                items(Models.all) { m ->
                    val fit = Models.fit(m, total)
                    val installed = brain.store.isInstalled(m)
                    val prog = brain.downloads[m.id]
                    Column {
                        Text((if (selected?.id == m.id && brain.prefs.customModelFile == null) "✔ " else "") + m.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("${when (fit.level) { FitLevel.OK -> "✅ aaram se"; FitLevel.TIGHT -> "⚠ RAM tight/slow"; FitLevel.NO -> "❌ RAM kam" }} · ~${"%.1f".format(fit.needMb / 1024.0)} GB RAM · file ${m.sizeMb} MB" +
                            (if (m.note.isNotBlank()) " · ${m.note}" else ""), fontSize = 12.sp, color = SOFT)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            when {
                                prog != null -> { LinearProgressIndicator(progress = { prog }, modifier = Modifier.weight(1f)); TextButton({ brain.cancelDownload() }) { Text("Stop") } }
                                installed -> { TextButton({ brain.useModel(m) }) { Text("Use karo") }; TextButton({ brain.deleteModel(m) }) { Text("Delete") } }
                                else -> TextButton({ brain.download(m) }) { Text("Download (${m.sizeMb} MB)") }
                            }
                        }
                    }
                }
                item {
                    Column {
                        Text("Apni .gguf file", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        TextButton(onPick) { Text("📂 File chuno aur import karo") }
                        brain.store.importedFiles().filter { f -> Models.all.none { it.file == f.name } }.forEach { f ->
                            TextButton({ brain.useCustom(f) }) { Text("Use: ${f.name}".take(48)) }
                        }
                    }
                }
                if (brain.notice.isNotBlank()) item { Text(brain.notice, fontSize = 12.sp, color = INK) }
            }
        })
}

@Composable
private fun VoiceDialog(brain: Brain, onClose: () -> Unit) {
    var pitch by remember { mutableFloatStateOf(brain.prefs.pitch) }
    var rate by remember { mutableFloatStateOf(brain.prefs.rate) }
    var dev by remember { mutableStateOf(brain.prefs.devanagari) }
    var speak by remember { mutableStateOf(brain.prefs.speakReplies) }
    var idle by remember { mutableIntStateOf(brain.prefs.idleUnloadMin) }
    var info by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClose) { Text("Theek hai") } },
        title = { Text("Missu ki awaaz") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (brain.speaker.hasOfflineHindi()) "Offline Hindi voice mili ✔" else "Offline Hindi voice nahi mili — Settings → Text-to-speech → Google → Voice data me Hindi download karo.", fontSize = 12.sp, color = SOFT)
                Text("Pitch (zyada = pyari/anime jaisi): ${"%.2f".format(pitch)}", fontSize = 13.sp)
                Slider(pitch, { pitch = it; brain.prefs.pitch = it }, valueRange = 0.8f..1.6f)
                Text("Speed: ${"%.2f".format(rate)}", fontSize = 13.sp)
                Slider(rate, { rate = it; brain.prefs.rate = it }, valueRange = 0.7f..1.4f)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton({ info = "Hindi voice: " + brain.speaker.cycleVoice(true); brain.speaker.speak("नमस्ते! मैं मिस्सू हूँ।") }) { Text("Hindi voice badlo") }
                    TextButton({ info = "English voice: " + brain.speaker.cycleVoice(false); brain.speaker.speak("Hello, I am Missu!") }) { Text("English voice") }
                }
                if (info.isNotEmpty()) Text(info, fontSize = 11.sp, color = SOFT)
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(dev, { dev = it; brain.prefs.devanagari = it }); Spacer(Modifier.width(8.dp)); Text("Hindi jawab Devanagari me (voice behtar)", fontSize = 13.sp) }
                Row(verticalAlignment = Alignment.CenterVertically) { Switch(speak, { speak = it; brain.prefs.speakReplies = it }); Spacer(Modifier.width(8.dp)); Text("Jawab bolkar sunao", fontSize = 13.sp) }
                Text("Idle par model unload: ${if (idle == 0) "kabhi nahi" else "$idle min"}", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { listOf(0, 3, 10, 30).forEach { v -> TextButton({ idle = v; brain.prefs.idleUnloadMin = v }) { Text(if (v == 0) "Off" else "$v min") } } }
            }
        })
}
