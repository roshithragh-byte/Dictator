package com.fieldflow.ui.dictaphone.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fieldflow.ui.dictaphone.theme.DictaphoneTokens

/**
 * 4-Way Directional Controller with Center PLAY/ENTER button.
 * Reproduces Sony ICD-SX712 navigation jog dial.
 */
@Composable
fun HardwareDPad(
    onPlayEnter: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRewind: () -> Unit,
    onFastForward: () -> Unit,
    modifier: Modifier = Modifier
) {
    val outerSize = 150.dp
    val centerSize = 62.dp

    Box(
        modifier = modifier
            .size(outerSize)
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF3A3E42),
                        Color(0xFF202326)
                    )
                )
            )
            .border(2.dp, Color(0xFF555A60), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        // TOP: Previous
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 8.dp)
                .clickable { onPrevious() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "▲\n|◀◀",
                color = Color.LightGray,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // BOTTOM: Next
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (-8).dp)
                .clickable { onNext() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "▶▶|\n▼",
                color = Color.LightGray,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // LEFT: Rewind
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = 10.dp)
                .clickable { onRewind() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "◀◀",
                color = Color.LightGray,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // RIGHT: Fast Forward
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .offset(x = (-10).dp)
                .clickable { onFastForward() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "▶▶",
                color = Color.LightGray,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // CENTER: PLAY / ENTER
        Box(
            modifier = Modifier
                .size(centerSize)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            DictaphoneTokens.ButtonAccentSilver,
                            Color(0xFF5A6066)
                        )
                    )
                )
                .border(1.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                .clickable { onPlayEnter() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "PLAY\n►",
                color = Color.Black,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 11.sp
            )
        }
    }
}
