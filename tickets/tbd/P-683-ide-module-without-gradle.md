# P-683 · IntelliJ plugin: a module for a gokotlin project without Gradle

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | P-682 |
| Route | major |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
Opening a project that contains a gokotlin directory without a Gradle build gives highlighting, completion, navigation and errors in its `.kt` files.

## Scope
- in: detection (also hidden directories such as `.genki/`; excluded and ignored directories skipped by the plugin itself), the prompt "Set up gokotlin in <dir>?" in a trusted project only, the answer stored outside the project, the work directory in the IDE's system directory, `gokt bind --out`, the module of the spike (`WorkspaceModuleFixture.kt` moves into the plugin) with test and fixture directories, added at every open, removed when a Gradle import covers the directory or the directory is gone
- out: refresh after a change (P-684), icons and docs (P-685)

## Acceptance criteria
- [ ] The first, second, third and fifth criterion of P-465 (headless tests)
- [ ] No Gradle process is started; no file in the project, `.idea/` or `*.iml` changes
- [ ] Definition of Done (CLAUDE.md) satisfied
