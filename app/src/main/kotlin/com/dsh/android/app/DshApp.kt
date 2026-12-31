package com.dsh.android.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class DshApp : Application() {
    val warmup: StartupWarmup = StartupWarmup()
}
