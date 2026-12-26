# P-646 · Two `gokt` processes that fetch the compiler at the same time break each other

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), after 0.20.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | ADR-0033 (P-85), docs/dialect.md |

## Goal
After an update, any number of `gokt` commands started at once work: one fetches the compiler, the others wait for it or fetch on their own without disturbing it.

## Evidence
2026-12-26, first use of 0.20.0-alpha, `gokt test` in two to four projects at once; every process but the last ended with exit code 2 and a stack trace:

```
gokt: fetching the compiler 0.20.0-alpha: 13 jars
Exception in thread "main" GoError: rename ~/.gokt/jars/0.20.0-alpha.part/cli-0.20.0-alpha.jar.part ~/.gokt/jars/0.20.0-alpha.part/cli-0.20.0-alpha.jar: no such file or directory
	at main.Download (/src/main/kotlin/Http.kt:83)
	at main.EnsureCompiler (/src/main/kotlin/Toolchain.kt:220)
```

`ensureCompiler` (`launcher/src/main/kotlin/Toolchain.kt`) removes and fills one shared directory `<version>.part`. An IDE sync beside a build in the shell, or a parallel CI, does the same.

## Scope
- in: the compiler jars, and every other shared directory below `~/.gokt` that is filled through a temporary name (JDK, `gokt-bind`, stdlib sources): look at each one
- in: an error of the file system during the download is a message of `gokt`, no stack trace
- in: a process that was killed in the middle leaves nothing that blocks or misleads the next one

## Acceptance criteria
- [x] Test with a local mirror (`launcherCheck` has one): several processes with an empty `GOKT_HOME` at once, all succeed, the installed directory is complete
- [x] the same after an interrupted download
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: no lock. `launcher/src/main/kotlin/Staging.kt`: `stagingDir` (a private `<name>.part-<n>` directory, leftovers older than a day are removed), `installDir` (rename; a complete winner stays, an incomplete target is moved aside) and `installFile`. Used by the compiler jars (`jars/`), the JDK (`jdk/`, the marker is written before the rename) and `gokt-bind` / `gokt-api` (`bind/<v>/bin`, was `go install` straight into the shared directory). The JVM CLI's `go install` of `gokt-bind` and of the native `gokt` into the same directory does the same (`BindSetup.stagedInstall`). Looked at and left: `aot/` (temporary file and atomic move already), `serve/` (locks), the stubs and binding cache (project directory, temporary directory already); there is no stdlib sources directory below `~/.gokt`. File system errors are `gokt: cannot fetch the compiler ...` / `cannot install the JDK ...`. `scripts/check-launcher.sh` step 5 tests it (`launcher-mirror` can stall a download).
- Deviations from ticket/spec: none
- Findings / open questions added: none
- Verification: `scripts/check-launcher.sh` (all steps, with TMPDIR outside /tmp) -> OK; `:cli:test`, `launcherSync`.
