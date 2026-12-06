# WP-01A Evidence Manifest (Revised)

**Date Checked:** 2026-12-06  
**Evidence Class:** `SOURCE-INSPECTED` / `OFFICIAL-DOCS-RESEARCHED` (No build, install, or test execution performed)

---

## 1. Repository & Evidence Branch Inspection Commands

| # | Complete Command Executed | Exit Code | Key Observed Output |
|---|---|---|---|
| 1 | `git -C /home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete status --short --branch && git -C ... rev-parse HEAD && git -C ... remote -v && git -C ... ls-remote --heads origin evidence/antigravity && ls -la .../buildSrc 2>&1 \|\| true` | `0` | Branch `feat/sprint6-digital-intelligence`, HEAD `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree; `buildSrc` absent |
| 2 | `gh api repos/roshithragh-byte/Dictator/commits/6b8cce993d84f86a6bd6e9973eea62b74b74e793 --jq '{sha: .sha, message: .commit.message, files: [.files[].filename]}'` | `0` | Confirmed `docs(evidence): clarify WP-00 JDK compatibility status` |
| 3 | `for m in audio data export overlay playback recording transform watcher; do echo "=== core:$m ==="; cat ".../core/$m/build.gradle.kts"; done` | `0` | All 8 modules declare `compileSdk = 35`, `minSdk = 30`, `jvmTarget = "17"` |
| 4 | `grep -rn "RequiresApi\|compileSdk\|appfunctions" FieldFlow_Sprint4_Complete/core/appfunctions/src/main/ FieldFlow_Sprint4_Complete/app/src/main/AndroidManifest.xml \| head -n 30` | `0` | Confirmed `FieldFlowAppFunctions.kt` uses `@RequiresApi(36)` and `androidx.appfunctions.*` |
| 5 | `grep -rn "appfunctions" FieldFlow_Sprint4_Complete/app/src/ FieldFlow_Sprint4_Complete/settings.gradle.kts` | `0` | Confirmed `:core:appfunctions` included in `settings.gradle.kts` and `FieldFlowAppFunctionService` registered in `AndroidManifest.xml` |

---

## 2. Direct Official Documentation Sources Checked (2026-12-06)

| Component / Claim | Official Documentation URL | Verified Requirement / Fact |
|---|---|---|
| **AGP 8.9 vs 8.13 vs 9.0** | https://developer.android.com/build/releases/about-agp | AGP `8.9`: Gradle `8.11.1`, JDK `17`, max `compileSdk 35`. AGP `8.13`: Gradle `8.13`, JDK `17`, max `compileSdk 36.1`. AGP `9.0`: Gradle `9.1.0`, JDK `17`, breaking DSL removals. |
| **AGP 8.10 / 8.11 NDK Default** | https://developer.android.com/build/releases/agp-8-10-0-release-notes<br>https://developer.android.com/build/releases/agp-8-11-0-release-notes | NDK `27.0.12077973` is the default NDK baseline for AGP `8.10+` / `8.13`. |
| **Kotlin Gradle Plugin Compatibility** | https://kotlinlang.org/docs/gradle-configure-project.html | Kotlin `2.0.21`: Gradle `6.8.3–8.8`, AGP `7.1.3–8.5`. Kotlin `2.2.20–2.2.21`: Gradle `7.6.3–8.14`, AGP `7.3.1–8.11.1`. **Kotlin `2.3.0`**: Gradle `7.6.3–9.0.0`, AGP **`8.2.2–8.13.0`**. |
| **KSP `2.3.0` Standalone & KSP2** | https://github.com/google/ksp/releases | KSP `2.3.0` decouples versioning from Kotlin compiler tags, supports Kotlin `2.3.0`, and deprecates KSP1 in favor of KSP2. |
| **Dagger / Hilt `2.58` & Kotlin `2.3.0`** | https://github.com/google/dagger/releases | Hilt `2.57` unshaded `kotlin-metadata-jvm`; **Hilt `2.58`** supports Kotlin `2.3.0` metadata and Gradle `9.0` while remaining pre-AGP-9.0 (`2.59+` targets AGP `9.0`). |
| **AndroidX Room `2.6.1` vs `2.7.1`** | https://developer.android.com/jetpack/androidx/releases/room | Room `2.6.1` pre-dates KSP2/KMP; Room `2.7.0`/`2.7.1` aligns with KSP2 (`room.generateKotlin = true` default) and supports `minSdk 30`. |
| **AndroidX AppFunctions `1.0.0-rc01`** | https://developer.android.com/jetpack/androidx/releases/appfunctions<br>https://developer.android.com/ai/appfunctions/add-appfunctions | `1.0.0-rc01` (2026-11-04) & current guide target `compileSdk 37+`, `targetSdk 36+`, `AGP 9.1.0+`. Retaining `:core:appfunctions` at `compileSdk 36` + `AGP 8.13.0` must be verified in WP-01B. |
