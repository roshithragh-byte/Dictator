# WP-01A Evidence Manifest

**Date Checked:** 2026-12-06  
**Evidence Class:** `SOURCE-INSPECTED` / `OFFICIAL-DOCS-RESEARCHED` (No build, install, or test execution performed)

---

## 1. Repository & Evidence Branch Inspection Commands

| # | Complete Command Executed | Exit Code | Key Observed Output |
|---|---|---|---|
| 1 | `git -C /home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete status --short --branch && git -C ... rev-parse HEAD && git -C ... remote -v && git -C ... ls-remote --heads origin evidence/antigravity && ls -la .../buildSrc 2>&1 \|\| true` | `0` | Branch `feat/sprint6-digital-intelligence`, HEAD `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree; `evidence/antigravity` at `6b8cce993d84f86a6bd6e9973eea62b74b74e793`; `buildSrc` absent |
| 2 | `gh api repos/roshithragh-byte/Dictator/commits/6b8cce993d84f86a6bd6e9973eea62b74b74e793 --jq '{sha: .sha, message: .commit.message, files: [.files[].filename]}'` | `0` | Confirmed latest commit on `evidence/antigravity`: `docs(evidence): clarify WP-00 JDK compatibility status` |
| 3 | `for m in audio data export overlay playback recording transform watcher; do echo "=== core:$m ==="; cat ".../core/$m/build.gradle.kts"; done` | `0` | All 8 modules declare `compileSdk = 35`, `minSdk = 30`, `JavaVersion.VERSION_17`, `jvmTarget = "17"`; `:core:data` uses KSP for Room |
| 4 | `grep -rn "RequiresApi\|compileSdk\|appfunctions" FieldFlow_Sprint4_Complete/core/appfunctions/src/main/ FieldFlow_Sprint4_Complete/app/src/main/AndroidManifest.xml \| head -n 30` | `0` | Confirmed `FieldFlowAppFunctions.kt` uses `@RequiresApi(36)` and `androidx.appfunctions.*` |

---

## 2. Official Documentation Sources Checked (2026-12-06)

- **Android Gradle Plugin & Gradle Compatibility / Release Notes:**
  - https://developer.android.com/build/releases/about-agp — AGP 8.9 (`Gradle 8.11.1`, `JDK 17`, max `compileSdk 35`); AGP 8.13 (`Gradle 8.13`, `JDK 17`, max `compileSdk 36.1`); AGP 9.0 (`Gradle 9.1.0`, `JDK 17`, breaking DSL/variant API changes).
  - https://developer.android.com/build/releases/agp-8-10-0-release-notes & `agp-8-11-0-release-notes` — NDK `27.0.12077973` default pairing.
- **Kotlin Gradle Plugin & AGP Compatibility:**
  - https://kotlinlang.org/docs/gradle-configure-project.html — Kotlin `2.0.20–2.0.21` (Gradle `6.8.3–8.8`, AGP `7.1.3–8.5`); Kotlin `2.2.20–2.2.21` (Gradle `7.6.3–8.14`, AGP `7.3.1–8.11.1`+); older Kotlin `2.0.x` with AGP `8.12–8.13` risks `NoSuchMethodError` in `BuildToolsApiClasspathEntrySnapshotTransform`.
- **KSP (Kotlin Symbol Processing):**
  - https://github.com/google/ksp/releases — Composite versions (`2.0.21-1.0.28`, `2.2.21-2.0.4`) vs standalone KSP `2.3.0` (compatible with Kotlin `2.2.*+`, KSP1 deprecated).
- **Dagger Hilt & Room Compatibility:**
  - Hilt `2.52` fails on Kotlin `2.1+` metadata (`kotlinx-metadata-jvm`); Hilt `2.55+` required for Kotlin `2.1`, **Hilt `2.57+` required for Kotlin `2.2`**.
  - Room `2.6.1` (Android-only) vs `2.7.0+` (KMP/KSP2 alignment).
- **AndroidX AppFunctions:**
  - https://developer.android.com/ai/appfunctions/add-appfunctions & https://developer.android.com/jetpack/androidx/releases/appfunctions — Latest guide targets `compileSdk 37+`, `targetSdk 36+`, `AGP 9.1.0+` (relevant to V1-C, deferred per `G-09`).
