package com.snapspend.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.snapspend.app.ui.components.TopBar
import com.snapspend.app.ui.theme.LocalSnapPalette

@Composable
fun PlaceholderScreen(title: String) {
    val c = LocalSnapPalette.current
    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        TopBar(title = title)
        Box(modifier = Modifier.fillMaxSize())
    }
}
