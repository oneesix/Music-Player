package com.leejlredstar.amll.compose

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

/** Host overrides for colors, font and costly effects. The defaults keep the original AMLL look. */
data class AmllHostStyle(
    val activeColor: Color = Color.White.copy(alpha = 0.98f),
    val inactiveColor: Color = Color(0xFFCDCDCD),
    val subLineColor: Color = Color(0xFFE1E1E1),
    val dotColor: Color = Color.White,
    val fontFamily: FontFamily? = null,
    val blur: Boolean = true,
    /** Text glow and text shadows. */
    val glow: Boolean = true,
)

val LocalAmllHostStyle = compositionLocalOf { AmllHostStyle() }
