package com.fieldflow.audio

import android.media.AudioFormat

/**
 * SDD Section 9.3: Recording Scene Presets for XJS 5000.
 */
enum class RecordingPreset(
    val label: String,
    val sampleRateHz: Int,
    val channelConfig: Int,
    val bitrate: Int,
    val isStereo: Boolean
) {
    VOICE_NOTES(
        label = "VOICE",
        sampleRateHz = 16_000,
        channelConfig = AudioFormat.CHANNEL_IN_MONO,
        bitrate = 32_000,
        isStereo = false
    ),
    INTERVIEW(
        label = "INTERVIEW",
        sampleRateHz = 44_100,
        channelConfig = AudioFormat.CHANNEL_IN_MONO,
        bitrate = 64_000,
        isStereo = false
    ),
    MEETING(
        label = "MEETING",
        sampleRateHz = 44_100,
        channelConfig = AudioFormat.CHANNEL_IN_STEREO,
        bitrate = 128_000,
        isStereo = true
    ),
    LECTURE(
        label = "LECTURE",
        sampleRateHz = 44_100,
        channelConfig = AudioFormat.CHANNEL_IN_MONO,
        bitrate = 64_000,
        isStereo = false
    ),
    HIGH_QUALITY(
        label = "HQ MUSIC",
        sampleRateHz = 44_100,
        channelConfig = AudioFormat.CHANNEL_IN_STEREO,
        bitrate = 192_000,
        isStereo = true
    );

    val displayString: String
        get() = "$label ${sampleRateHz / 1000}k ${if (isStereo) "ST" else "MO"}"
}
