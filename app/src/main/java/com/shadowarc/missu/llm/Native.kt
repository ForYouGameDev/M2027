package com.shadowarc.missu.llm

/** JNI bridge to llama.cpp (see src/main/cpp/missu_llm.cpp). */
fun interface TokenCallback { fun onToken(bytes: ByteArray): Boolean }

object Native {
    init { System.loadLibrary("missu_llm") }
    external fun load(path: String, nCtx: Int, nThreads: Int, useMmap: Boolean): Long
    external fun lastError(): String
    external fun free(handle: Long)
    external fun stop(handle: Long)
    external fun chat(handle: Long, roles: Array<String>, contents: Array<String>, prefix: String, maxNew: Int, temp: Float, cb: TokenCallback): String
    external fun modelParams(handle: Long): Long
}
