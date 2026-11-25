package com.fieldflow.ui.dictaphone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fieldflow.recording.RecordingSnapshot
import com.fieldflow.recording.RecordingState
import com.fieldflow.ui.dictaphone.components.DictaphoneLcdDisplay
import com.fieldflow.ui.dictaphone.components.HardwareDPad
import com.fieldflow.ui.dictaphone.components.HardwarePushButton
import com.fieldflow.ui.dictaphone.theme.DictaphoneTokens

/**
 * SDD Section 1.1, 2.2 & 5.1: XJS 5000 Digital Dictaphone Screen.
 * Faithful software recreation of Sony ICD-SX712 handheld audio recorder.
 */
@Composable
fun XjsDictaphoneScreen(
    snapshot: RecordingSnapshot,
    onRecPauseClick: () -> Unit,
    onStopClick: () -> Unit,
    onPlayClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onRewindClick: () -> Unit,
    onFastForwardClick: () -> Unit,
    onFolderClick: () -> Unit,
    onMenuClick: () -> Unit,
    onTrackMarkClick: () -> Unit,
    onEraseClick: () -> Unit,
    onHoldToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F1012)),
        contentAlignment = Alignment.Center
    ) {
        // Physical Device Chassis
        Column(
            modifier = Modifier
                .width(360.dp)
                .fillMaxSize()
                .padding(vertical = 16.dp, horizontal = 12.dp)
                .shadow(12.dp, RoundedCornerShape(DictaphoneTokens.ChassisCornerRadius))
                .clip(RoundedCornerShape(DictaphoneTokens.ChassisCornerRadius))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            DictaphoneTokens.MetalChassis,
                            Color(0xFF16181A),
                            DictaphoneTokens.BezelDark
                        )
                    )
                )
                .border(2.dp, Color(0xFF383C42), RoundedCornerShape(DictaphoneTokens.ChassisCornerRadius))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Stereo Mic Grill Header & Branding
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "XJS 5000",
                    color = Color.LightGray,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Black,
                    fontSize = 15.sp,
                    letterSpacing = 1.5.sp
                )

                Text(
                    text = if (snapshot.isLocked) "🔒 HOLD ON" else "HOLD OFF",
                    color = if (snapshot.isLocked) Color(0xFFFF9800) else Color.DarkGray,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "DIGITAL RECORDER",
                    color = Color.Gray,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Hardware LCD Display
            DictaphoneLcdDisplay(
                folderName = "FOLDER ${snapshot.activeFolderId}",
                scenePreset = snapshot.activeScenePreset,
                recordingState = snapshot.state,
                elapsedMs = snapshot.elapsedDurationMs,
                fileName = snapshot.activeRecordingId?.let { "${it.take(12)}.m4a" } ?: "READY",
                amplitudeNormalized = snapshot.amplitudeNormalized
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Row 1 Hardware Buttons: FOLDER, MENU, T-MARK, ERASE
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                HardwarePushButton(
                    label = "FOLDER",
                    onClick = onFolderClick,
                    size = 46.dp,
                    subLabel = "SELECT"
                )

                HardwarePushButton(
                    label = "MENU",
                    onClick = onMenuClick,
                    size = 46.dp,
                    subLabel = "SCENE"
                )

                HardwarePushButton(
                    label = "T-MARK",
                    onClick = onTrackMarkClick,
                    size = 46.dp,
                    subLabel = "INDEX"
                )

                HardwarePushButton(
                    label = "ERASE",
                    onClick = onEraseClick,
                    size = 46.dp,
                    baseColor = Color(0xFF4A4E54),
                    subLabel = "DEL"
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Directional Pad / Navigation & PLAY
            HardwareDPad(
                onPlayEnter = onPlayClick,
                onPrevious = onPreviousClick,
                onNext = onNextClick,
                onRewind = onRewindClick,
                onFastForward = onFastForwardClick
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Primary Rec & Stop Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // STOP Button
                HardwarePushButton(
                    label = "■ STOP",
                    onClick = onStopClick,
                    baseColor = DictaphoneTokens.ButtonStopBlack,
                    size = 64.dp,
                    subLabel = "FINALIZE"
                )

                // HOLD Switch Toggle
                HardwarePushButton(
                    label = if (snapshot.isLocked) "UNLOCK" else "HOLD",
                    onClick = onHoldToggle,
                    baseColor = if (snapshot.isLocked) Color(0xFFE65100) else Color(0xFF37474F),
                    size = 52.dp,
                    subLabel = "LOCK"
                )

                // REC / PAUSE Button
                HardwarePushButton(
                    label = when (snapshot.state) {
                        RecordingState.RECORDING -> "❚❚ PAUSE"
                        RecordingState.PAUSED -> "● REC"
                        else -> "● REC"
                    },
                    onClick = onRecPauseClick,
                    baseColor = DictaphoneTokens.ButtonRecRed,
                    size = 68.dp,
                    subLabel = "REC/PAUSE"
                )
            }
        }
    }
}
