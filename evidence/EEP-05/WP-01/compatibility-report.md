# WP-01A Toolchain Compatibility Report

**Date:** 2026-12-06  
**Stage:** EEP-05 Controlled Execution — **WP-01A (Read-Only Compatibility Research)**  
**Repository Baseline:** `roshithragh-byte/Dictator` (`feat/sprint6-digital-intelligence` @ `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree)  
**Status Distinction:** All findings below are **`RESEARCH / SOURCE-INSPECTED`**. **No Gradle build or test has been executed (`NOT RUN`).**

---

## A. Current-State Assessment

### 1. Exact Repository Versions Found
- **Gradle Wrapper (`gradle/wrapper/gradle-wrapper.properties`):** `9.6.0` (`gradle-9.6.0-bin.zip`)
- **Version Catalog (`gradle/libs.versions.toml`):**
  - AGP (`android-application` / `android-library`): `8.7.2`
  - Kotlin (`kotlin-android` / `kotlin-compose`): `2.0.21`
  - KSP (`com.google.devtools.ksp`): `2.0.21-1.0.28`
  - Hilt (`com.google.dagger.hilt.android` / `hilt-compiler`): `2.52`
  - Room (`room-runtime`, `room-ktx`, `room-compiler`, `room-testing`): `2.6.1`
  - WorkManager: `2.10.0`
  - ONNX Runtime: `1.20.0`
  - ML Kit GenAI Prompt: `1.0.0-beta4`
  - AndroidX AppFunctions: `1.0.0-rc01`
  - Robolectric: `4.16`, ASM: `9.9`, JUnit: `4.13.2`
- **Module SDK & Native Settings:**
  - `:app`: `compileSdk = 36`, `targetSdk = 35`, `minSdk = 30`, `applicationId = "com.fieldflow"`, `JavaVersion.VERSION_17`, `jvmTarget = "17"`
  - `:core:appfunctions`: `compileSdk = 36`, `minSdk = 30`, `jvmTarget = "17"`
  - `:core:stt`: `compileSdk = 35`, `minSdk = 30`, `abiFilters = ["arm64-v8a", "armeabi-v7a", "x86_64"]`, CMake `3.22.1` (`-std=c++17 -O3`, `c++_shared`)
  - All other 8 `core:*` modules (`audio`, `data`, `export`, `overlay`, `playback`, `recording`, `transform`, `watcher`): `compileSdk = 35`, `minSdk = 30`, `jvmTarget = "17"`
  - No `buildSrc` or included builds exist.
- **Local Machine Environment:**
  - `java` / `javac` not on `PATH`; `JAVA_HOME` unset.
  - Android Studio bundled JBR (`/snap/android-studio/current/jbr/bin/java`) is **OpenJDK 25.0.4.1**.
  - Android SDK (`/home/machinerg/Android/Sdk`): platforms `34`, `35`, `36.1`, `36-2`, `37.0` (with symlinks `android-36 -> android-36.1`, `android-37 -> android-37.0`); build-tools `34.0.0`, `35.0.0`, `36.0.0`; NDK `27.0.12077973`; CMake `3.22.1`.

### 2. Compatibility Conflicts & Unsupported Combinations
1. **AGP `8.7.2` vs `compileSdk = 36`:** AGP 8.7 officially supports up to **API 35**. Compiling `:app` and `:core:appfunctions` with `compileSdk = 36` is unsupported by AGP 8.7.2.
2. **AGP `8.7.2` vs Gradle `9.6.0`:** AGP 8.7 documents **Gradle 8.9**; Gradle 9.6.0 is a major-version mismatch.
3. **Kotlin `2.0.21` vs AGP `8.7.2` & Gradle `9.6.0`:** Official Kotlin docs list Kotlin `2.0.20–2.0.21` as supporting Gradle `6.8.3–8.8` and AGP `7.1.3–8.5`.
4. **Missing JDK 17 / JBR 25 mismatch:** AGP 8.x requires **JDK 17**; Studio JBR is OpenJDK 25.0.4.1 (untested/unsupported for AGP 8.7.2).
5. **Split `compileSdk` across modules:** `:app` and `:core:appfunctions` use `36`, while all other 9 modules use `35`.

### 3. Build Configuration Bypasses & Why They Exist
- `gradle.properties`: `android.suppressUnsupportedCompileSdk=36,37` — suppresses the AGP 8.7.2 error/warning for `compileSdk 36`.
- Root `build.gradle.kts`:
  - Disables `*AarMetadata*` tasks — suppresses AAR metadata `minCompileSdk` / AGP compatibility checks.
  - Passes `-Xskip-metadata-version-check` — suppresses Kotlin compiler metadata version mismatch errors.
  - Sets `lint { abortOnError = false; checkReleaseBuilds = false }` — prevents lint failures from blocking builds.

### 4. Plugin & Processor Dependency Relationships
- **KSP (`ksp`)** processes **Room (`room-compiler`)** in `:core:data`, **Hilt (`hilt-compiler`)** in `:app`, and **AppFunctions (`appfunctions-compiler`)** in `:core:appfunctions`. KSP version must strictly match the Kotlin compiler version (`2.0.21-1.0.28` for Kotlin `2.0.21`; `2.2.21-2.0.4` or standalone `2.3.0` for Kotlin `2.2.x`).
- **Hilt** parses Kotlin metadata via `kotlinx-metadata-jvm`: Hilt `2.52` fails on Kotlin `2.1+` metadata (`Hilt 2.55+` required for Kotlin `2.1`; `Hilt 2.57+` required for Kotlin `2.2`).
- **Compose Compiler** (`org.jetbrains.kotlin.plugin.compose`) is version-locked to the Kotlin Gradle Plugin (`2.0.21` -> `2.2.21`).
- **AppFunctions (`1.0.0-rc01`)** in `:core:appfunctions` uses `@RequiresApi(36)` and `androidx.appfunctions` APIs, requiring `compileSdk >= 36` to compile (even though runtime AppFunctions is deferred to V1-C per `G-09`).

---

## B. Candidate Matrix Comparison

| Dimension | Candidate 1: Minimal Bump (`AGP 8.9.1`) | Candidate 2: Clean API 36 Alignment (`AGP 8.13.x`) | Candidate 3: Major Migration (`AGP 9.1.x`) |
|---|---|---|---|
| **JDK** | JDK 17 | JDK 17 | JDK 17 |
| **AGP** | `8.9.1` | `8.13.2` (or `8.13.0`) | `9.1.x` |
| **Gradle Wrapper** | `8.11.1` | `8.13` | `9.1.0+` |
| **Kotlin Gradle Plugin** | `2.0.21` *(plausible, not officially listed for AGP 8.9)* | `2.2.21` *(or `2.2.20`)* | `2.2.10+` |
| **KSP** | `2.0.21-1.0.28` | `2.2.21-2.0.4` (or `2.3.0`) | `2.2.x` / `2.3.0` |
| **Hilt / Room** | Hilt `2.52`, Room `2.6.1` | Hilt `2.57+`, Room `2.7.0+` (or `2.6.1` if compatible with KSP) | Hilt `2.57+`, Room `2.7.0+` |
| **compileSdk / buildTools** | `36` (`:app`, `:core:appfunctions`) / `35` (or `36`) — **unsupported by AGP 8.9** (max official: `35`) | `36` (unified across all modules) / buildTools `36.0.0` — **officially supported** (up to `36.1`) | `37` (per latest AppFunctions guide) |
| **minSdk / targetSdk** | `30` / `35` | `30` / `35` | `30` / `36+` (per AppFunctions skill) |
| **NDK / CMake** | `27.0.12077973` / `3.22.1` | `27.0.12077973` / `3.22.1` | `27.0.12077973`+ / `3.22.1` |
| **Official Compatibility** | AGP 8.9 max `compileSdk` is **35** (`developer.android.com`); Kotlin 2.0.21 max official AGP is `8.5` (`kotlinlang.org`). | AGP 8.13 officially supports **Gradle 8.13**, **JDK 17**, **compileSdk 36/36.1**, **NDK 27**. Kotlin `2.2.x` + Hilt `2.57+` avoids AGP 8.13 + Kotlin 2.0 `NoSuchMethodError`. | Officially supported for `compileSdk 37` & AppFunctions, but introduces major breaking DSL/variant API removals. |
| **Repo Changes Required** | Downgrade Gradle wrapper; keep `suppressUnsupportedCompileSdk=36` bypass. | Update wrapper, AGP, Kotlin, KSP, Hilt (+Room if needed); unify `compileSdk = 36`; pin NDK/CMake; remove all bypasses. | Major AGP 9 DSL migration + `targetSdk 36` behavior changes (out of V1-A scope). |
| **Risks & Cost** | **Cannot remove `suppressUnsupportedCompileSdk`**. Leaves project on an officially unsupported `compileSdk 36` + AGP 8.9 combination. | Moderate, well-bounded catalog bump (Kotlin 2.0 -> 2.2 + Hilt 2.52 -> 2.57). **Not yet build-tested.** | High migration cost and unnecessary `targetSdk 36` scope creep for V1-A (AppFunctions is V1-C). |

---

## C. Recommendation

**Recommend Candidate 2 (`JDK 17 + AGP 8.13.2 + Gradle 8.13 + compileSdk 36 + Kotlin 2.2.21 + KSP 2.2.21-2.0.4 + Hilt 2.57+ + NDK 27.0.12077973 + CMake 3.22.1`, keeping `minSdk = 30` and `targetSdk = 35`).**

- **Compatibility Confidence:** High on paper (officially supports `compileSdk 36` without `suppressUnsupportedCompileSdk`, pairs AGP 8.13 with Gradle 8.13 and JDK 17, and avoids the known Kotlin 2.0 + AGP 8.13 `BuildToolsApiClasspathEntrySnapshotTransform` `NoSuchMethodError`). **Must be treated as UNVERIFIED until WP-01B executes a clean build.**
- **Minimum Necessary Upgrades & Avoidable Work:** Avoids AGP 9.x breaking DSL rewrites and `targetSdk 36` permission/behavior shifts (AppFunctions is V1-C), while actually resolving the `compileSdk 36` mismatch that Candidate 1 (`AGP 8.9.1`) cannot resolve cleanly.
- **Reproducibility:** Removes `android.suppressUnsupportedCompileSdk`, `*AarMetadata*` disabling, `-Xskip-metadata-version-check`, and non-fatal lint overrides; pins NDK `27.0.12077973` and CMake `3.22.1` explicitly.
- **Local & CI Requirements:** Both local dev and GitHub Actions CI must provision **JDK 17** (`JAVA_HOME` / `temurin` 17), Android SDK Platform `36` (note: local symlink `android-36 -> android-36.1` should be verified against clean CI SDK `android-36`), Build Tools `36.0.0`, NDK `27.0.12077973`, and CMake `3.22.1`.

---

## D. Proposed G-10 Decision (For User Review)

> **Status:** `DEFERRED` (awaiting explicit user approval)
>
> **Proposed G-10 Decision:** Approve **Candidate 2** for WP-01B implementation:
> - **JDK:** 17 (Temurin/OpenJDK 17)
> - **Gradle Wrapper:** `8.13`
> - **AGP:** `8.13.2` (fallback `8.13.0` if needed)
> - **Kotlin / Compose Compiler:** `2.2.21`
> - **KSP:** `2.2.21-2.0.4` (or `2.3.0` if required during WP-01B validation)
> - **Hilt:** `2.57` (or latest `2.57.x`)
> - **Room:** `2.7.0` (or `2.6.1` if verified clean with KSP)
> - **SDK:** `compileSdk = 36` (unified), `minSdk = 30`, `targetSdk = 35`
> - **Native:** NDK `27.0.12077973`, CMake `3.22.1`, ABIs per `G-04` (`arm64-v8a` mandatory; `x86_64` for emulator/CI if needed)
> - **Bypass Removal:** Remove `android.suppressUnsupportedCompileSdk`, `*AarMetadata*` suppression, `-Xskip-metadata-version-check`, and non-fatal lint overrides once clean build passes.
