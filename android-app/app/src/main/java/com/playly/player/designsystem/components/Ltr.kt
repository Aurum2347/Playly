package com.playly.player.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * Lays [content] out left to right even in an RTL locale (Arabic, Persian, Hebrew). For media
 * transport rows, timelines, time labels and graphs: like Spotify and YouTube Music, those keep
 * the LTR order everywhere. Everything else mirrors as usual.
 */
@Composable
fun KeepLtr(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}
