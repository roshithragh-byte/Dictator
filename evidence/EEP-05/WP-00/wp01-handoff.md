# WP-01 Handoff — Reproducible Build & CI Baseline (Proposed)

**Status:** **GATED — DO NOT START** until the user reviews WP-00 outputs, approves `G-10` (and any blocking WP-00 gates), and explicitly authorizes starting WP-01.

---

## 1. Starting Baseline

- **Repository:** `/home/machinerg/SourceCode/Dictator-v2/FieldFlow_Sprint4_Complete`
- **Base Branch & SHA:** `feat/sprint6-digital-intelligence` at `c95df2f1707a5add29fa59091df60a04ae01d6af`
- **Branch Policy:** Create a dedicated implementation branch from `c95df2f1707a5add29fa59091df60a04ae01d6af` (do not commit directly to `main`).

---

## 2. Preconditions Before WP-01 Execution

1. **User approves `G-10` toolchain matrix:**
   - Recommended: **JDK 17 (or 21)** + **AGP 8.9.1 + Gradle 8.11.1 + compileSdk 36** (or **AGP 8.13.0 + Gradle 8.13 + compileSdk 36.1** if 36.1 APIs are required).
2. **JDK installation/configuration:** Install or configure JDK 17/21 and set `JAVA_HOME` (currently `java` is missing from `PATH` and Android Studio JBR is JDK 25.0.4.1).
3. **NDK/CMake pinning:** Pin NDK `27.0.12077973` (or chosen version) and CMake `3.22.1` explicitly in Gradle.

---

## 3. WP-01 Scope & Allowed Paths

- **Objective:** Produce a clean, reproducible Gradle build and GitHub Actions CI baseline without compatibility bypasses.
- **Allowed Paths:**
  - `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `gradle.properties`, `build.gradle.kts`, `settings.gradle.kts`
  - Module `build.gradle.kts` files (only for SDK/NDK/CMake/toolchain alignment)
  - `.github/workflows/` (new CI workflow)
  - `docs/engineering/build-release.md` & `README.md` (reconcile stale `compileSdk 35` / `android-36.1/android.jar` notes)
- **Prohibited in WP-01:**
  - Application behavior changes, Room schema changes, STT/Whisper C++ implementation changes, or privacy/storage logic changes.

---

## 4. Planned Validation Commands & Exit Criteria

```bash
./gradlew --version
./gradlew projects
./gradlew tasks --all
./gradlew assembleDebug
./gradlew test
./gradlew lint
```

**Exit Criteria:**
- Clean `./gradlew assembleDebug`, `./gradlew test`, and `./gradlew lint` with `android.suppressUnsupportedCompileSdk`, `*AarMetadata*` suppression, `-Xskip-metadata-version-check`, and non-fatal lint overrides removed (or any remaining warning explicitly justified).
- Reproducible debug APK + SHA-256 checksum recorded.
- GitHub Actions CI workflow added and verified.
