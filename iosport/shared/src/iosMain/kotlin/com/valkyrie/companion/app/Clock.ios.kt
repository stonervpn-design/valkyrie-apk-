package com.valkyrie.companion.app

import platform.Foundation.NSDate

actual fun epochSeconds(): Long = NSDate().timeIntervalSince1970.toLong()
