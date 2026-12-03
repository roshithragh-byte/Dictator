# Implementation Status and Production Readiness

**Branch:** `feat/sprint6-digital-intelligence` (base `main` at `e2517adda8203d5a24b2e1b9c48465ee9d44fab3`)  
**Scope:** Wave 1 Voice-to-Action Capture Home & Storage Hardening (`E1`–`E10`); Wave 2 deferrals tracked in [TODOS.md](../TODOS.md).

## Executive status

Wave 1 core capture, dual-action routing, streaming storage, reminders, crash-safe Undo, and fail-closed STT hardening are implemented with JVM/Robolectric unit test coverage (including Room v1→v4 `MigrationTestHelper`). Physical-device verification across Android API 30 and API 33+ remains required before production release.

Wave 2 items explicitly deferred (see [TODOS.md](../TODOS.md)):
1. XJS 5000 Hardware Dictaphone UI/playback/presets (gated behind `MainActivity.ENABLE_HARDWARE_DICTAPHONE = false`).
2. Unified in-editor append dictation in `NoteEditorScreen` (duplicate `MainActivity` recorder removed in Wave 1).
3. Vendored native `whisper.cpp` JNI linkage, model provisioning UI with SHA-256 verification, and Overlay → `CaptureActionOrchestrator` routing.

## Wave 1 Hardening Summary (JVM-tested; device matrix pending)

| Capability | Source evidence | Wave 1 Status | Remaining Device Verification |
|---|---|---|---|
| Room schema & migrations (v1→v4) | `FieldFlowDatabase`, `FieldFlowMigrationTest` | **Hardened & JVM-tested** (`fallbackToDestructiveMigration` removed; `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4` validated via `MigrationTestHelper`) | APK upgrade test on physical device |
| Path confinement & unified storage | `DictatorStoragePaths`, `SafNoteWriter`, `AudioCaptureController`, `DocumentExporter` | **Hardened & JVM-tested** (canonical sandbox checks, 8 KB streaming audio mirror, SAF fallback warning banner) | Revoked SAF tree permission & large `.m4a` on device |
| Single-mic capture & API 33+ pipe | `EnglishSpeechRecorder`, `EnglishSpeechRecorderTest` | **Hardened & JVM-tested** (API 33+ `createOnDeviceSpeechRecognizer` + 4 `EXTRA_AUDIO_SOURCE*` extras + 2s stall watchdog + `onDevicePipeSupported` fallback latch; API 30–32 `SpeechRecognizer`-only; 400ms final flush) | API 30 and API 33+ OEM physical-device mic test |
| Dual-action routing & prompt cap | `CaptureRoutingEngine`, `CaptureRoutingEngineTest` | **Hardened & JVM-tested** (10-reminder cap, title/notes truncation, 8s LLM timeout fallback, non-PII logs) | Gemini Nano NPU prompt latency on supported device |
| Reminders & Calendar opt-out | `AndroidReminderScheduler`, `ReminderNotificationWorker`, `ReminderSchedulerTest` | **Hardened & JVM-tested** (explicit `calendarSyncEnabled` opt-out, API 33+ `POST_NOTIFICATIONS` guard & Settings prompt) | Live reminder notification + calendar write/undo on device |
| Crash-safe 1-tap Undo | `CaptureActionOrchestrator`, `CaptureActionOrchestratorTest` | **Hardened & JVM-tested** (`ACTIVE → UNDOING → UNDONE` atomic claim, owned-audio sandbox check, startup `resumeInterruptedUndos()`) | Process-kill recovery test during active Undo |
| Widget launch boundary | `QuickCaptureTrampolineActivity`, `QuickCaptureNonce`, `QuickCaptureNonceTest` | **Hardened & JVM-tested** (non-exported trampoline + single-use in-process nonce) | `adb shell am start` external intent rejection test |
| Note Editor single-write save | `NoteEditorViewModel`, `NoteEditorSingleWriteTest` | **Hardened & JVM-tested** (single `NoteFileWriter` write + `recordSavedNoteMetadata` + unlink on Room failure; PDF exports to `Dictator/Exports`) | Interactive edit/transform/PDF share check |
| Offline Whisper STT worker | `TranscriptionWorker`, `TranscriptionWorkerTest` | **Fail-closed in Wave 1** (`PENDING_MODEL` + single idempotent audio mirror; zero placeholder `.txt`/FTS); real JNI deferred to Wave 2 | Wave 2 multi-ABI `whisper.cpp` & model provisioning |

## P0 release blockers

1. **Native STT is not guaranteed to be real.** CMake builds a stub if the Whisper checkout is missing. The JNI stub returns a placeholder transcript. The build must fail closed for release variants if real Whisper is not linked.
2. **Worker success semantics are unsafe.** Missing model assets currently produce placeholder text; empty decoded audio returns success without a persisted terminal state. A worker must not mark a recording `TRANSCRIBED` unless real transcription output has been persisted.
3. **Build configuration is machine-specific.** `app/build.gradle.kts` and `core/appfunctions/build.gradle.kts` refer to `/home/machinerg/Android/Sdk/platforms/android-36.1/android.jar`. Replace this with a documented, reproducible compile SDK / dependency arrangement.
4. **Two independent recording paths exist.** The overlay uses `AudioCaptureController` + WorkManager/Whisper; the main editor uses Android `SpeechRecognizer` + `AudioCaptureController`. Product intent, source of truth and behavior when SpeechRecognizer is unavailable must be made explicit.
5. **Crash recovery is not implemented by the observed design.** Recording state is held in service/controller memory; the recording row is generally created after transcription. A killed process can leave an incomplete M4A with no durable state record.
6. **Production data lifecycle is incomplete.** No delete/retention/export-import/restore contract was found. Backup is explicitly disabled in the manifest.

## P1 hardening

- Export Room schemas and implement explicit migrations.
- Replace free-form status strings with a constrained state model and documented transitions.
- Add recording/session IDs and idempotency guarantees to transcript append and worker processing.
- Serialize file writes per recording; use robust atomic replacement and fsync/close guarantees as appropriate.
- Validate and normalize all path-derived IDs and filenames.
- Bound AppFunctions result count and transcript payload size; define access and user-consent policy.
- Add FTS query validation and tests for operators, quotes, punctuation, empty input and Unicode.
- Add model download/import, checksum verification, version compatibility and deletion controls.
- Add explicit audio-focus/interruption handling, storage quota checks, thermal/battery budgets and observability.
- Synchronize Quick Settings tile state with actual service/overlay state.
- Add lifecycle-safe PDF/print handling and unique export filenames.

## Product decisions required

1. Is Android `SpeechRecognizer` a supported online/OS-provided convenience mode, or should the product expose only local Whisper transcription?
2. Should recordings be created and visible immediately, before transcription, including `RECORDING`, `QUEUED`, `TRANSCRIBING`, `TRANSCRIBED`, `FAILED`, `INTERRUPTED`?
3. Are model assets downloaded in-app, imported by the user, or provisioned by a release package?
4. Is public Documents mirroring a supported v1 feature, and where is its user preference persisted?
5. What is the supported minimum Android version for AppFunctions? The app minSdk is 30, while the service class is annotated `@RequiresApi(36)`.
6. Should Dictator or FieldFlow be the public product name?
7. Is backup disabled permanently, or is a backup/export/restore feature required before release?

## Evidence policy

This status is based on source inspection only. A status may be upgraded to **Verified** only with a reproducible test result that identifies device/API level, build variant, model assets and test procedure. A passing JVM test does not verify Android service policy, codec behavior, JNI linkage or on-device model availability.
