# Missu Mobile (native Android · Kotlin + C++)

Offline AI companion for your phone (8 GB RAM, arm64): small Qwen model via llama.cpp (JNI), Hindi/English/Hinglish,
voice in/out, animated face with expressions, and phone control (open apps, YouTube search + play, read screen, tap, scroll, type).

## What is in this first milestone (M1)
| Feature | How |
|---|---|
| On-device LLM | llama.cpp tag **b10621** (pinned) compiled by CI → `libmissu_llm.so` (arm64, ARMv8.2 dotprod). Models: Qwen2.5 0.5/1.5/3B, Qwen3.5 0.8/2/4/9B (GGUF), in-app download with resume, or import your own `.gguf`. |
| Quick-reply bot | `core/QuickBot.kt`: time, date, day, greetings, thanks, maths → instant (no LLM wait). The exchange is stored in chat history so the LLM knows it later. LLM keeps loading in parallel. |
| Streaming voice | LLM text is cut into sentences (`core/Sentences.kt`) and each sentence is spoken while the model is still writing. |
| Unload | Close the app / idle timeout / low-memory → `llama_model_free` (really frees RAM). Header chip shows live app RAM. |
| Phone control | `agent/`: Hinglish commands → typed actions. "YouTube par arijit singh ke gaane laga" = opens YouTube search by intent, reads the screen through the Accessibility service, taps the first non-ad video. |
| Safety | Banking/password apps are never read or clicked; Send/Pay/Delete/Install… need a spoken "haan"; password fields never read; "ruko" stops. |
| Voice | Android offline TTS/STT (needs the Hindi voice pack), pitch/speed sliders, "voice badlo". |
| Face | `ui/Avatar.kt` (Compose Canvas): blink, breathing, lip movement while speaking, 9 expressions. |

**Not in M1 (next):** neural offline voice (Piper/sherpa-onnx "pyari awaaz"), offline Whisper STT, long-term memory search, learning from your corrections (LoRA off-device), screenshot understanding (vision), WhatsApp/Instagram in-app flows.

## Build on GitHub
1. Create a repo, upload this folder, push to `main` → Actions → **Build Missu (APK + AAB)** (≈20–40 min first time: it compiles llama.cpp).
2. Download artifact **Missu-APK-AAB**. Install `app-release.apk` (or debug) on the phone.
3. For a Play-Store-signed AAB add repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Without them the release is signed with the debug key (OK for personal use).
   Note: Google Play restricts AccessibilityService apps; for personal install the APK is the simple route.

## First run on the phone
1. Open Missu → **⚙️ Setup** chip (first launch auto-opens if something is missing). Har requirement ka status dikhega; **Install / Permission / Settings** dabao — mic, Hindi TTS, offline STT, Accessibility, model — system screen khul jayegi.
2. **Models** → download *Qwen3.5-2B* (≈1.3 GB, recommended for 8 GB) or the 0.8B for speed (Setup se bhi Models khul sakte hain).
3. Phone control: Setup → Accessibility, ya chip **phone control OFF** → Missu ko Accessibility me ON.
4. Hindi voice: Setup → Hindi voice install (Google TTS voice data). Offline sunna: Google app → Offline speech → Hindi.
5. Say: "youtube par tum hi ho laga", "neeche scroll karo", "screen padho", "aaj ki date kya hai".

## RAM note
"8 GB extended RAM" is swap on storage — slow. Missu counts only physical RAM when it rates models (✅/⚠/❌) and picks the context size.

## Honest status
Verified in a sandbox: all pure-Kotlin logic (`tests/LogicTest.kt`, ~80 checks) and that `missu_llm.cpp` compiles against llama.cpp b10621 headers.
**Not yet verified:** the Android/Compose compile itself, real tokens/sec on your phone, avatar rendering, YouTube click heuristics on your YouTube version, Qwen3.5 loading in this llama.cpp build. First CI run will show compile errors if any — send me the log and I will fix them.
