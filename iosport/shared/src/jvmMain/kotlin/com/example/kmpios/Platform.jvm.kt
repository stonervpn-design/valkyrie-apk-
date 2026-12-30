package com.example.kmpios

actual fun currentPlatform(): PlatformInfo = PlatformInfo(
    osName = System.getProperty("os.name") ?: "JVM",
    osVersion = System.getProperty("os.version") ?: "",
    runtime = "JVM",
)
