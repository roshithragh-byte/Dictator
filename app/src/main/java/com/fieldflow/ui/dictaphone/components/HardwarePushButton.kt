package com.fieldflow.ui.dictaphone.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fieldflow.ui.dictaphone.theme.DictaphoneTokens

/**
 * Tactile physical push-button recreating Sony ICD-SX712 controls.
 */
@Composable
fun HardwarePushButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    baseColor: Color = DictaphoneTokens.ButtonAccentSilver,
    size: Dp = 56.dp,
    isRound: Boolean = true,
    subLabel: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val shape = if (isRound) CircleShape else RoundedCornerShape(12.dp)
    val buttonElevation = if (isPressed) 1.dp else 4.dp

    val gradient = if (isPressed) {
        Brush.verticalGradient(
            colors = listOf(
                baseColor.copy(alpha = 0.7f),
                baseColor
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                baseColor,
                baseColor.copy(alpha = 0.65f)
            )
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .shadow(buttonElevation, shape)
                .clip(shape)
                .background(gradient)
                .border(
                    width = 1.5.dp,
                    color = if (isPressed) Color.Black else Color(0x66FFFFFF),
                    shape = shape
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (baseColor == DictaphoneTokens.ButtonRecRed) Color.White else Color.Black,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp
            )
        }

        if (subLabel != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subLabel,
                color = Color.LightGray,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
