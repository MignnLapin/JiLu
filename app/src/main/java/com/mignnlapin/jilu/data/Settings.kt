package com.mignnlapin.jilu.data

import android.content.Context

object Settings {

    private const val PREFS = "jilu_settings"
    private const val KEY_AMAP = "amap_key"

    fun amapKey(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_AMAP, "")?.trim().orEmpty()
    }

    fun setAmapKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_AMAP, key.trim()).apply()
    }
}
