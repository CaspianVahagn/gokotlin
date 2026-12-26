# P-682 · `gokt bind --out <dir>`

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
The stubs, `gokotlin-ext`, `dependencies.txt` and the stdlib sources of a project are written to a directory outside it, and nothing into the project.

## Scope
- in: the flag in the launcher (`gokt`) and in `gokt-jvm`, help text, `docs/dialect.md` or the CLI page; `source:` of the project stays the real path in what it writes, no link needed
- out: anything in the plugin

## Acceptance criteria
- [x] Test: `gokt bind --out <dir>` leaves the project byte-identical (`go.sum` included; when `go.sum` lacks a line that the binding needs, a message says so)
- [x] Without the flag nothing changes; an unchanged second run is as fast as today
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-26.

`gokt bind --out <dir>` writes `bindings/` (stubs and `gokotlin-ext/`), `stdlib/`, `dependencies.txt`, `sources.txt` (the project's own source directories by kind, written last: its existence says that a run succeeded), `module/` (copies of `go.mod` and `go.sum`), the binding cache and the mark `gokt-bind.txt` to `<dir>`, and nothing into the project. `gokt-jvm` hands the command to the native `gokt`, so only its command table changed.

- **The project stays as it is** because every Go command of the run gets `-modfile=<dir>/module/go.mod` through `GOFLAGS`: Go keeps the `go.sum` beside that file, and a relative `replace` still starts at the project. What the copies got that the project lacks is one line on stderr. The copies are made again when `go.mod`, `go.sum`, `gokt.yaml` or the requirements of the libraries change.
- **Refused:** a directory in or around the project, and `--sources` with `--out` (exit code 2); a directory that is not empty and has no mark (exit code 1; stale files below it are removed, so it must be ours).
- A `gokt` without the flag ends with exit code 2 and `unknown option '--out'`; the plugin recognises that (P-683).
- Measured with a copy of `.genki/` (`gokt.yaml`, `go.mod`, `go.sum`, `src`; Go module cache warm; load average 22): first run 13.6 s, largest child process 1195 MB; unchanged second run 2.0 s, 52 MB. The directory has 36 MB, 8 MB of it the `gokt-bind` that only a checkout builds.

Verification: `:cli:test` BindOutTest (3), LauncherTableTest, IdeStubsTest pass; the launcher's own tests pass (`gokt-jvm test` in `launcher/`, with the new `BindOutTest`); `launcherSync` run, `gofmt -l gokt launcher` empty, `go vet` clean. `launcherCheck` as a whole was not run (batch gate).
