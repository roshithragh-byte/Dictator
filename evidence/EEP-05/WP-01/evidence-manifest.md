# WP-01A Evidence Manifest (Final Corrections)

**Date Checked:** 2026-12-06  
**Evidence Class:** `SOURCE-INSPECTED` / `CACHE-INSPECTED` / `OFFICIAL-DOCS-RESEARCHED` (No builds, tests, lint, or artifact downloads performed)

---

## 1. Repository & Cache Inspection Commands (Complete, Unabbreviated)

| # | Complete Command Executed | Exit Code | Key Observed Output |
|---|---|---|---|
| 1 | `APP_REPO="/home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete"; git -C "$APP_REPO" status --short --branch && git -C "$APP_REPO" rev-parse HEAD && git -C "$APP_REPO" remote -v` | `0` | Branch `feat/sprint6-digital-intelligence`, HEAD `c95df2f1707a5add29fa59091df60a04ae01d6af`, clean working tree, remote `https://github.com/roshithragh-byte/Dictator.git` |
| 2 | `for m in audio data export overlay playback recording transform watcher; do echo "=== core:$m ==="; cat "/home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete/core/$m/build.gradle.kts"; done` | `0` | All 8 modules declare `compileSdk = 35`, `minSdk = 30`, `JavaVersion.VERSION_17`, `jvmTarget = "17"` |
| 3 | `grep -rn "RequiresApi\|compileSdk\|appfunctions" /home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete/core/appfunctions/src/main/ /home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete/app/src/main/AndroidManifest.xml` | `0` | `FieldFlowAppFunctions.kt` uses `@RequiresApi(36)` and `androidx.appfunctions.*`; `AndroidManifest.xml` registers `FieldFlowAppFunctionService` |
| 4 | `grep -rn "appfunctions" /home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete/app/src/ /home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete/settings.gradle.kts` | `0` | `settings.gradle.kts` includes `:core:appfunctions`; `field_flow_app_functions.xml` declares AppFunctions metadata |
| 5 | `AAR="/home/machinerg/.gradle/caches/modules-2/files-2.1/androidx.appfunctions/appfunctions/1.0.0-rc01/f05cc185e53506ec7f3a23e152b42343757a7d71/appfunctions-1.0.0-rc01.aar"; COMP="/home/machinerg/.gradle/caches/modules-2/files-2.1/androidx.appfunctions/appfunctions-compiler/1.0.0-rc01/b40ec0e872cc2a8082b51150e8336378dfd123ac/appfunctions-compiler-1.0.0-rc01.jar"; sha256sum "$AAR" "$COMP"; unzip -p "$AAR" META-INF/com/android/build/gradle/aar-metadata.properties` | `0` | Extracted SHA-256 checksums and `aar-metadata.properties` (`minCompileSdk=37`, `minAndroidGradlePluginVersion=9.1.0`) |
| 6 | `head -n 30 /home/machinerg/.gradle/caches/modules-2/files-2.1/androidx.appfunctions/appfunctions/1.0.0-rc01/36f17ceea7d6cf3316fb57ad998387add3080743/appfunctions-1.0.0-rc01.pom` | `0` | Confirmed Maven `groupId=androidx.appfunctions`, `artifactId=appfunctions`, `version=1.0.0-rc01`, `packaging=aar` |

---

## 2. Cached Artifact Provenance

| Artifact | Exact Maven Coordinates | Filename | Source / Repository | Status | SHA-256 Checksum | Extracted Metadata |
|---|---|---|---|---|---|---|
| **AppFunctions Runtime** | `androidx.appfunctions:appfunctions:1.0.0-rc01` | `appfunctions-1.0.0-rc01.aar` | Google Maven (`google()`) | **RC01** *(not stable `1.0.0`)* | `8fc96d4d693e3a9a38f2184202f9578c89d3de51cb6a79a8aa2a793b946ce36a` | `minCompileSdk=37`, `minAndroidGradlePluginVersion=9.1.0` |
| **AppFunctions Compiler** | `androidx.appfunctions:appfunctions-compiler:1.0.0-rc01` | `appfunctions-compiler-1.0.0-rc01.jar` | Google Maven (`google()`) | **RC01** *(not stable `1.0.0`)* | `80567b085a3201ca3dd02a865123a7f182a3d03f47d18e32972ccfa600803237` | No `aar-metadata.properties` (JVM annotation processor JAR) |
| **AppFunctions Stable** | `androidx.appfunctions:appfunctions:1.0.0` | `UNAVAILABLE` *(not cached locally)* | Google Maven (`google()`) | **Stable** *(released 2026-11-18)* | `UNAVAILABLE` *(no downloads authorized in WP-01A)* | Requires fresh metadata inspection before V1-C reactivation |

---

## 3. Direct Authoritative Documentation Sources (Checked 2026-12-06)

| Category | Official URL | Documented Fact / Requirement |
|---|---|---|
| **AGP Compatibility** | https://developer.android.com/build/releases/about-agp | AGP `8.13`: Gradle `8.13`, JDK `17`, max `compileSdk 36.1`. AGP `8.9`: max `compileSdk 35`. AGP `9.0`: Gradle `9.1.0`. |
| **AGP `8.13.2` / R8** | https://developer.android.com/build/releases/agp-8-13-0-release-notes | AGP `8.13.2` uses **R8 `8.13.19`** with built-in support for **Kotlin `2.3`**. |
| **AGP NDK Baseline** | https://developer.android.com/build/releases/agp-8-10-0-release-notes | NDK `27.0.12077973` default pairing for AGP `8.10+`/`8.13`. |
| **KGP Compatibility** | https://kotlinlang.org/docs/gradle-configure-project.html | Kotlin `2.3.0`: Gradle `7.6.3–9.0.0`, AGP `8.2.2–8.13.0`. AGP `8.13.2` is not separately specified; exact KGP integration compatibility remains unverified pending build validation. |
| **KSP `2.3.15` Minimums (README)** | https://github.com/google/ksp/blob/2.3.15/README.md | KSP `2.3.15` README (*Compatibility and Minimum Requirements*): Gradle `8.13`, Kotlin Gradle Plugin (KGP) `2.2.10`, Android Gradle Plugin (AGP), Android projects `8.12.0`. Minimums do not prove every higher-version combination is validated. |
| **KSP `2.3.15` Release Tag** | https://github.com/google/ksp/releases/tag/2.3.15 | KSP `2.3.15` release-history entry (released 2026-12-03). |
| **KSP Release History** | https://github.com/google/ksp/releases | Standalone `2.x.y` versioning introduced in `2.3.0`; KSP1 deprecated in favor of KSP2. |
| **Dagger `#5059` / Hilt `2.58`** | https://github.com/google/dagger/issues/5059<br>https://github.com/google/dagger/releases | Kotlin `2.3.0` metadata requires explicit `org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0` with Hilt `2.58`. |
| **Room Releases** | https://developer.android.com/jetpack/androidx/releases/room | Retain `2.6.1` unless concrete `KSP 2.3.15` processor incompatibility justifies `2.7.1`. |
| **AppFunctions Releases** | https://developer.android.com/jetpack/androidx/releases/appfunctions<br>https://developer.android.com/ai/appfunctions/add-appfunctions | `1.0.0-rc01` released 2026-11-04; `1.0.0` stable released 2026-11-18; guide targets `compileSdk 37+`, `targetSdk 36+`, `AGP 9.1.0+`. |
