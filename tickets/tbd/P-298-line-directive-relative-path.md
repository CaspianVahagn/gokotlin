# P-298 · `//line` paths of a program resolve below `gen/cmd/<program>/` (GK-107)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, re-verified v0.7.1-alpha) |
| Depends on | — |
| Route | scout |
| Spec | CLAUDE.md DoD 4 (`//line`); S0-07; docs/spec (debug) |

## Goal
A stack frame, panic trace, `go vet` position or Delve location of program code names the real `.kt` file.

## Scope
- in: the program's Go files carry `//line src/main/kotlin/Main.kt:4:1` (relative); Go resolves a relative `//line` file against the Go file's directory, so a plain `gokt init` program prints `at main.Pick (/tmp/p/gen/cmd/p/src/main/kotlin/Main.kt:1)`, a file that does not exist. Emit the path relative to the Go file's directory (`../../../src/main/kotlin/Main.kt`), which keeps build-machine paths out of the binary, or project-absolute as library files and `gokt debug` already do; decide and record
- in: goldens keep deterministic, machine-independent text
- out: GK-108 (frame order)

## Acceptance criteria
- [ ] e2e: a program that prints `stackTraceToString()` and a Go panic trace; the named files exist (test resolves them)
- [ ] goldens updated in one reviewed sweep (every `//line` changes); `gokt debug` breakpoints still bind (debug goldens)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-107 (minor). genki workaround: `shortSourcePath` in `src/main/kotlin/genki/dsl/Engine.kt`.
