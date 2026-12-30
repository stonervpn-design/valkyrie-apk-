package com.example.kmpios

import android.os.Build

actual fun currentPlatform(): PlatformInfo = PlatformInfo(
    osName = "Android",
    osVersion = Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT.toString(),
    runtime = "Android ART",
)
