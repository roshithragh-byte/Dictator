# WP-00 Evidence Manifest (Corrected)

**Run Date:** 2026-12-06  
**Evidence Class:** `SOURCE-INSPECTED` / `ENV-INSPECTED` (No Gradle build, unit test, or device execution performed)

---

## 1. Notion Operations

- `notion-fetch` on `42ebf76300268159bcfbeaf24951354e` (`include_discussions: true`) — Succeeded; full 96,004-byte page retrieved.
- `notion-fetch` on `notion://docs/notion-flavored-markdown-spec` — Succeeded.
- `notion-update-page` (`command: update_content`) on `42ebf76300268159bcfbeaf24951354e` — Succeeded (0 warnings); reconciled top-level status and Sections 11.11, 13, 13.14, 14, 14.11.
- `notion-update-page` (`command: insert_content`) on `42ebf76300268159bcfbeaf24951354e` — Succeeded (0 warnings); added `evidence/antigravity` convention to Section 1.

---

## 2. Exact Shell Commands Executed & Exit Codes

All commands below were executed in `/home/machinerg/SourceCode/Dictator-v2` unless otherwise noted. Compound commands separated by `;` report the exit code of their final subcommand.

| # | Complete Command Executed | Exit Code | Attribution & Observed Output |
|---|---|---|---|
| 1 | `git status --short --branch && git rev-parse HEAD && git branch -a && git log -n 5 --oneline` | `128` | `fatal: not a git repository` (parent `Dictator-v2` is not a Git repo; aborted at `git status`) |
| 2 | `pwd && ls -la && ls -la ..` | `0` | Confirmed `.gstack` and `FieldFlow_Sprint4_Complete` in `Dictator-v2` |
| 3 | `ls -la FieldFlow_Sprint4_Complete && git -C FieldFlow_Sprint4_Complete status --short --branch && git -C FieldFlow_Sprint4_Complete rev-parse HEAD && git -C FieldFlow_Sprint4_Complete branch -a && git -C FieldFlow_Sprint4_Complete log -n 5 --oneline` | `0` | Branch `feat/sprint6-digital-intelligence`, HEAD `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree |
| 4 | `java -version 2>&1; echo "---"; which javac; echo "ANDROID_HOME=$ANDROID_HOME"; echo "ANDROID_SDK_ROOT=$ANDROID_SDK_ROOT"; cat FieldFlow_Sprint4_Complete/local.properties; echo "---"; which adb && adb devices -l 2>&1; echo "---"; git -C FieldFlow_Sprint4_Complete remote -v` | `0` *(from final `git remote -v`)* | `java -version` failed (`java: command not found`); `ANDROID_HOME` & `ANDROID_SDK_ROOT` empty; `local.properties` `sdk.dir=/home/machinerg/Android/Sdk`; `/usr/bin/adb` 0 devices attached; remote `roshithragh-byte/Dictator.git` |
| 5 | `cat FieldFlow_Sprint4_Complete/gradle/wrapper/gradle-wrapper.properties; echo "---"; cat FieldFlow_Sprint4_Complete/gradle.properties; echo "---"; cat FieldFlow_Sprint4_Complete/settings.gradle.kts; echo "---"; cat FieldFlow_Sprint4_Complete/build.gradle.kts` | `0` | Gradle `9.6.0`; `android.suppressUnsupportedCompileSdk=36,37`; AAR metadata disabled; `-Xskip-metadata-version-check`; lint non-fatal |
| 6 | `find FieldFlow_Sprint4_Complete -maxdepth 4 -name "build.gradle.kts" -o -name "CMakeLists.txt" -o -name "libs.versions.toml" \| sort` | `0` | Enumerated all 12 Gradle files, `libs.versions.toml`, and `CMakeLists.txt` |
| 7 | `ls -la /home/machinerg/Android/Sdk /home/machinerg/Android/Sdk/platforms /home/machinerg/Android/Sdk/ndk /home/machinerg/Android/Sdk/cmake /home/machinerg/Android/Sdk/build-tools 2>&1; echo "---"; ls -la /usr/lib/jvm 2>&1; echo "---"; which cmake ninja 2>&1; find FieldFlow_Sprint4_Complete/core/stt -maxdepth 4 -name "CMakeLists.txt" -o -name "*.cpp" -o -name "*.c"` | `0` *(from final `find`)* | Platforms `34`, `35`, `36.1`, `36-2`, `37.0`; build-tools `34/35/36`; NDK `27.0.12077973`; CMake `3.22.1`; `/usr/lib/jvm` absent (`No such file or directory`); `/usr/bin/cmake` & `/usr/bin/ninja` present; `CMakeLists.txt` & `whisper_jni.cpp` found |
| 8 | `find /opt /home/machinerg -maxdepth 4 -name "javac" 2>/dev/null; echo "---"; ls -la /home/machinerg/Android/Sdk/system-images /home/machinerg/Android/Sdk/emulator 2>&1; echo "---"; ls -la FieldFlow_Sprint4_Complete/.github 2>&1` | `2` *(from final `ls .github`)* | `javac` not found in `/opt` or `/home/machinerg` (depth 4); system image `android-37.0` only; emulator binary present; `.github` absent (`No such file or directory`) |
| 9 | `which -a java javac 2>&1; find / -maxdepth 4 -name "javac" 2>/dev/null; echo "---"; env \| grep -iE "JAVA\|JDK\|ANDROID\|GRADLE\|NDK" \|\| true` | `0` | No `java`/`javac` on `PATH` or depth 4; no `JAVA`/`JDK`/`ANDROID`/`GRADLE`/`NDK` env vars set |
| 10 | `find /home/machinerg /opt /usr/local /snap -name "javac" -type f 2>/dev/null \| head -n 20; echo "---"; grep -nE "120\|hold\|slide\|mirror\|backup\|model\|API 30\|arm64\|clipboard\|AppFunction" FieldFlow_Sprint4_Complete/sdd_android_dictaphone.md \| head -n 30` | `CANCELED` (`task-49`) | **Output unavailable** — background task timed out/canceled before completion |
| 11 | `grep -rn "allowBackup" FieldFlow_Sprint4_Complete/app/src/main/AndroidManifest.xml; echo "---"; ls -la FieldFlow_Sprint4_Complete/docs/ 2>&1; echo "---"; cat FieldFlow_Sprint4_Complete/local.properties` | `0` | `android:allowBackup="false"`; `docs/` tree listed; `local.properties` confirmed |
| 12 | `ls -d /opt/* /usr/local/* /home/machinerg/.sdkman/candidates/java/* /home/machinerg/android-studio* /snap/android-studio* /home/machinerg/.jdks/* 2>/dev/null \|\| true; echo "---"; ls -la /home/machinerg/.gradle/wrapper/dists 2>&1` | `0` | `/snap/android-studio` present; `gradle-9.6.0-bin` and `gradle-9.3.1-bin` cached |
| 13 | `/snap/android-studio/current/jbr/bin/java -version 2>&1; echo "---"; grep -nE "120\|hold\|slide\|mirror\|backup\|model\|API 30\|arm64\|clipboard\|AppFunction" FieldFlow_Sprint4_Complete/sdd_android_dictaphone.md \| head -n 30` | `0` | Studio JBR is OpenJDK `25.0.4.1`; SDD gesture, privacy, and API 30 lines retrieved |
| 14 | `grep -rn "app_name" FieldFlow_Sprint4_Complete/app/src/main/res/; echo "---"; grep -rnE "silero\|whisper\|ggml\|license\|LICENSE" FieldFlow_Sprint4_Complete/core/stt/src/main/ FieldFlow_Sprint4_Complete/README.md FieldFlow_Sprint4_Complete/TODOS.md \| head -n 30` | `0` | `app_name` = `Dictator`; `TranscriptionWorker` references `ggml-base.en-q5_1.bin` and `silero_vad.onnx` |

---

## 3. Produced WP-00 Artifact Paths

- [wp00_execution_report.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp00_execution_report.md)
- [wp00_decision_register.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp00_decision_register.md)
- [wp00_evidence_manifest.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp00_evidence_manifest.md)
- [wp01_handoff.md](file:///home/machinerg/.gemini/antigravity/brain/8067da9d-3c60-4ca8-8a89-115eef2e456e/wp01_handoff.md)
