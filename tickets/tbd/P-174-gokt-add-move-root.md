# P-174 · `gokt add --move-root`: turn a single project into a workspace

| Field | Value |
|---|---|
| Stage / WP | tooling (CLI, native launcher), deferred from P-170 (Q515) |
| Depends on | P-170 |
| Route | major |
| Spec | `docs/dialect.md` `gokt add`; P-170 |

## Goal
`gokt add app|lib <name> --move-root <dir>` moves the root project into `<dir>/` so the root becomes a workspace (P-169 layout) before the new project is added.

## Scope
- in: moving `src/`, `go.mod`, `go.sum`, `gokt.yaml`, `.run/` (task paths `:<dir>:goktRun`), relative `replace` targets of `go.mod` and `path:` entries of `gokt.yaml` (one `../` more), the root `build.gradle.kts` split into a root (`apply false`) and the project's; `go.work`; refusal with nothing changed when a file cannot be rewritten safely (as P-170).
- out: IDE state (`.idea/`), VCS history (the user runs `git mv` or accepts the move).

## Deliverables
- `cli/src/main/kotlin/gokotlin/cli/Add.kt`, `launcher/src/main/kotlin/Add.kt` – the move
- tests (CLI, launcher, TestKit)

## Acceptance criteria
- [ ] `gokt init app0` + `gokt add app app1 --move-root app0`: `./gradlew :app0:goktRun :app1:goktRun goktTest` and `gokt run` in both work; the root has no `go.mod`
- [ ] JVM CLI and native launcher write the same files (launcherCheck); Definition of Done (CLAUDE.md) satisfied
