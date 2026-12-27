import com.shadowarc.missu.core.*
import java.time.LocalDateTime

var fails = 0
fun eq(name: String, got: Any?, want: Any?) { if (got != want) { fails++; println("FAIL $name\n   got : $got\n   want: $want") } }
fun q(s: String, now: LocalDateTime = LocalDateTime.of(2026, 12, 25, 16, 32)) = QuickBot.answer(s, now)

fun main() {
    // ---- quick bot
    eq("time en", q("what's the time")?.text, "Abhi 4:32 PM ho rahe hain. ⏰")
    eq("time hinglish", q("abhi time kya hai")?.intent, "time")
    eq("time kitne baje", q("kitne baje hain")?.intent, "time")
    eq("time hindi", q("अभी समय क्या हुआ है")?.intent, "time")
    eq("time midnight", QuickBot.answer("time batao", LocalDateTime.of(2026, 1, 1, 0, 5))?.text, "Abhi 12:05 AM ho rahe hain. ⏰")
    eq("date", q("aaj ki date kya hai")?.text, "Aaj Friday, 25 December 2026 hai. 📅")
    eq("day", q("aaj konsa din hai")?.text, "Aaj Shukravaar (Friday) hai. 📅")
    eq("year", q("which year is it")?.intent, "year")
    eq("math add", q("5+3")?.text, "5+3 = 8 ✔")
    eq("math hinglish", q("12 x 7 kitna hota hai")?.text, "12*7 = 84 ✔")
    eq("math div", q("100 divided by 8")?.text, "100/8 = 12.5 ✔")
    eq("math percent", q("15% of 200")?.text, "15% of 200 = 30 ✔")
    eq("math div0", q("5/0"), null)
    eq("math precedence", q("2+3*4")?.text, "2+3*4 = 14 ✔")
    eq("greet", q("hello")?.intent, "greet")
    eq("greet hi", q("namaste missu")?.intent, "greet")
    eq("howru", q("kaise ho")?.intent, "howru")
    eq("thanks", q("thank you")?.intent, "thanks")
    eq("bye night", q("good night")?.emotion, Emotion.SLEEPY)
    eq("not quick: long", q("mujhe batao ki time management kaise improve karu apni padhai me"), null)
    eq("not quick: time word in sentence", q("time pass kaise karu"), null)
    eq("not quick: story", q("ek kahani sunao"), null)

    // ---- commands
    fun c(s: String) = Commands.parse(s)
    eq("yt search play", c("youtube par arijit singh ke gaane laga"), Command.Search("youtube", "arijit singh ke gaane", true))
    eq("yt search play2", c("youtube pe tum hi ho chalao"), Command.Search("youtube", "tum hi ho", true))
    eq("yt on english", c("play despacito on youtube"), Command.Search("youtube", "despacito", true))
    eq("yt search only", c("youtube par cricket highlights search karo"), Command.Search("youtube", "cricket highlights", false))
    eq("yt open", c("youtube kholo"), Command.OpenApp("youtube"))
    eq("yt open hindi", c("यूट्यूब खोलो"), Command.OpenApp("youtube"))
    eq("yt ye videos", c("youtube par ye videos laga"), Command.OpenApp("youtube"))
    eq("yt devanagari query", c("यूट्यूब पर अरिजीत सिंह के गाने लगाओ"), Command.Search("youtube", "अरिजीत सिंह के गाने", true))
    eq("whatsapp open", c("whatsapp kholo"), Command.OpenApp("whatsapp"))
    eq("chrome search", c("google par best phone under 20000 search karo"), Command.Search("chrome", "best phone under 20000", false))
    eq("maps", c("maps par muzaffarpur station dhundo"), Command.Search("maps", "muzaffarpur station", false))
    eq("click", c("subscribe par click karo"), Command.ClickText("subscribe"))
    eq("click2", c("like button dabao"), Command.ClickText("like button"))
    eq("scroll down", c("neeche scroll karo"), Command.Scroll(true))
    eq("scroll up", c("upar jao"), Command.Scroll(false))
    eq("scroll en", c("scroll down"), Command.Scroll(true))
    eq("back", c("peeche jao"), Command.Back)
    eq("home", c("home jao"), Command.Home)
    eq("read", c("screen padho"), Command.ReadScreen)
    eq("read2", c("screen par kya hai"), Command.ReadScreen)
    eq("stop", c("ruko"), Command.Stop)
    eq("type", c("type karo hello world"), Command.TypeText("hello world"))
    eq("greet prefix", c("hi missu youtube kholo"), Command.OpenApp("youtube")); eq("no cmd chat", c("tum kaisi ho"), null)
    eq("no cmd story", c("mujhe ek joke sunao"), null)
    eq("no cmd time", c("time kya hai"), null)

    // ---- sentences (streaming)
    val sp = SentenceSplitter(); val got = ArrayList<String>()
    listOf("Namaste! Main ", "Missu hoon", ". Aaj ka din ", "kaisa hai? Pi ", "3.5 ", "hai. Okay").forEach { got += sp.push(it) }
    sp.flush()?.let { got += it }
    eq("stream sentences", got, listOf("Namaste!", "Main Missu hoon.", "Aaj ka din kaisa hai?", "Pi 3.5 hai.", "Okay"))
    val sp2 = SentenceSplitter(); val h = sp2.push("**नमस्ते** दोस्त। आज क्या करें? ") ; eq("devanagari danda", h, listOf("नमस्ते दोस्त।", "आज क्या करें?"))
    eq("hindi detect", SentenceSplitter.isHindi("नमस्ते Missu"), true)
    eq("english detect", SentenceSplitter.isHindi("Hello there"), false)
    val sp3 = SentenceSplitter(60); eq("long clause cut", sp3.push("this is a very long sentence without any punctuation at all that keeps going and going and going").isNotEmpty(), true)

    // ---- safety
    eq("risky send", Safety.isRiskyLabel("Send"), true); eq("risky pay", Safety.isRiskyLabel("Pay now"), true); eq("safe like", Safety.isRiskyLabel("Like"), false)
    eq("sensitive gpay", Safety.isSensitivePackage("com.google.android.apps.nbu.paisa.user"), true); eq("sensitive yt", Safety.isSensitivePackage("com.google.android.youtube"), false)
    eq("yes", Safety.isYes("haan"), true); eq("no", Safety.isNo("nahi"), true); eq("yes2", Safety.isYes("हाँ"), true)

    // ---- remember
    eq("name", Remember.parse("mera naam Ravi hai"), "User's name is Ravi")
    eq("yaad", Remember.parse("yaad rakhna ki kal meeting hai"), "kal meeting hai")
    eq("remember", Remember.parse("remember that I like tea"), "I like tea")
    eq("no remember", Remember.parse("kal mausam kaisa hoga"), null)

    // ---- emotions
    eq("emo sad", Emotions.forText("Sorry, main nahi kar paayi"), Emotion.SAD); eq("emo curious", Emotions.forText("Kya hua?"), Emotion.CURIOUS); eq("emo happy", Emotions.forText("Badiya!"), Emotion.HAPPY)

    // ---- models: 8 GB phone
    val ram = 8192
    fun lv(id: String) = Models.fit(Models.byId(id)!!, ram).level
    eq("fit 0.8b", lv("q35_08b"), FitLevel.OK); eq("fit 2b", lv("q35_2b"), FitLevel.OK); eq("fit 3b", lv("q25_3b"), FitLevel.OK)
    eq("fit 4b", lv("q35_4b"), FitLevel.TIGHT); eq("fit 9b iq3", lv("q35_9b_iq3"), FitLevel.TIGHT); eq("fit 9b q4", lv("q35_9b_q4"), FitLevel.NO)
    eq("rec 8gb", Models.recommended(ram).id, "q35_2b"); eq("rec 4gb", Models.recommended(4096).id, "q35_08b"); eq("rec 12gb", Models.recommended(12288).id, "q35_4b")
    eq("ctx", Models.ctxFor(Models.byId("q35_2b")!!, 4000) in 768..3072, true)
    eq("url", Models.byId("q35_2b")!!.url, "https://huggingface.co/bartowski/Qwen_Qwen3.5-2B-GGUF/resolve/main/Qwen_Qwen3.5-2B-Q4_K_M.gguf")
    eq("persona has time", Persona.system(LocalDateTime.of(2026, 12, 25, 16, 32), listOf("User's name is Ravi"), false).contains("4:32 PM"), true)

    println(if (fails == 0) "ALL LOGIC TESTS PASSED" else "$fails FAILED")
    if (fails > 0) System.exit(1)
}
