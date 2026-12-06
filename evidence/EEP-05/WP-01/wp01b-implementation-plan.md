# WP-01B Implementation Plan (Gated on G-10 Approval)

**Status:** **GATED — DO NOT START** until the user explicitly approves `G-10` and authorizes WP-01B execution.

---

## Ordered Implementation Sequence

1. **Branch Setup:**
   - Create a dedicated WP-01 implementation branch from `feat/sprint6-digital-intelligence` (`c95df2f1707a5add29fa59091df60a04ae01d6af`). Do not commit to `main`.
2. **JDK Provisioning & Configuration:**
   - Install/configure **JDK 17** locally and set `JAVA_HOME` (avoiding Studio JBR `25.0.4.1`).
3. **Gradle Wrapper & Version Catalog Alignment (per approved `G-10`):**
   - Update `gradle/wrapper/gradle-wrapper.properties` to Gradle `8.13`.
   - Update `gradle/libs.versions.toml` to AGP `8.13.2`, Kotlin `2.2.21`, KSP `2.2.21-2.0.4` (or `2.3.0`), Hilt `2.57+`, and Room `2.7.0+` (if needed for KSP/Kotlin 2.2).
   - Unify `compileSdk = 36` across `:app` and all `core:*` modules while preserving `minSdk = 30`, `targetSdk = 35`, and `applicationId = "com.fieldflow"`.
4. **NDK / CMake Pinning:**
   - Pin `ndkVersion = "27.0.12077973"` and CMake `version = "3.22.1"` in `:core:stt/build.gradle.kts` (and align `abiFilters` with `G-04`).
5. **Remove Compatibility Bypasses:**
   - Remove `android.suppressUnsupportedCompileSdk=36,37` from `gradle.properties`.
   - Remove `*AarMetadata*` task disabling, `-Xskip-metadata-version-check`, and `lint { abortOnError = false; checkReleaseBuilds = false }` from root `build.gradle.kts`.
   - Fix any surfaced lint/metadata/Room/KSP issues cleanly rather than re-suppressing checks.
6. **Documentation Reconciliation:**
   - Update `README.md` and `docs/engineering/build-release.md` to match the verified toolchain (removing stale `compileSdk 35` and `android-36.1/android.jar` references).
7. **GitHub Actions CI Workflow:**
   - Add `.github/workflows/android-ci.yml` with pinned JDK 17, Gradle cache, `./gradlew assembleDebug`, `./gradlew test`, `./gradlew lint`, and artifact upload.
8. **Clean Build, Test & APK Evidence:**
   - Run `./gradlew --version`, `./gradlew projects`, `./gradlew assembleDebug`, `./gradlew test`, and `./gradlew lint` on a clean environment.
   - Record exact exit codes, test/lint reports, and debug APK SHA-256 checksum.
