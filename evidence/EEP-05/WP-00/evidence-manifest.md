# WP-00 Evidence Manifest

**Run Date:** 2026-12-06  
**Evidence Class:** `SOURCE-INSPECTED` / `ENV-INSPECTED` (No build, unit test, or device execution performed)

---

## 1. Notion Updates & Reads

- `notion-fetch` on `42ebf76300268159bcfbeaf24951354e` (`include_discussions: true`) — Succeeded; full 96,004-byte page retrieved.
- `notion-fetch` on `notion://docs/notion-flavored-markdown-spec` — Succeeded.
- `notion-update-page` (`command: update_content`) on `42ebf76300268159bcfbeaf24951354e` — Succeeded with 0 warnings; reconciled top-level status and Sections 11.11, 13, 13.14, 14, 14.11.

---

## 2. Exact Shell Commands Executed & Exit Codes

| # | Command | Exit Code | Key Output / Finding |
|---|---|---|---|
| 1 | `git status --short --branch && git rev-parse HEAD && git branch -a && git log -n 5 --oneline` (in `Dictator-v2`) | `128` | `fatal: not a git repository` (Git repo is inside `FieldFlow_Sprint4_Complete`) |
| 2 | `pwd && ls -la && ls -la ..` | `0` | Confirmed `FieldFlow_Sprint4_Complete` and `.gstack` in `Dictator-v2` |
| 3 | `ls -la FieldFlow_Sprint4_Complete && git -C FieldFlow_Sprint4_Complete status --short --branch && git -C FieldFlow_Sprint4_Complete rev-parse HEAD && git -C FieldFlow_Sprint4_Complete branch -a && git -C FieldFlow_Sprint4_Complete log -n 5 --oneline` | `0` | Branch `feat/sprint6-digital-intelligence`, HEAD `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree |
| 4 | `java -version 2>&1; ... which javac; echo ANDROID_HOME=...; cat FieldFlow_Sprint4_Complete/local.properties; which adb && adb devices -l 2>&1; git -C FieldFlow_Sprint4_Complete remote -v` | `0` | `java: command not found`; `ANDROID_HOME=` unset; `local.properties` `sdk.dir=/home/machinerg/Android/Sdk`; 0 ADB devices; remote `roshithragh-byte/Dictator.git` |
| 5 | `cat .../gradle-wrapper.properties; cat .../gradle.properties; cat .../settings.gradle.kts; cat .../build.gradle.kts` | `0` | Gradle `9.6.0`; `android.suppressUnsupportedCompileSdk=36,37`; AAR metadata disabled; `-Xskip-metadata-version-check`; lint non-fatal |
| 6 | `find FieldFlow_Sprint4_Complete -maxdepth 4 -name "build.gradle.kts" -o -name "CMakeLists.txt" -o -name "libs.versions.toml" \| sort` | `0` | Enumerated all 12 Gradle files, `libs.versions.toml`, and `CMakeLists.txt` |
| 7 | `ls -la /home/machinerg/Android/Sdk ... /usr/lib/jvm ... which cmake ninja ... find ... core/stt` | `2` | Platforms `34`, `35`, `36.1`, `36-2`, `37.0`; build-tools `34/35/36`; NDK `27.0.12077973`; CMake `3.22.1`; `/usr/lib/jvm` absent |
| 8 | `find /opt /home/machinerg -maxdepth 4 -name "javac" ...; ls -la .../system-images .../emulator; ls -la .../.github` | `2` | System image `android-37.0` only; `.github` absent |
| 9 | `ls -d /opt/* /usr/local/* ... /snap/android-studio* ...; ls -la /home/machinerg/.gradle/wrapper/dists` | `0` | `/snap/android-studio` present; `gradle-9.6.0-bin` and `gradle-9.3.1-bin` cached |
| 10 | `/snap/android-studio/current/jbr/bin/java -version 2>&1; grep -nE ... sdd_android_dictaphone.md` | `0` | Studio JBR is OpenJDK `25.0.4.1`; verified SDD gesture, privacy, and API 30 specs |
| 11 | `grep -rn "app_name" .../res/; grep -rnE "silero\|whisper\|ggml\|license\|LICENSE" ...` | `0` | `app_name` = `Dictator`; `TranscriptionWorker` expects `ggml-base.en-q5_1.bin` and `silero_vad.onnx` |
| 12 | `grep -rn "allowBackup" .../AndroidManifest.xml; ls -la .../docs/; cat .../local.properties` | `0` | `android:allowBackup="false"` |

---

## 3. Produced WP-00 Artifact Paths

- [wp00_execution_report.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp00_execution_report.md)
- [wp00_decision_register.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp00_decision_register.md)
- [wp00_evidence_manifest.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp00_evidence_manifest.md)
- [wp01_handoff.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp01_handoff.md)
