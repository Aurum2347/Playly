package com.playly.player.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * A light tick each time [condition] turns true (a slider reaching its neutral point: 1×, 0 dB),
 * never for the value it starts with.
 */
@Composable
fun TickWhen(condition: Boolean) {
    val haptics = LocalHapticFeedback.current
    val first = remember { BooleanBox(true) }
    LaunchedEffect(condition) {
        if (condition && !first.value) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        first.value = false
    }
}

private class BooleanBox(var value: Boolean)
