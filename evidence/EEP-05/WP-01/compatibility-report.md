# WP-01A Toolchain Compatibility Report (Second Revision)

**Date:** 2026-12-06  
**Stage:** EEP-05 Controlled Execution — **WP-01A (Second Independent Review Corrections)**  
**Repository Baseline:** `roshithragh-byte/Dictator` (`feat/sprint6-digital-intelligence` @ `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree)  
**Status Distinction:** All findings below are **`RESEARCH / SOURCE-INSPECTED`**. **No Gradle build or test has been executed (`NOT RUN`).**

---

## A. Current-State & Independent Review Findings

### 1. AGP `8.13.0` vs `8.13.2` (KGP vs D8/R8 Compatibility)
- **D8/R8 Compatibility:** Android's AGP `8.13.2` release notes ([agp-8-13-0-release-notes](https://developer.android.com/build/releases/agp-8-13-0-release-notes)) explicitly state that **AGP `8.13.2` uses R8 `8.13.19`**, which provides built-in support for **Kotlin `2.3`**.
- **KGP Compatibility Discrepancy:** Kotlin's official compatibility table ([kotlinlang.org](https://kotlinlang.org/docs/gradle-configure-project.html)) lists **Kotlin `2.3.0`** as officially supporting **AGP `8.2.2–8.13.0`** and **Gradle `7.6.3–9.0.0`**. That table tracks the `8.13.0` minor baseline rather than patch `8.13.2`, whereas `AGP 8.13.2` explicitly adds `R8 8.13.19` for Kotlin `2.3`.
- **Assessment:** **`AGP 8.13.2` + `Gradle 8.13` + `JDK 17` + `Kotlin 2.3.0`** is the most coherent candidate because it retains `8.13` alignment while picking up `R8 8.13.19` for Kotlin `2.3`.

### 2. Hilt `2.58` & Dagger Issue `#5059` (`kotlin-metadata-jvm`)
- **Do not assume automatic Kotlin `2.3` compatibility:** Dagger issue `#5059` ([github.com/google/dagger/issues/5059](https://github.com/google/dagger/issues/5059)) documents `[Hilt] Provided Metadata instance has version 2.3.0, while maximum supported version is 2.2.0` when `kotlin-metadata-jvm` defaults to `2.2.0`.
- **Exact Configuration:** Because Dagger `2.57+` unshaded `kotlin-metadata-jvm`, `:app/build.gradle.kts` must explicitly pin `ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")` (and/or force `org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0` in `configurations.all` if transitive resolution downgrades it), **without** using `-Xskip-metadata-version-check`.
- **Verification Criterion:** `:app:kspDebugKotlin` and `:app:compileDebugKotlin` succeed with `-Xskip-metadata-version-check` removed.

### 3. KSP `2.3.15` vs `2.3.0`
- **KSP `2.3.15`** (released 2026-12-03, [github.com/google/ksp/releases](https://github.com/google/ksp/releases)) enforces minimum **Gradle `8.13`**, **KGP `2.2.10`**, and **AGP `8.12.0`** (or `9.0.0-alpha14+` for built-in Kotlin).
- **Comparison & Selection:** Both `2.3.0` and `2.3.15` satisfy `Gradle 8.13 + AGP 8.13.2 + Kotlin 2.3.0`. Recommend **`KSP 2.3.15`** as the latest `2.3.x` KSP2 patch release with bug fixes over `2.3.0`.

### 4. AppFunctions `1.0.0-rc01` Build-Graph Conflict (`aar-metadata.properties`)
Inspection of the cached `appfunctions-1.0.0-rc01.aar` (`~/.gradle/caches/modules-2/files-2.1/androidx.appfunctions/appfunctions/1.0.0-rc01/.../appfunctions-1.0.0-rc01.aar`) confirms:
```properties
aarFormatVersion=1.0
aarMetadataVersion=1.0
minCompileSdk=37
minCompileMinorSdk=0
minCompileSdkExtension=0
minAndroidGradlePluginVersion=9.1.0
coreLibraryDesugaringEnabled=false
```
- **Why `*AarMetadata*` was disabled in root `build.gradle.kts`:** `androidx.appfunctions:appfunctions:1.0.0-rc01` hard-requires **`minCompileSdk=37`** and **`minAndroidGradlePluginVersion=9.1.0`** in its AAR metadata. Therefore, **`:core:appfunctions` CANNOT pass `checkDebugAarMetadata` under `AGP 8.13.2` + `compileSdk 36`** once the `*AarMetadata*` bypass is removed.
- **V1-A Build-Graph Resolution (Preserving `G-09` V1-C Scope):**
  - **Recommended for V1-A:** Exclude `:core:appfunctions` from the **V1-A build graph** while **retaining all `core/appfunctions/` source files and `field_flow_app_functions.xml` in the repository for V1-C reactivation**:
    1. Comment out / remove `include(":core:appfunctions")` in `settings.gradle.kts`.
    2. Remove `implementation(project(":core:appfunctions"))` from `app/build.gradle.kts`.
    3. Remove or move `FieldFlowAppFunctionService` registration from `app/src/main/AndroidManifest.xml` (since the service class lives in `:core:appfunctions`).
    4. **Reactivation in V1-C:** Re-enable the `include`, `:app` dependency, and manifest service when upgrading to `AGP 9.1.0+` + `compileSdk 37` + `targetSdk 36+` for V1-C.
  - **Alternative (Rejected for V1-A):** Upgrading to `AGP 9.1.0+` + `compileSdk 37` + `targetSdk 36+` now introduces major AGP 9 DSL/variant API breaking changes and `targetSdk 36+` scope creep solely for a feature deferred to V1-C (`G-09`).

### 5. Room `2.6.1` Retention
- **Keep Room `2.6.1`** (`room-runtime`, `room-ktx`, `room-compiler`, `room-testing`) as the pinned baseline. Upgrade to `2.7.1` **only** if `KSP 2.3.15` exhibits a concrete processor incompatibility with `room-compiler:2.6.1` during WP-01B.

---

## B. Candidate Matrix Comparison

| Dimension | Candidate 1: `AGP 8.9.1` | Candidate 2 (Revised): `AGP 8.13.2 + Kotlin 2.3.0` | Candidate 3: `AGP 9.1.0+` |
|---|---|---|---|
| **JDK** | `17` | `17` | `17` |
| **AGP** | `8.9.1` | `8.13.2` *(R8 `8.13.19` for Kotlin `2.3`)* | `9.1.0`+ |
| **Gradle Wrapper** | `8.11.1` | `8.13` | `9.1.0`+ |
| **Kotlin / Compose Plugin** | `2.0.21` | `2.3.0` | `2.3.0` |
| **KSP** | `2.0.21-1.0.28` | `2.3.15` | `2.3.15` |
| **Hilt** | `2.52` | `2.58` + `ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")` | `2.59.2` |
| **Room** | `2.6.1` | `2.6.1` *(keep unless KSP `2.3.15` fails)* | `2.7.1` |
| **`:core:appfunctions`** | `1.0.0-rc01` *(fails AAR check)* | **Excluded from V1-A build graph** *(source retained for V1-C)* | `1.0.0` *(included)* |
| **compileSdk / buildTools** | `36` *(unsupported by AGP 8.9)* | `36` (unified) / `36.0.0` | `37` |
| **minSdk / targetSdk** | `30` / `35` | `30` / `35` | `30` / `36+` |
| **NDK / CMake** | `27.0.12077973` / `3.22.1` | `27.0.12077973` / `3.22.1` | `27.0.12077973` / `3.22.1` |

---

## C. Recommendation & D. Proposed G-10 Decision

> **G-10 Status:** **`DEFERRED — PENDING INDEPENDENT REVIEW & USER APPROVAL`**
>
> **Proposed G-10 Matrix (Not Yet Approved):**
> - **JDK:** `17` (Eclipse Temurin)
> - **Gradle Wrapper:** `8.13`
> - **AGP:** `8.13.2`
> - **Kotlin (`kotlin-android`, `kotlin-compose`):** `2.3.0`
> - **KSP (`com.google.devtools.ksp`):** `2.3.15`
> - **Hilt (`hilt-android`, `hilt-compiler`):** `2.58` + explicit `ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")`
> - **Room:** `2.6.1` (keep unless concrete processor incompatibility justifies `2.7.1`)
> - **AppFunctions (`:core:appfunctions`):** Exclude from V1-A build graph (`settings.gradle.kts`, `:app`, `AndroidManifest.xml`), retaining source for V1-C (`G-09`)
> - **SDK:** Unified `compileSdk = 36`, `buildToolsVersion = "36.0.0"`, `minSdk = 30`, `targetSdk = 35`
> - **Native:** `ndkVersion = "27.0.12077973"`, CMake `3.22.1`, ABIs per `G-04`
> - **Bypasses:** Remove `android.suppressUnsupportedCompileSdk`, `*AarMetadata*` disabling, `-Xskip-metadata-version-check`, and non-fatal lint overrides.
