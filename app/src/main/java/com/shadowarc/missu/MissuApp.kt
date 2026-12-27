package com.shadowarc.missu

import android.app.Application
import android.content.ComponentCallbacks2
import kotlinx.coroutines.runBlocking

class MissuApp : Application() {
    lateinit var brain: Brain; private set

    override fun onCreate() { super.onCreate(); brain = Brain(this) }

    /** phone is short on RAM -> give the model back immediately */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) brain.unloadModel("low memory")
    }
}
