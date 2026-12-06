# WP-01B Implementation Plan (Gated on G-10 Approval)

**Status:** **GATED — DO NOT START** until the user explicitly approves `G-10` and authorizes WP-01B execution.

---

## 1. Ordered Implementation Sequence

1. **Branch Setup:** Create a dedicated WP-01 implementation branch from `feat/sprint6-digital-intelligence` (`c95df2f1707a5add29fa59091df60a04ae01d6af`). Do not commit to `main`.
2. **JDK Provisioning:** Install/configure **Eclipse Temurin JDK 17** locally and set `JAVA_HOME`.
3. **Gradle Wrapper & Version Catalog Alignment (per approved `G-10`):**
   - `gradle/wrapper/gradle-wrapper.properties`: Gradle `8.13`
   - `gradle/libs.versions.toml`: AGP `8.13.2`, Kotlin `2.3.0`, KSP `2.3.15`, Hilt `2.58`, Room `2.6.1` (keep unless concrete `KSP 2.3.15` incompatibility justifies `2.7.1`)
   - `:app/build.gradle.kts`: Add `ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")` (per Dagger `#5059`)
   - Unify `compileSdk = 36` and `buildToolsVersion = "36.0.0"` across `:app` and active `core:*` modules; preserve `minSdk = 30`, `targetSdk = 35`, `applicationId = "com.fieldflow"`.
4. **V1-A AppFunctions Build-Graph Exclusion (Preserving `G-09` & Source):**
   - Remove `include(":core:appfunctions")` from `settings.gradle.kts`, remove `implementation(project(":core:appfunctions"))` from `app/build.gradle.kts`, and remove/guard `FieldFlowAppFunctionService` in `app/src/main/AndroidManifest.xml` (retaining `core/appfunctions/` source and XML for V1-C reactivation).
5. **NDK / CMake Pinning:** Pin `ndkVersion = "27.0.12077973"` and `cmake { version = "3.22.1" }` in `:core:stt/build.gradle.kts`, aligning `abiFilters` with `G-04`.
6. **Remove Compatibility Bypasses:** Remove `android.suppressUnsupportedCompileSdk=36,37` from `gradle.properties`, and remove `*AarMetadata*` disabling, `-Xskip-metadata-version-check`, and `lint { abortOnError = false; checkReleaseBuilds = false }` from root `build.gradle.kts`.
7. **Documentation Reconciliation:** Update `README.md` and `docs/engineering/build-release.md`.
8. **GitHub Actions CI Workflow (`.github/workflows/android-ci.yml`):**
   - **Runner:** `ubuntu-24.04`
   - **Permissions:** `contents: read`
   - **Action Pinning Policy:** Use **immutable 40-character commit SHA pins** (e.g., `actions/checkout@<40-char-sha> # v4`) rather than mutable major-version tags (`@v4`); resolve and verify exact SHAs at WP-01B workflow creation time for:
     - `actions/checkout` (`v4`)
     - `actions/setup-java` (`v4`, `distribution: temurin`, `java-version: '17'`)
     - `android-actions/setup-android` (`v3`, `packages: platforms;android-36 build-tools;36.0.0 platform-tools ndk;27.0.12077973 cmake;3.22.1`)
     - `gradle/actions/setup-gradle` (`v4`, Gradle caching enabled)
     - `actions/upload-artifact` (`v4`, `retention-days: 14`)
   - **Jobs / Commands:** `./gradlew --version`, `./gradlew projects`, `./gradlew assembleDebug`, `./gradlew test`, `./gradlew lint`.
   - **Artifact & Checksum Evidence:** Compute `sha256sum app/build/outputs/apk/debug/app-debug.apk > app-debug.apk.sha256` and upload APK, SHA-256 checksum, test reports, and lint reports.
9. **Clean Local & CI Validation:** Verify clean build, unit tests, lint, and record exact exit codes and APK SHA-256.
