package com.example.kmpios

import platform.UIKit.UIDevice

actual fun currentPlatform(): PlatformInfo = PlatformInfo(
    osName = UIDevice.currentDevice.systemName,
    osVersion = UIDevice.currentDevice.systemVersion,
    runtime = "Kotlin/Native",
)
