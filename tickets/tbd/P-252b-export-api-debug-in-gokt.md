# P-252b · `export`, `api-dump`, `api-check` and `debug` orchestrated by the native `gokt`

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12), split of P-252 |
| Depends on | P-252a |
| Route | major |
| Spec | docs/adr/0033-native-gokt-launcher.md, amendment "P-252" (accepted 2026-12-12: option A, request format, what moves); docs/research/2026-12-compiler-cost-and-bootstrap.md |

## Goal
The commands that call `Gokt.build` and then do more (export packaging, the API dump and check, the debugger start) run their orchestration in the native `gokt` over the P-252a request; the JVM only compiles.

## Scope
- in: `Export` packaging (staging dir, `.gokt-marks`, module files), `ApiDump` orchestration (`gokt-api` is Go already), `Debug` (Delve start, absolute `//line` paths via `linePaths` in the request); their flags and messages unchanged.
- out: plugin / `gokt-jvm` / tests switching to requests (P-252c).

## Acceptance criteria
- [ ] `gokt export`, `gokt api-dump`, `gokt api-check`, `gokt debug` give the same files and output as before (interop fixture byte-identical, `interopTest`, the export goldens, the debug tests)
- [ ] the JVM side has no copy of the moved orchestration once P-252c lands (note what remains until then)
- [ ] `launcherCheck`, `interopTest`, `goldenTest` (debug cases) green; docs updated where behaviour or messages change
- [ ] Definition of Done (CLAUDE.md) satisfied
