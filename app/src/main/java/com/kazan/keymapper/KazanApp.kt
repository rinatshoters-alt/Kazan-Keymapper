package com.kazan.keymapper

import android.app.Application
import com.kazan.keymapper.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class KazanApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var store: Store
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = Store(this, appScope)
    }

    companion object {
        lateinit var instance: KazanApp
            private set
    }
}
