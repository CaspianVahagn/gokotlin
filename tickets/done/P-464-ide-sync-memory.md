# P-464 · IntelliJ plugin: one Gradle run at a time, limited by memory

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling) |
| Depends on | P-101, P-436 |
| Route | sentinel (small, cause already analysed) |
| Spec | docs/ide.md "goktSync after a sync" |

## Goal
Opening or syncing a build with many gokotlin projects must not fill the machine's memory.

## Cause
Owner report 2026-12-24: 16 to 20 GB, dozens of Java processes. IDE and Gradle logs: 44 daemons (`-Xmx3g`) started in one minute.
1. `finish` called `refreshProject` for every gokotlin project directory at once; Gradle starts a daemon for each request while the others are busy.
2. "Fresh clone" meant `build/gokt/stdlib` is missing. The repository's modules set `stdlibDir` and never have it, so every sync re-imported.
3. `goktSync` ran once per project, 46 builds in a row; a branch switch that changes many `go.mod` did the same, and could overlap with its re-imports.

## Acceptance criteria
- [x] One `goktSync` run and at most one re-import per Gradle build, never two at a time
- [x] A re-import only when the run made a source root or changed `dependencies.txt`
- [x] `--max-workers` by available memory; below 3 GB nothing starts and the IDE says so
- [ ] Owner: checked in the IDE with the new plugin

## Completion note
- Date: 2026-12-24
- Summary: `GoktSyncRunner` (one chain per IDE project), `GoktSyncMemory` (new), `GoktAutoSync` (one queue with all changed directories), `GoktSyncPlan.runDirs`.
- Deviations: none.
- Findings: none.
- Verification: plugin `test buildPlugin` green (27 sync tests); `./gradlew goktSync --max-workers=2` over all 46 projects, up to date: 8 s, under 1 GB. The listeners and the run itself are not exercised in a headless IDE.
