# WP-01B Implementation Plan (Gated on G-10 Approval)

**Status:** **GATED — DO NOT START** until `G-10` is explicitly approved and WP-01B execution is authorized.

---

## 1. Ordered Implementation Sequence

1. **Branch Setup:** Create a dedicated WP-01 implementation branch from `feat/sprint6-digital-intelligence` (`c95df2f1707a5add29fa59091df60a04ae01d6af`). Do not commit to `main`.
2. **JDK Provisioning:** Install/configure **Eclipse Temurin JDK 17** locally and set `JAVA_HOME`.
3. **Gradle Wrapper & Version Catalog Alignment (per approved `G-10`):**
   - `gradle/wrapper/gradle-wrapper.properties`: Gradle `8.13`
   - `gradle/libs.versions.toml`: AGP `8.13.2`, Kotlin `2.3.0`, KSP `2.3.15`, Hilt `2.58`, Room `2.6.1`
   - `:app/build.gradle.kts`: Add `ksp("org.jetbrains.kotlin:kotlin-metadata-jvm:2.3.0")` (per Dagger `#5059`)
   - Unify `compileSdk = 36` and `buildToolsVersion = "36.0.0"` across `:app` and active `core:*` modules; preserve `minSdk = 30`, `targetSdk = 35`, `applicationId = "com.fieldflow"`.
4. **V1-A AppFunctions Build-Graph Exclusion (Preserving `G-09` & Source):**
   - Exclude `:core:appfunctions` from `settings.gradle.kts`, remove `implementation(project(":core:appfunctions"))` from `app/build.gradle.kts`, and remove/guard `FieldFlowAppFunctionService` in `app/src/main/AndroidManifest.xml` (retaining `core/appfunctions/` source and `field_flow_app_functions.xml` for V1-C).
   - V1-C reactivation requires a fresh compatibility assessment of stable AppFunctions (`1.0.0` or later).
5. **NDK / CMake Pinning:** Pin `ndkVersion = "27.0.12077973"` and `cmake { version = "3.22.1" }` in `:core:stt/build.gradle.kts`, aligning `abiFilters` with `G-04`.
6. **Remove Compatibility Bypasses:** Remove `android.suppressUnsupportedCompileSdk=36,37`, `*AarMetadata*` disabling, `-Xskip-metadata-version-check`, and non-fatal lint overrides.
7. **Compiler, Annotation Processor & Dependency Validation:**
   - Explicitly validate `Kotlin 2.3.0` + `AGP 8.13.2` integration, `Hilt 2.58` + `kotlin-metadata-jvm:2.3.0` KSP processing, `Room 2.6.1` + `KSP 2.3.15` schema generation, and AAR metadata checks (`checkDebugAarMetadata`).
8. **Documentation Reconciliation:** Update `README.md` and `docs/engineering/build-release.md`.
9. **GitHub Actions CI Workflow (`.github/workflows/android-ci.yml`):**
   - **Runner:** `ubuntu-24.04` | **Permissions:** `contents: read`
   - **Immutable SHA Pinning Policy:** Pin every action to an immutable 40-character commit SHA (`@<40-char-sha> # vX`), resolved and verified when the workflow file is created: `actions/checkout`, `actions/setup-java` (`temurin` `17`), `android-actions/setup-android` (`platforms;android-36`, `build-tools;36.0.0`, `platform-tools`, `ndk;27.0.12077973`, `cmake;3.22.1`), `gradle/actions/setup-gradle`, `actions/upload-artifact` (`retention-days: 14`).
   - **Commands & Evidence:** `./gradlew --version`, `./gradlew projects`, `./gradlew assembleDebug`, `./gradlew test`, `./gradlew lint`, plus `sha256sum` of `app-debug.apk` and retention of APK, checksum, test results, and lint reports.
10. **Evidence Stage Separation:** Strictly separate `source inspection`, `build validation`, `emulator testing` (deferred/NOT RUN in WP-01B), and `physical-device testing` (deferred/NOT RUN in WP-01B).
