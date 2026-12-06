# WP-01A Toolchain Compatibility Report (Revised)

**Date:** 2026-12-06  
**Stage:** EEP-05 Controlled Execution — **WP-01A (Independent Review Corrections)**  
**Repository Baseline:** `roshithragh-byte/Dictator` (`feat/sprint6-digital-intelligence` @ `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree)  
**Status Distinction:** All findings below are **`RESEARCH / SOURCE-INSPECTED`**. **No Gradle build or test has been executed (`NOT RUN`).**

---

## A. Current-State Assessment

### 1. Exact Repository Versions Found
- **Gradle Wrapper (`gradle/wrapper/gradle-wrapper.properties`):** `9.6.0` (`gradle-9.6.0-bin.zip`)
- **Version Catalog (`gradle/libs.versions.toml`):**
  - AGP (`com.android.application` / `com.android.library`): `8.7.2`
  - Kotlin (`org.jetbrains.kotlin.android` / `org.jetbrains.kotlin.plugin.compose`): `2.0.21`
  - KSP (`com.google.devtools.ksp`): `2.0.21-1.0.28`
  - Hilt (`com.google.dagger.hilt.android` / `hilt-compiler`): `2.52`
  - Room (`room-runtime`, `room-ktx`, `room-compiler`, `room-testing`): `2.6.1`
  - WorkManager: `2.10.0`, ONNX Runtime: `1.20.0`, ML Kit GenAI Prompt: `1.0.0-beta4`, AndroidX AppFunctions (`appfunctions`, `appfunctions-compiler`): `1.0.0-rc01`, Robolectric: `4.16`, ASM: `9.9`, JUnit: `4.13.2`
- **Module SDK & Native Settings:**
  - `:app`: `compileSdk = 36`, `targetSdk = 35`, `minSdk = 30`, `applicationId = "com.fieldflow"`, `JavaVersion.VERSION_17`, `jvmTarget = "17"`
  - `:core:appfunctions`: `compileSdk = 36`, `minSdk = 30`, `jvmTarget = "17"`
  - `:core:stt`: `compileSdk = 35`, `minSdk = 30`, `abiFilters = ["arm64-v8a", "armeabi-v7a", "x86_64"]`, CMake `3.22.1` (`-std=c++17 -O3`, `c++_shared`)
  - All other 8 `core:*` modules: `compileSdk = 35`, `minSdk = 30`, `jvmTarget = "17"`
- **Local Machine Environment:** `java`/`javac` missing from `PATH`; `JAVA_HOME` unset; Android Studio JBR is OpenJDK `25.0.4.1`; Android SDK (`/home/machinerg/Android/Sdk`) has platforms `34`, `35`, `36.1` (symlinked as `android-36`), `36-2`, `37.0`, build-tools `34.0.0`/`35.0.0`/`36.0.0`, NDK `27.0.12077973`, CMake `3.22.1`.

### 2. Reassessment of Prior `AGP 8.13.2 + Kotlin 2.2.21` Proposal
Independent review correctly identified a material compatibility gap in the initial WP-01A proposal:
- Per Kotlin's official Gradle compatibility table ([kotlinlang.org](https://kotlinlang.org/docs/gradle-configure-project.html)), **Kotlin `2.2.20–2.2.21`** is officially supported only up to **AGP `8.11.1`** (and Gradle `7.6.3–8.14`). Pairing Kotlin `2.2.21` with **AGP `8.13.x`** is **outside** Kotlin `2.2.21`'s officially documented AGP range.
- Per Kotlin's official compatibility table, **Kotlin `2.3.0`** expands official AGP support to **`8.2.2–8.13.0`** (and Gradle `7.6.3–9.0.0`).

### 3. Hilt, Room & AppFunctions (`1.0.0-rc01`) Compatibility Analysis
- **Hilt (`2.52` -> `2.58`):** Hilt `2.52` fails on Kotlin `2.1+` metadata (`kotlinx-metadata-jvm` ceiling). Dagger/Hilt `2.57` unshaded `kotlin-metadata-jvm`, and **Hilt `2.58`** ([github.com/google/dagger/releases](https://github.com/google/dagger/releases)) supports Kotlin `2.3.0` metadata and Gradle `9.0` while remaining pre-AGP-9.0 (`2.59+` shifted focus to AGP `9.0`). Exact pin: **`2.58`** (if a `kotlin-metadata-jvm` resolution mismatch occurs, enforce `org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0` cleanly rather than `-Xskip-metadata-version-check`).
- **Room (`2.6.1` vs `2.7.1`):** Room `2.6.1` ([developer.android.com/jetpack/androidx/releases/room](https://developer.android.com/jetpack/androidx/releases/room)) is Android-only and pre-dates KSP `2.3.0` / KSP2 (Kotlin `2.3.0` deprecates/phases out KSP1). **Room `2.6.1` may remain only if it compiles cleanly under KSP `2.3.0`**; if `room-compiler:2.6.1` fails under KSP2, the exact minimum upgrade is **Room `2.7.1`** (KSP2/KMP-aligned, `room.generateKotlin = true` default, compatible with `minSdk = 30`).
- **AppFunctions (`androidx.appfunctions:appfunctions:1.0.0-rc01` & `appfunctions-compiler:1.0.0-rc01`):**
  - Latest AndroidX AppFunctions docs ([add-appfunctions](https://developer.android.com/ai/appfunctions/add-appfunctions), [releases/appfunctions](https://developer.android.com/jetpack/androidx/releases/appfunctions)) specify **`compileSdk 37+`**, **`targetSdk 36+`**, and **`AGP 9.1.0+`** for the current/1.0.0 integration path (`1.0.0-rc01` was released 2026-11-04 as the RC preceding `1.0.0`).
  - **Retention in Build Graph (V1-C Deferred per `G-09`):** `:core:appfunctions` remains in `settings.gradle.kts` and `:app` dependencies so the module stays compilable without pulling AGP `9.1.0+` / `compileSdk 37` / `targetSdk 36+` into V1-A. Its runtime capability remains gated (`@RequiresApi(36)`, deferred to V1-C). **Open verification item:** confirm during WP-01B whether `1.0.0-rc01` + `appfunctions-compiler:1.0.0-rc01` compiles under `AGP 8.13.0` + `compileSdk 36` + `KSP 2.3.0`.

---

## B. Candidate Matrix Comparison

| Dimension | Candidate 1: `AGP 8.9.1` | Candidate 2 (Revised): `AGP 8.13.0 + Kotlin 2.3.0` | Candidate 3: `AGP 9.1.0+` |
|---|---|---|---|
| **JDK** | `17` | `17` | `17` |
| **AGP** | `8.9.1` | `8.13.0` | `9.1.0`+ |
| **Gradle Wrapper** | `8.11.1` | `8.13` | `9.1.0`+ |
| **Kotlin / Compose Plugin** | `2.0.21` *(max official AGP: `8.5`)* | `2.3.0` *(official AGP: `8.2.2–8.13.0`)* | `2.3.0` |
| **KSP** | `2.0.21-1.0.28` | `2.3.0` *(standalone KSP2)* | `2.3.0` |
| **Hilt** | `2.52` | `2.58` | `2.59.2` |
| **Room** | `2.6.1` | `2.6.1` *(test first; fallback `2.7.1` if KSP2 fails)* | `2.7.1` |
| **AppFunctions** | `1.0.0-rc01` | `1.0.0-rc01` *(verify compile under `compileSdk 36`)* | `1.0.0` |
| **compileSdk / buildTools** | `36` *(unsupported by AGP 8.9; max official: `35`)* | `36` (unified) / `36.0.0` *(officially supported up to `36.1`)* | `37` |
| **minSdk / targetSdk** | `30` / `35` | `30` / `35` | `30` / `36+` |
| **NDK / CMake** | `27.0.12077973` / `3.22.1` | `27.0.12077973` / `3.22.1` | `27.0.12077973` / `3.22.1` |
| **Risks & Cost** | Cannot remove `android.suppressUnsupportedCompileSdk`. | Exact official AGP/Gradle/Kotlin/KSP/Hilt alignment; **unverified by build** (`1.0.0-rc01` & Room `2.6.1` under KSP `2.3.0` need build proof). | Major AGP 9 DSL/variant API rewrite + `targetSdk 36+` scope creep for V1-A. |

---

## C. Recommendation & D. Proposed G-10 Decision

**Research Candidate Recommended for Review:** **Candidate 2 (`AGP 8.13.0 + Gradle 8.13 + JDK 17 + Kotlin 2.3.0 + KSP 2.3.0 + Hilt 2.58 + Room 2.6.1 [fallback 2.7.1] + AppFunctions 1.0.0-rc01 + unified compileSdk 36 + minSdk 30 + targetSdk 35 + NDK 27.0.12077973 + CMake 3.22.1`)**.

> **G-10 Status:** **`DEFERRED — PENDING INDEPENDENT REVIEW & USER APPROVAL`**
>
> **Proposed G-10 Decision (Not Yet Approved):**
> - **JDK:** `17` (Eclipse Temurin)
> - **Gradle Wrapper:** `8.13`
> - **AGP:** `8.13.0`
> - **Kotlin (`kotlin-android`, `kotlin-compose`):** `2.3.0`
> - **KSP (`com.google.devtools.ksp`):** `2.3.0`
> - **Hilt (`hilt-android`, `hilt-compiler`):** `2.58`
> - **Room (`room-runtime`, `room-ktx`, `room-compiler`, `room-testing`):** `2.6.1` (exact fallback `2.7.1` if KSP `2.3.0` rejects `2.6.1`)
> - **AppFunctions (`appfunctions`, `appfunctions-compiler`):** `1.0.0-rc01` (module retained in build graph; V1-C runtime deferred per `G-09`)
> - **SDK:** Unified `compileSdk = 36`, `buildToolsVersion = "36.0.0"`, `minSdk = 30`, `targetSdk = 35`
> - **Native:** `ndkVersion = "27.0.12077973"`, CMake `3.22.1`, ABIs per `G-04`
> - **Bypasses:** Remove `android.suppressUnsupportedCompileSdk`, `*AarMetadata*` disabling, `-Xskip-metadata-version-check`, and non-fatal lint overrides.
