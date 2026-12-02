package com.example

import android.app.Application
import com.example.data.CipherLinkRepository
import com.example.data.local.CipherLinkDatabase
import com.example.data.local.SettingsStore
import com.example.network.LanTransportEngine
import com.example.network.VpsRelayEngine

class CipherLinkApp : Application() {

    lateinit var repository: CipherLinkRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val database = CipherLinkDatabase.getInstance(this)
        val settingsStore = SettingsStore(this)
        val lanEngine = LanTransportEngine(this)
        val vpsEngine = VpsRelayEngine()
        repository = CipherLinkRepository(
            context = this,
            database = database,
            settingsStore = settingsStore,
            lanEngine = lanEngine,
            vpsEngine = vpsEngine
        )
        repository.initialize()
    }
}
