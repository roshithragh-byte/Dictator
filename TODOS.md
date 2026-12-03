# TODOS

## Dictaphone Hardware UI

### Complete XJS 5000 Hardware Dictaphone UI, Playback & Audio Scene Presets (Wave 2)

**What:** Re-enable the Sony ICD-SX712 hardware dictaphone screen (`XjsDictaphoneScreen`) after fixing its 3 runtime defects and wiring its placeholder controls.

**Why:** Deferred from Wave 1 (`D2: D-DEFER-XJS`, Scope Reduction) so Wave 1 ships one coherent Capture Home UX without Toast-only buttons or corrupted stereo AAC files.

**Context:** Scaffolding exists on `feat/sprint6-digital-intelligence` in `app/src/main/java/com/fieldflow/ui/dictaphone/`, `:core:recording`, and `:core:playback`. Before re-enabling `ENABLE_HARDWARE_DICTAPHONE = true` and restoring the Radio toolbar entry in `MainActivity.kt:215-256`:
1. Fix `DictaphoneViewModel.nextFolder()` (`DictaphoneViewModel.kt:131-145`) so switching folders updates state without calling `startRecording(next)` + `stopRecording()` (which creates ghost 0s `.m4a` files and Room rows).
2. Fix `DictaphoneViewModel.nextScenePreset()` (`DictaphoneViewModel.kt:147-157`) to propagate the active preset label into `RecordingSnapshot` for LCD rendering.
3. Fix `AudioCaptureController.arm()` (`AudioCaptureController.kt:169-178`) to configure `AudioRecord` sample rate and channel mask to match `activePreset` (`initAacEncoder()` at lines 367-372) instead of hardcoding 16 kHz mono.
4. Wire PREVIOUS, NEXT, and ERASE callbacks in `MainActivity.kt:222-241` to real repository/playback actions instead of placeholder Toasts.
5. Share the unified `DictatorStoragePaths` + streaming `SafNoteWriter` spine established in Wave 1.

**Effort:** L (human: ~4 days / CC: ~45 min)
**Priority:** P2
**Depends on:** Wave 1 Capture Home & Storage hardening merge to `main`

## Editor

### Add Unified In-Editor Append Dictation to NoteEditorScreen (Wave 2)

**What:** Allow users editing an existing note in `NoteEditorScreen` to append new live voice dictation through the shared Wave 1 capture controller.

**Why:** Deferred from Wave 1 (`D3: D-DEFER-EDITOR-REC`, Scope Reduction) to eliminate the duplicate `EnglishSpeechRecorder` + `AudioCaptureController` instantiated directly in `MainActivity.kt:72-77` that bypassed `CaptureActionOrchestrator` and saved into legacy `A_Voice_Notes`.

**Context:** In Wave 1, `NoteEditorScreen` handles editing, Gemini Nano transforms, copy, print, PDF export, and segment playback. In Wave 2, inject one shared speech/capture controller into `NoteEditorViewModel` so appended dictation updates the existing note's `.md`/`.txt` file in `DictatorStoragePaths`, mirrors to SAF/MediaStore, and updates `recording_fts` cleanly.

**Effort:** M (human: ~1.5 days / CC: ~25 min)
**Priority:** P2
**Depends on:** Wave 1 `D-MIC-CAPTURE` single-pipe `EnglishSpeechRecorder`

## Offline STT & Overlay

### Vendor Native whisper.cpp JNI, Build Model Provisioning UI & Wire Overlay Routing (Wave 2)

**What:** Replace the stub Whisper JNI build with pinned `whisper.cpp`, add an in-app model download/import flow with SHA-256 verification, and connect `OverlayCaptureService` -> `TranscriptionWorker` -> `CaptureActionOrchestrator`.

**Why:** Deferred from Wave 1 (`D4: D-DEFER-WHISPER-OVERLAY`, Scope Reduction) because `core/stt/src/main/cpp/CMakeLists.txt:12` currently builds a stub when `whisper.cpp` is absent and no model provisioning UI exists (`docs/IMPLEMENTATION_STATUS.md:39-40`). Wave 1 hardens `TranscriptionWorker` to fail closed (`PENDING_MODEL`, single audio mirror, no Room overwrite).

**Context:** Start from `core/stt/src/main/cpp/CMakeLists.txt`, `core/stt/src/main/cpp/whisper_jni.cpp`, and `core/stt/src/main/java/com/fieldflow/stt/TranscriptionWorker.kt`. Requirements:
1. Fail-closed CMake release build if `whisper.cpp` submodule/source is absent.
2. Download/import UI for `ggml-base.en-q5_1.bin` and `silero_vad.onnx` into `filesDir/models/` with SHA-256 verification, disk-space check, and delete/re-download controls.
3. Re-process `PENDING_MODEL` recordings once models are installed.
4. Wire verified real transcripts into `CaptureActionOrchestrator` without double-mirroring audio or overwriting the original recording's `folderId`.
5. Run physical Android multi-ABI (`arm64-v8a`) inference + OOM profiling tests.

**Effort:** XL (human: ~2 weeks / CC: ~3 hours + device verification)
**Priority:** P1
**Depends on:** Wave 1 fail-closed `TranscriptionWorker` and Room v4 schema
