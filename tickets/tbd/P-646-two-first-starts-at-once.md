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
- [ ] Test with a local mirror (`launcherCheck` has one): several processes with an empty `GOKT_HOME` at once, all succeed, the installed directory is complete
- [ ] the same after an interrupted download
- [ ] Definition of Done (CLAUDE.md) satisfied
