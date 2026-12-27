package com.shadowarc.missu.core

enum class FitLevel { OK, TIGHT, NO }
data class Fit(val level: FitLevel, val needMb: Int)

data class ModelSpec(
    val id: String, val label: String, val repo: String, val file: String, val sizeMb: Int, val minBytes: Long,
    val params: Double, val kvKbPerToken: Int, val thinkOff: Boolean = false, val note: String = "",
) {
    val url get() = "https://huggingface.co/$repo/resolve/main/$file"
}

object Models {
    val all = listOf(
        ModelSpec("q25_05b", "Qwen2.5-0.5B Q4_K_M — sabse tez, basic", "Qwen/Qwen2.5-0.5B-Instruct-GGUF", "qwen2.5-0.5b-instruct-q4_k_m.gguf", 400, 300_000_000, 0.5, 12),
        ModelSpec("q35_08b", "Qwen3.5-0.8B Q4_K_M — tez + Hindi/English", "bartowski/Qwen_Qwen3.5-0.8B-GGUF", "Qwen_Qwen3.5-0.8B-Q4_K_M.gguf", 560, 450_000_000, 0.8, 24, true),
        ModelSpec("q25_15b", "Qwen2.5-1.5B Q4_K_M — balanced", "Qwen/Qwen2.5-1.5B-Instruct-GGUF", "qwen2.5-1.5b-instruct-q4_k_m.gguf", 1100, 800_000_000, 1.5, 28),
        ModelSpec("q35_2b", "Qwen3.5-2B Q4_K_M — smart (recommended, 8 GB phone)", "bartowski/Qwen_Qwen3.5-2B-GGUF", "Qwen_Qwen3.5-2B-Q4_K_M.gguf", 1340, 1_100_000_000, 2.0, 24, true),
        ModelSpec("q25_3b", "Qwen2.5-3B Q4_K_M — smart, thoda slow", "Qwen/Qwen2.5-3B-Instruct-GGUF", "qwen2.5-3b-instruct-q4_k_m.gguf", 2000, 1_700_000_000, 3.1, 36),
        ModelSpec("q35_4b", "Qwen3.5-4B Q4_K_M — bahut smart, slow", "bartowski/Qwen_Qwen3.5-4B-GGUF", "Qwen_Qwen3.5-4B-Q4_K_M.gguf", 2900, 2_300_000_000, 4.0, 40, true),
        ModelSpec("q35_9b_iq3", "Qwen3.5-9B IQ3_XXS — 9B experimental, bahut slow", "bartowski/Qwen_Qwen3.5-9B-GGUF", "Qwen_Qwen3.5-9B-IQ3_XXS.gguf", 4400, 3_800_000_000, 9.0, 40, true, "8 GB phone par RAM tight; sirf experiment"),
        ModelSpec("q35_9b_q4", "Qwen3.5-9B Q4_K_M — 12 GB+ RAM wale phone ke liye", "bartowski/Qwen_Qwen3.5-9B-GGUF", "Qwen_Qwen3.5-9B-Q4_K_M.gguf", 5900, 5_200_000_000, 9.0, 40, true),
    )
    fun byId(id: String?) = all.firstOrNull { it.id == id }

    /** Android keeps ~3 GB for itself + other apps, and "extended RAM" is slow swap, so only PHYSICAL RAM counts. */
    fun fit(m: ModelSpec, totalRamMb: Int, ctx: Int = 1024): Fit {
        val need = (m.sizeMb + m.kvKbPerToken * ctx / 1024.0 + 450).toInt()
        val level = when { need <= totalRamMb * 0.40 -> FitLevel.OK; need <= totalRamMb * 0.62 -> FitLevel.TIGHT; else -> FitLevel.NO }
        return Fit(level, need)
    }

    fun recommended(totalRamMb: Int): ModelSpec = when {
        totalRamMb < 6500 -> byId("q35_08b")!!
        totalRamMb < 11000 -> byId("q35_2b")!!
        else -> byId("q35_4b")!!
    }

    /** context size from free RAM: more context = more KV cache RAM */
    fun ctxFor(m: ModelSpec, availMb: Int): Int {
        val budgetKb = (availMb * 0.35 - m.sizeMb - 250) * 1024
        val ctx = (budgetKb / m.kvKbPerToken).toInt()
        return (ctx.coerceIn(768, 3072) / 256) * 256
    }
}
