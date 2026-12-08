package com.mignnlapin.jilu

import android.app.Application
import com.amap.api.maps.MapsInitializer
import com.mignnlapin.jilu.data.Settings

class JiLuApp : Application() {

    override fun onCreate() {
        super.onCreate()
        try {
            MapsInitializer.updatePrivacyShow(this, true, true)
            MapsInitializer.updatePrivacyAgree(this, true)
            val key = Settings.amapKey(this)
            if (key.isNotEmpty()) {
                MapsInitializer.setApiKey(key)
            }
        } catch (ignored: Throwable) {
        }
    }
}
