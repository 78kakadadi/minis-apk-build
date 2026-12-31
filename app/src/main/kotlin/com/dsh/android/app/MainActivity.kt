package com.dsh.android.app

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dsh.android.core.StartupSnapshot
import com.dsh.android.ui.DshApp

class MainActivity : ComponentActivity() {
    companion object {
        private const val TAG = "DshStartup"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val warmup = (application as DshApp).warmup
        setContent {
            val warmupState = warmup.state.collectAsStateWithLifecycle()
            val snapshot = warmupState.value
            DshApp(startup = StartupSnapshot(snapshot.firstFrameMs, snapshot.settingsReady, snapshot.engineReady, snapshot.coldStartMs))
        }
        warmup.markFirstFrame()
        Log.i(TAG, "coldStartMs=" + warmup.coldStartMs())
    }
}
