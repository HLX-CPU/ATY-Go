package com.hlx.atygo

import android.app.Application
import com.hlx.atygo.state.AtyAppState
import com.hlx.atygo.store.AtyPrefs

class AtyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AtyPrefs.init(this)
        AtyAppState.reloadFromPrefs()
    }
}
