package com.fieldflow.ui.dictaphone.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fieldflow.recording.RecordingState
import com.fieldflow.ui.dictaphone.theme.DictaphoneTokens
import java.util.Locale

/**
 * SDD Section 5.1: XJS 5000 Hardware LCD Display Screen.
 *
 * Displays:
 * - Status header: Folder (FOLDER A), Rec State (REC, PAUSE, STOP, PLAY), Quality (MP3/LPCM)
 * - Large 7-segment elapsed timer (00:00:00)
 * - Recording filename / track number
 * - Simulated peak audio level meter
 */
@Composable
fun DictaphoneLcdDisplay(
    folderName: String = "FOLDER A",
    scenePreset: String = "VOICE 16k MO",
    recordingState: RecordingState = RecordingState.IDLE,
    elapsedMs: Long = 0L,
    fileName: String = "20261126_001.m4a",
    amplitudeNormalized: Float = 0f,
    modifier: Modifier = Modifier
) {
    val totalSeconds = elapsedMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val timeFormatted = String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DictaphoneTokens.LcdCornerRadius))
            .background(DictaphoneTokens.LcdBackgroundActive)
            .border(
                width = DictaphoneTokens.LcdBorderWidth,
                color = DictaphoneTokens.BezelDark,
                shape = RoundedCornerShape(DictaphoneTokens.LcdCornerRadius)
            )
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            // Top Status Bar: Folder, State, Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = folderName,
                    color = DictaphoneTokens.LcdPixelActive,
                    fontFamily = DictaphoneTokens.LcdFontFamily,
                    fontSize = DictaphoneTokens.IndicatorFontSize,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = when (recordingState) {
                        RecordingState.RECORDING -> "● REC"
                        RecordingState.PAUSED -> "❚❚ PAUSE"
                        RecordingState.FINALIZING -> "WAIT..."
                        RecordingState.ERROR -> "ERROR"
                        RecordingState.IDLE -> "STOP"
                    },
                    color = DictaphoneTokens.LcdPixelActive,
                    fontFamily = DictaphoneTokens.LcdFontFamily,
                    fontSize = DictaphoneTokens.IndicatorFontSize,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = scenePreset,
                    color = DictaphoneTokens.LcdPixelActive,
                    fontFamily = DictaphoneTokens.LcdFontFamily,
                    fontSize = DictaphoneTokens.IndicatorFontSize,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Main Elapsed Timer (Monospace 7-segment style)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                // Ghost segments underneath for hardware LCD realism
                Text(
                    text = "88:88:88",
                    color = DictaphoneTokens.LcdPixelInactive,
                    fontFamily = DictaphoneTokens.LcdFontFamily,
                    fontSize = DictaphoneTokens.TimerFontSize,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = timeFormatted,
                    color = DictaphoneTokens.LcdPixelActive,
                    fontFamily = DictaphoneTokens.LcdFontFamily,
                    fontSize = DictaphoneTokens.TimerFontSize,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Filename & Peak Level Meter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = fileName,
                    color = DictaphoneTokens.LcdPixelActive,
                    fontFamily = DictaphoneTokens.LcdFontFamily,
                    fontSize = DictaphoneTokens.FilenameFontSize,
                    fontWeight = FontWeight.Medium
                )

                // Simple simulated level meter bars [■■■■□□□□]
                val totalBars = 8
                val filledBars = (amplitudeNormalized.coerceIn(0f, 1f) * totalBars).toInt()
                val meterText = buildString {
                    append("L ")
                    repeat(filledBars) { append("■") }
                    repeat(totalBars - filledBars) { append("□") }
                }

                Text(
                    text = meterText,
                    color = DictaphoneTokens.LcdPixelActive,
                    fontFamily = DictaphoneTokens.LcdFontFamily,
                    fontSize = DictaphoneTokens.IndicatorFontSize
                )
            }
        }
    }
}
