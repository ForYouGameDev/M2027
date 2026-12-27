# Missu roadmap

## M1 (this repo) — Mobile
Native Android app: on-device Qwen (llama.cpp), quick replies, streaming voice, phone control (Accessibility), animated face.

## M2 — Mobile
- Offline neural voice (Piper / sherpa-onnx) and offline Whisper speech recognition
- Long-term memory with search
- Screen understanding (vision model on demand)
- Learning loop: export your corrected chats as a dataset, train a LoRA off-device, import the adapter

## PC harness (separate repo, planned)
Fast PC-control agent for Windows/Linux(WSL2), using Missu's local model as its brain.
Candidate base: OpenUltron (Apache-2.0, built on Stanford OpenJarvis) — it can use any OpenAI-compatible local server
(llama.cpp `llama-server`) as the brain. Needs: wake word "Missu", female Hindi/English voice, fast local command path
(open app, volume, media, window control), confirm-before-risky-action, and phone <-> PC link.
