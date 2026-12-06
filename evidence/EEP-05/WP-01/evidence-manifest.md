# WP-01A Evidence Manifest (Second Revision)

**Date Checked:** 2026-12-06  
**Evidence Class:** `SOURCE-INSPECTED` / `CACHE-INSPECTED` / `OFFICIAL-DOCS-RESEARCHED` (No build, install, or test execution performed)

---

## 1. Repository, Cache & Evidence Branch Inspection Commands

| # | Complete Command Executed | Exit Code | Key Observed Output |
|---|---|---|---|
| 1 | `git -C /home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete status --short --branch && git -C ... rev-parse HEAD && git -C ... remote -v && git -C ... ls-remote --heads origin evidence/antigravity && ls -la .../buildSrc 2>&1 \|\| true` | `0` | Branch `feat/sprint6-digital-intelligence`, HEAD `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree; `buildSrc` absent |
| 2 | `gh api repos/roshithragh-byte/Dictator/commits/6b8cce993d84f86a6bd6e9973eea62b74b74e793 --jq '{sha: .sha, message: .commit.message, files: [.files[].filename]}'` | `0` | Confirmed `docs(evidence): clarify WP-00 JDK compatibility status` |
| 3 | `for m in audio data export overlay playback recording transform watcher; do echo "=== core:$m ==="; cat ".../core/$m/build.gradle.kts"; done` | `0` | All 8 modules declare `compileSdk = 35`, `minSdk = 30`, `jvmTarget = "17"` |
| 4 | `grep -rn "RequiresApi\|compileSdk\|appfunctions" FieldFlow_Sprint4_Complete/core/appfunctions/src/main/ FieldFlow_Sprint4_Complete/app/src/main/AndroidManifest.xml \| head -n 30` | `0` | Confirmed `FieldFlowAppFunctions.kt` uses `@RequiresApi(36)` and `androidx.appfunctions.*` |
| 5 | `grep -rn "appfunctions" FieldFlow_Sprint4_Complete/app/src/ FieldFlow_Sprint4_Complete/settings.gradle.kts` | `0` | Confirmed `:core:appfunctions` in `settings.gradle.kts` and `FieldFlowAppFunctionService` in `AndroidManifest.xml` |
| 6 | `find /home/machinerg/.gradle/caches -name "*appfunctions*1.0.0-rc01*" 2>/dev/null; ... unzip -p "$AAR" META-INF/com/android/build/gradle/aar-metadata.properties 2>&1` | `0` | Extracted `appfunctions-1.0.0-rc01.aar` metadata: `minCompileSdk=37`, `minAndroidGradlePluginVersion=9.1.0` |

---

## 2. Direct Official Documentation Sources Checked (2026-12-06)

| Component / Claim | Official Documentation URL | Verified Requirement / Fact |
|---|---|---|
| **AGP `8.13.2` & R8 `8.13.19`** | https://developer.android.com/build/releases/agp-8-13-0-release-notes | AGP `8.13.2` uses **R8 `8.13.19`** with built-in support for **Kotlin `2.3`**. |
| **AGP / Gradle / JDK / `compileSdk` Table** | https://developer.android.com/build/releases/about-agp | AGP `8.13`: Gradle `8.13`, JDK `17`, max `compileSdk 36.1`. AGP `8.9`: max `compileSdk 35`. AGP `9.0`: Gradle `9.1.0`. |
| **AGP `8.10+` NDK Default** | https://developer.android.com/build/releases/agp-8-10-0-release-notes | NDK `27.0.12077973` default pairing. |
| **Kotlin `2.3.0` Compatibility** | https://kotlinlang.org/docs/gradle-configure-project.html | Kotlin `2.3.0`: Gradle `7.6.3–9.0.0`, AGP `8.2.2–8.13.0` (minor line documented; `8.13.2` adds R8 `8.13.19`). |
| **KSP `2.3.15` (2026-12-03) & `2.3.0`** | https://github.com/google/ksp/releases | KSP `2.3.15` requires minimum Gradle `8.13`, KGP `2.2.10`, AGP `8.12.0`. |
| **Dagger `#5059` & Hilt `2.58`** | https://github.com/google/dagger/issues/5059<br>https://github.com/google/dagger/releases | Kotlin `2.3.0` metadata requires explicit `org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0` (`ksp(...)` / `resolutionStrategy`) with Hilt `2.58`. |
| **Room `2.6.1` vs `2.7.1`** | https://developer.android.com/jetpack/androidx/releases/room | Retain `2.6.1` unless concrete `KSP 2.3.15` processor incompatibility justifies `2.7.1`. |
| **AppFunctions `1.0.0-rc01`** | https://developer.android.com/jetpack/androidx/releases/appfunctions<br>https://developer.android.com/ai/appfunctions/add-appfunctions | Cached AAR metadata confirms `minCompileSdk=37`, `minAndroidGradlePluginVersion=9.1.0`. |
