package com.example.kmpios

data class PlatformInfo(
    val osName: String,
    val osVersion: String,
    val runtime: String,
) {
    fun badgeText(): String {
        val versionPart = osVersion.trim()
        val osLabel = if (versionPart.isEmpty()) osName else "$osName $versionPart"
        return "$osLabel | $runtime"
    }
}

expect fun currentPlatform(): PlatformInfo
