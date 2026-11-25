package com.fieldflow.ui.dictaphone.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * XJS 5000 / Sony ICD-SX712 Hardware & LCD Design System Tokens.
 *
 * Recreates the retro-reflective monochrome/amber LCD backlight, dark physical casing,
 * metallic accents, and physical tactile buttons.
 */
object DictaphoneTokens {

    // Device Casing & Bezel
    val MetalChassis = Color(0xFF1E2124)
    val BezelDark = Color(0xFF141618)
    val ButtonAccentSilver = Color(0xFF8A9096)
    val ButtonRecRed = Color(0xFFD32F2F)
    val ButtonStopBlack = Color(0xFF2B2D30)

    // LCD Screen Tokens (Sony Amber-Backlit Transflective LCD)
    val LcdBackgroundActive = Color(0xFFD28C2B)       // Warm amber backlight on
    val LcdBackgroundOff = Color(0xFF9E8B65)          // Ambient passive LCD greenish-amber
    val LcdPixelActive = Color(0xFF1A150D)            // High-contrast dark LCD segment
    val LcdPixelInactive = Color(0x221A150D)          // Ghost pixel / off segment
    val LcdGlow = Color(0x33FFA726)

    // Layout Dimensions
    val LcdCornerRadius = 4.dp
    val LcdBorderWidth = 2.dp
    val ChassisCornerRadius = 16.dp

    // Typography Specifications
    val LcdFontFamily = FontFamily.Monospace
    val TimerFontSize = 32.sp
    val IndicatorFontSize = 11.sp
    val FilenameFontSize = 14.sp
}
