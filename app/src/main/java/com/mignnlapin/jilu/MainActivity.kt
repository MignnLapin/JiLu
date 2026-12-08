package com.mignnlapin.jilu

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.mignnlapin.jilu.ui.JiLuRoot
import com.mignnlapin.jilu.update.UpdateManager

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            JiLuRoot(this)
        }
    }

    override fun onResume() {
        super.onResume()
        UpdateManager.resumePendingInstall(this)
    }
}
