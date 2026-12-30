package com.valkyrie.companion.app

actual fun epochSeconds(): Long = System.currentTimeMillis() / 1000L
