package com.neddy.nnotes.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main(args: Array<String>) = application {
    Window(onCloseRequest = ::exitApplication, title = "Sponka") {
        MaterialTheme {
            Text("Sponka")
        }
    }
}
