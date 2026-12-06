# Dictator — Engineering Evidence Channel (`evidence/antigravity`)

## Purpose
This orphan branch (`evidence/antigravity`) in `roshithragh-byte/Dictator` is the exclusive Markdown-only documentation and engineering-evidence sharing channel between Antigravity and ChatGPT.

## Relationship to Application Branches
- This branch is **intentionally independent** of `main`, `feat/sprint6-digital-intelligence`, and all Android application development branches.
- It has an independent root commit and shares **no Git commit history** with application code.
- It must never be merged into application branches, and application code, Gradle files, native code, model binaries, secrets, or user-private data must never be committed here.

## Directory Convention
Artifacts are organized by EEP stage, work package, and document:

```text
evidence/
└── <EEP-STAGE>/
    └── <WORK-PACKAGE>/
        ├── execution-report.md
        ├── decision-register.md
        ├── evidence-manifest.md
        └── <next-wp>-handoff.md
```

## Permitted File Types
- **Markdown (`.md`) files only.**

## Governance & Review Policy
- ChatGPT reviews committed artifacts on this branch before subsequent execution gates proceed.
- Publishing an artifact to `evidence/antigravity` **does not** constitute user approval of its contents or authorization for the next work package.
- Explicit `NOT RUN`, `BLOCKED`, `PARTIAL`, and unresolved statuses must be preserved verbatim.
