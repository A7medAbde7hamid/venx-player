package com.venx.player.desktop

import androidx.compose.material3.Text
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "VENX") {
        Text("VENX 2.0 - P0 skeleton")
    }
}
