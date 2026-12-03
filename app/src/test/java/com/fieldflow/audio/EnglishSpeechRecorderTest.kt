package com.fieldflow.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnglishSpeechRecorderTest {

    private class FakePcmBridge : PcmAudioBridge {
        override var onPcmFrame: ((ShortArray, Int) -> Unit)? = null
        var startCount = 0
        var stopCount = 0
        var lastRequestFocus: Boolean? = null

        override fun startCapture(folderId: String, requestAudioFocus: Boolean) {
            startCount++
            lastRequestFocus = requestAudioFocus
        }

        override fun stopCapture(): File? {
            stopCount++
            return null
        }

        override fun release() {}
    }

    private class FakeRecognizerHandle(val isOnDevice: Boolean) : SpeechRecognizerHandle {
        var listener: RecognitionListener? = null
        val startedIntents = mutableListOf<Intent>()
        var stopListeningCalls = 0
        var destroyCalls = 0

        override fun setRecognitionListener(listener: RecognitionListener) {
            this.listener = listener
        }

        override fun startListening(intent: Intent) {
            startedIntents.add(intent)
        }

        override fun stopListening() {
            stopListeningCalls++
        }

        override fun destroy() {
            destroyCalls++
        }
    }

    private class FakeRecognizerFactory(
        private val onDeviceAvailable: Boolean
    ) : SpeechRecognizerFactory {
        val created = mutableListOf<FakeRecognizerHandle>()

        override fun isRecognitionAvailable(context: Context): Boolean = true
        override fun isOnDeviceRecognitionAvailable(context: Context): Boolean = onDeviceAvailable

        override fun createStandard(context: Context): SpeechRecognizerHandle =
            FakeRecognizerHandle(isOnDevice = false).also { created.add(it) }

        override fun createOnDevice(context: Context): SpeechRecognizerHandle =
            FakeRecognizerHandle(isOnDevice = true).also { created.add(it) }
    }

    @Test
    fun api30To32_runsSpeechRecognizerOnlyWithoutStartingAudioCapture() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bridge = FakePcmBridge()
        val factory = FakeRecognizerFactory(onDeviceAvailable = true)

        val recorder = EnglishSpeechRecorder(
            context = context,
            audioBridge = bridge,
            sdkInt = Build.VERSION_CODES.S_V2,
            recognizerFactory = factory
        )

        recorder.start()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, bridge.startCount)
        assertFalse(recorder.isAudioBackupActive.value)
        assertEquals(1, factory.created.size)
        assertFalse(factory.created.first().isOnDevice)
        recorder.destroy()
    }

    @Test
    fun api33Pipe_fallsBackAndLatchesUnsupportedWhenStallWatchdogExpires() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bridge = FakePcmBridge()
        val factory = FakeRecognizerFactory(onDeviceAvailable = true)
        var unsupportedLatched = false

        val tempRead = File.createTempFile("pipe_r", ".tmp")
        val tempWrite = File.createTempFile("pipe_w", ".tmp")
        try {
            val recorder = EnglishSpeechRecorder(
                context = context,
                audioBridge = bridge,
                isPipeSupportedProvider = { !unsupportedLatched },
                onPipeUnsupportedDetected = { unsupportedLatched = true },
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                recognizerFactory = factory,
                pipeFactory = {
                    arrayOf(
                        ParcelFileDescriptor.open(tempRead, ParcelFileDescriptor.MODE_READ_ONLY),
                        ParcelFileDescriptor.open(tempWrite, ParcelFileDescriptor.MODE_WRITE_ONLY)
                    )
                },
                stallWatchdogMs = 2_000L
            )

            recorder.start()
            shadowOf(Looper.getMainLooper()).idle()

            // Initially started on-device piped recognizer with all 4 mandatory audio source extras
            assertEquals(1, bridge.startCount)
            assertEquals(false, bridge.lastRequestFocus)
            assertTrue(recorder.isAudioBackupActive.value)
            assertEquals(1, factory.created.size)
            assertTrue(factory.created.first().isOnDevice)
            val pipedIntent = factory.created.first().startedIntents.single()
            assertEquals(16_000, pipedIntent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, -1))
            assertEquals(1, pipedIntent.getIntExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, -1))

            // No callbacks arrive for 2 seconds -> watchdog fires fallback
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2_100))

            assertTrue(unsupportedLatched)
            assertFalse(recorder.isAudioBackupActive.value)
            assertEquals(1, bridge.stopCount)
            assertEquals(2, factory.created.size)
            assertFalse(factory.created.last().isOnDevice)

            recorder.destroy()
        } finally {
            tempRead.delete()
            tempWrite.delete()
        }
    }

    @Test
    fun stopAwaitsFinalOnResultsFlushBeforeDestroyingRecognizer() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val factory = FakeRecognizerFactory(onDeviceAvailable = false)

        val recorder = EnglishSpeechRecorder(
            context = context,
            audioBridge = null,
            sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            recognizerFactory = factory,
            finalFlushTimeoutMs = 400L
        )

        recorder.start()
        shadowOf(Looper.getMainLooper()).idle()
        val handle = factory.created.single()

        // Emit partial first, then stop() and deliver final onResults() before 400ms elapses
        val stopJob = async { recorder.stop() }
        delay(30)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, handle.stopListeningCalls)
        assertEquals(0, handle.destroyCalls)

        val finalBundle = Bundle().apply {
            putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("Remember to send the final report"))
        }
        handle.listener?.onResults(finalBundle)

        val transcript = stopJob.await()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("Remember to send the final report", transcript)
        assertEquals(1, handle.destroyCalls)
    }
}
