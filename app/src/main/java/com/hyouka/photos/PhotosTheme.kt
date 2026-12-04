package com.hyouka.photos

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun PhotosTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFFE7E7E7), onPrimary = Color(0xFF161616),
        background = Color(0xFF090909), onBackground = Color(0xFFF4F4F4),
        surface = Color(0xFF111111), onSurface = Color(0xFFF4F4F4),
        surfaceVariant = Color(0xFF242424), onSurfaceVariant = Color(0xFFBDBDBD)
    ), content = content)
}
