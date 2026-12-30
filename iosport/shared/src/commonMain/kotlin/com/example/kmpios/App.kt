package com.example.kmpios

import androidx.compose.runtime.Composable
import com.valkyrie.companion.app.ValkyrieApp

/** Entry composable, called by the iOS (MainViewController) and Android (MainActivity) hosts.
 *  Renders the real Valkyrie iOS build. */
@Composable
fun App() {
    ValkyrieApp()
}
