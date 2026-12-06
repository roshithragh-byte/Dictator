# WP-01B Implementation Plan (Gated on G-10 Approval)

**Status:** **GATED — DO NOT START** until the user explicitly approves `G-10` and authorizes WP-01B execution.

---

## 1. Ordered Implementation Sequence

1. **Branch Setup:** Create a dedicated WP-01 implementation branch from `feat/sprint6-digital-intelligence` (`c95df2f1707a5add29fa59091df60a04ae01d6af`). Do not commit to `main`.
2. **JDK Provisioning:** Install/configure **Eclipse Temurin JDK 17** locally and set `JAVA_HOME` (replacing reliance on Studio JBR `25.0.4.1`).
3. **Gradle Wrapper & Version Catalog Alignment (per approved `G-10`):**
   - `gradle/wrapper/gradle-wrapper.properties`: Gradle `8.13`
   - `gradle/libs.versions.toml`: AGP `8.13.0`, Kotlin `2.3.0`, KSP `2.3.0`, Hilt `2.58`, Room `2.6.1` (upgrade to `2.7.1` only if KSP `2.3.0` fails on `2.6.1`), AppFunctions `1.0.0-rc01`
   - Unify `compileSdk = 36` and `buildToolsVersion = "36.0.0"` across `:app` and all `core:*` modules; preserve `minSdk = 30`, `targetSdk = 35`, `applicationId = "com.fieldflow"`, and `:core:appfunctions` in the build graph (V1-C runtime deferred per `G-09`).
4. **NDK / CMake Pinning:** Pin `ndkVersion = "27.0.12077973"` and `cmake { version = "3.22.1" }` in `:core:stt/build.gradle.kts`, aligning `abiFilters` with `G-04`.
5. **Remove Compatibility Bypasses:** Remove `android.suppressUnsupportedCompileSdk=36,37` from `gradle.properties`, and remove `*AarMetadata*` disabling, `-Xskip-metadata-version-check`, and `lint { abortOnError = false; checkReleaseBuilds = false }` from root `build.gradle.kts`.
6. **Documentation Reconciliation:** Update `README.md` and `docs/engineering/build-release.md` to match the verified toolchain.
7. **GitHub Actions CI Workflow (`.github/workflows/android-ci.yml`):**
   - **Runner:** `ubuntu-24.04`
   - **Permissions:** `contents: read`
   - **Pinned Actions:**
     - `actions/checkout@v4`
     - `actions/setup-java@v4` (`distribution: temurin`, `java-version: '17'`)
     - `android-actions/setup-android@v3` with `packages: platforms;android-36 build-tools;36.0.0 platform-tools ndk;27.0.12077973 cmake;3.22.1`
     - `gradle/actions/setup-gradle@v4` (Gradle caching enabled)
     - `actions/upload-artifact@v4` (`retention-days: 14`)
   - **Jobs / Commands:**
     1. `./gradlew --version` & `./gradlew projects`
     2. `./gradlew assembleDebug`
     3. `./gradlew test`
     4. `./gradlew lint`
   - **Artifact & Checksum Evidence:** Compute `sha256sum app/build/outputs/apk/debug/app-debug.apk > app-debug.apk.sha256` and upload APK, SHA-256 file, test reports (`**/build/test-results/**`), and lint reports (`**/build/reports/lint-results*`).
8. **Clean Local & CI Validation:** Verify clean build, unit tests, lint, and record exact exit codes and APK SHA-256.
