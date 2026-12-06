# WP-01A Toolchain Compatibility Report (Final Corrections)

**Date:** 2026-12-06  
**Stage:** EEP-05 Controlled Execution — **WP-01A (Final Documentation Corrections)**  
**Repository Baseline:** `roshithragh-byte/Dictator` (`feat/sprint6-digital-intelligence` @ `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree)  
**Governance State:** `WP-00: CLOSED` | `G-10: DEFERRED — NOT APPROVED` | `WP-01B: NOT STARTED — GATED`  
**Evidence Boundary:** All findings below are **`RESEARCH / SOURCE-INSPECTED / CACHE-INSPECTED`**. **No builds, tests, lint, or software installations have been executed (`NOT RUN`).**

---

## A. Compatibility Precision & Separation of Evidence

### 1. AGP, KGP, R8, and KSP Compatibility (Distinct Dimensions)
Each tool layer has its own documented compatibility boundary and must not be conflated:

1. **Android Gradle Plugin (AGP) Compatibility:**
   - Per [Android Gradle Plugin compatibility](https://developer.android.com/build/releases/about-agp), **AGP `8.13`** requires **Gradle `8.13`** and **JDK `17`**, and supports up to **`compileSdk 36.1`**. Per [AGP 8.10 release notes](https://developer.android.com/build/releases/agp-8-10-0-release-notes), **NDK `27.0.12077973`** is the default NDK baseline for AGP `8.10+`/`8.13`.
2. **Kotlin Gradle Plugin (KGP) Compatibility:**
   - Per [Kotlin Gradle configuration docs](https://kotlinlang.org/docs/gradle-configure-project.html), **Kotlin `2.3.0`** documents official support for **Gradle `7.6.3–9.0.0`** and **AGP `8.2.2–8.13.0`**.
   - Kotlin 2.3.0's published compatibility table explicitly lists AGP 8.13.0. It does not separately specify AGP 8.13.2. This omission does not establish whether AGP 8.13.2 is compatible or incompatible. Therefore, the exact Kotlin Gradle Plugin (KGP) integration compatibility of AGP 8.13.2 with Kotlin 2.3.0 remains unverified pending build validation.
3. **R8 Compatibility:**
   - Per [AGP 8.13 release notes](https://developer.android.com/build/releases/agp-8-13-0-release-notes), **AGP `8.13.2`** bundles **R8 `8.13.19`**, which provides built-in support for **Kotlin `2.3`**.
4. **KSP Compatibility & Minimums:**
   - Per the KSP `2.3.15` README section **Compatibility and Minimum Requirements** ([github.com/google/ksp/blob/2.3.15/README.md](https://github.com/google/ksp/blob/2.3.15/README.md)), **KSP `2.3.15`** documents the following minimum requirements:
     - **Gradle:** `8.13`
     - **Kotlin Gradle Plugin (KGP):** `2.2.10`
     - **Android Gradle Plugin (AGP), Android projects:** `8.12.0`
   - Release history is tracked separately in the KSP `2.3.15` release tag ([github.com/google/ksp/releases/tag/2.3.15](https://github.com/google/ksp/releases/tag/2.3.15), released 2026-12-03). Minimum supported versions do **not** prove every higher-version combination has been validated.

> **Explicit Qualification of `AGP 8.13.2 + Kotlin 2.3.0`:**  
> Do **not** infer that Kotlin `2.3.0` is officially certified with AGP `8.13.2` merely because AGP `8.13.0` is listed in Kotlin's table or because AGP `8.13.2` includes R8 `8.13.19`. **`AGP 8.13.2 + Kotlin 2.3.0` is a research candidate whose exact KGP integration compatibility has not yet been validated by a build.**

### 2. Hilt `2.58` & Kotlin `2.3.0` Metadata
- **Dagger Issue `#5059`:** [github.com/google/dagger/issues/5059](https://github.com/google/dagger/issues/5059) documents `[Hilt] Provided Metadata instance has version 2.3.0, while maximum supported version is 2.2.0` when `kotlin-metadata-jvm` resolves to `2.2.0`.
- **Candidate Configuration (Subject to Validation):** Because Dagger `2.57+` unshaded `kotlin-metadata-jvm`, **Hilt `2.58`** ([github.com/google/dagger/releases](https://github.com/google/dagger/releases)) is paired with an explicit **`ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")`** dependency in `:app/build.gradle.kts` (and `resolutionStrategy` force only if transitive resolution overrides it), removing `-Xskip-metadata-version-check`.
- **Verification Criterion (Deferred to WP-01B):** `:app:kspDebugKotlin` and `:app:compileDebugKotlin` succeed without `-Xskip-metadata-version-check`.

### 3. Room `2.6.1` Retention
- **Keep Room `2.6.1`** (`room-runtime`, `room-ktx`, `room-compiler`, `room-testing`) as the candidate baseline. Upgrade to `2.7.1` only if `KSP 2.3.15` exhibits a concrete processor incompatibility with `room-compiler:2.6.1` during WP-01B validation.

### 4. AppFunctions (`1.0.0-rc01` vs `1.0.0` Stable) & V1-A Exclusion
- **Version Distinction:**
  - **`1.0.0-rc01`** (released 2026-11-04, currently pinned in `gradle/libs.versions.toml`).
  - **`1.0.0` stable** (released 2026-11-18, [androidx/releases/appfunctions](https://developer.android.com/jetpack/androidx/releases/appfunctions)).
- **Inspected Local RC01 Artifact Evidence:** Inspection of the cached `appfunctions-1.0.0-rc01.aar` (`SHA-256: 8fc96d4d693e3a9a38f2184202f9578c89d3de51cb6a79a8aa2a793b946ce36a`) confirms:
  - `minCompileSdk=37`
  - `minAndroidGradlePluginVersion=9.1.0`
  - *(This RC01 metadata explains why `*AarMetadata*` was disabled in root `build.gradle.kts`, and does **not** automatically establish the exact requirements of stable `1.0.0`.)*
- **V1-A Build-Graph Exclusion (Preserving `G-09` & Source):**
  - Exclude `:core:appfunctions` from the V1-A build graph (`settings.gradle.kts`, `:app/build.gradle.kts`, `app/src/main/AndroidManifest.xml` service registration) while retaining `core/appfunctions/` source and `field_flow_app_functions.xml` in the repository for V1-C.
- **Mandatory V1-C Reactivation Gate:** Before restoring AppFunctions in V1-C, perform a fresh compatibility assessment of the then-current stable AppFunctions release covering:
  1. Maven coordinates and artifact metadata (`aar-metadata.properties`).
  2. `compileSdk` and `targetSdk` requirements.
  3. AGP and Kotlin/KGP compatibility.
  4. Manifest and source integration requirements.
  5. Runtime/API availability and device compatibility.
  6. Build and test validation.

---

## B. Candidate Matrix & Evidence Classification

| Component | Candidate Selection | Classification | Basis / Notes |
|---|---|---|---|
| **JDK** | `17` (Eclipse Temurin) | **Research-backed** | Required by AGP `8.13` (`about-agp`). |
| **Gradle Wrapper** | `8.13` | **Research-backed** | Minimum required by AGP `8.13` & KSP `2.3.15`. |
| **AGP** | `8.13.2` | **Research-backed (R8) / Unverified (KGP patch)** | Supports `compileSdk 36`; bundles R8 `8.13.19` (Kotlin `2.3`). |
| **Kotlin (`kotlin-android`, `kotlin-compose`)** | `2.3.0` | **Candidate / Unverified with `8.13.2`** | Official table lists `AGP 8.2.2–8.13.0`; `8.13.2` integration unverified by build. |
| **KSP (`com.google.devtools.ksp`)** | `2.3.15` | **Research-backed minimums / Unverified build** | Minimums: Gradle `8.13`, KGP `2.2.10`, AGP `8.12.0`. |
| **Hilt + Metadata Pin** | `2.58` + `kotlin-metadata-jvm:2.3.0` | **Candidate / Deferred validation** | Addresses Dagger `#5059`; requires WP-01B KSP build proof. |
| **Room** | `2.6.1` | **Candidate / Deferred validation** | Retained unless KSP `2.3.15` processor incompatibility is observed. |
| **`:core:appfunctions`** | Excluded from V1-A build graph | **Candidate (preserves `G-09`)** | RC01 AAR requires `minCompileSdk=37`, `minAGP=9.1.0`; source retained for V1-C. |
| **SDK** | `compileSdk 36`, `buildTools 36.0.0`, `minSdk 30`, `targetSdk 35` | **Research-backed / Preserves `G-04`** | Unified across active V1-A modules. |
| **Native** | `ndkVersion = "27.0.12077973"`, `cmake = "3.22.1"` | **Research-backed** | Default NDK for AGP `8.10+`/`8.13`; installed locally. |

---

## C. Proposed G-10 Decision (**`DEFERRED — NOT APPROVED`**)

> **Status:** **`DEFERRED — NOT APPROVED`** (Awaiting independent review and explicit user approval)
>
> Proposed candidate for WP-01B validation: **JDK 17 (Temurin) + Gradle 8.13 + AGP 8.13.2 + Kotlin 2.3.0 + KSP 2.3.15 + Hilt 2.58 + `ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")` + Room 2.6.1 + `compileSdk 36` + `buildTools 36.0.0` + `minSdk 30` + `targetSdk 35` + NDK `27.0.12077973` + CMake `3.22.1`**, excluding `:core:appfunctions` from the V1-A build graph (source retained for V1-C) and removing all compatibility bypasses.
