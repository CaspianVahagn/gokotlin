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
- [x] e2e: a program that prints `stackTraceToString()` and a Go panic trace; the named files exist (test resolves them)
- [x] goldens updated in one reviewed sweep (every `//line` changes); `gokt debug` breakpoints still bind (debug goldens)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
GK-107 (minor). genki workaround: `shortSourcePath` in `src/main/kotlin/genki/dsl/Engine.kt`.

## Completion note (2026-12-13)

Decision (ADR-0011 amendment): option (a). `Driver.compile` writes the default `//line` path relative to the directory of the Go file that holds it (`../../../src/main/kotlin/Main.kt` for `gen/cmd/p/Main.go`), per file, from its package target directory (`Driver.kt`, `linePath(f, goDir)`); a source outside the root stays absolute (as before), `--debug` / `gokt debug` stay absolute (Delve's source listing and the IDE; breakpoint binding itself is by suffix). New parameter `lineBase` says where the Go files are taken to lie; the golden runner passes the case directory, so the text is machine independent and flat cases did not change.

Sweep: one `goldenTest -PupdateGolden` over 527 cases, then a plain run to confirm (527 passed). 8 files changed (`default_arg_private_cross_package` x3, `export_inherit` x2, `go_iface_packages`, `naming_own_package` x2), 366 lines, every changed line a `//line` line (`Lib.kt` became `../Lib.kt`: the packages are subdirectories); 0 other changes. Debug goldens (fib, debugger_tour, exception_trace, panic, fused_chain) unchanged and pass.

e2e `tests/e2e/line_paths`: the program prints `stackTraceToString()`, ends with an uncaught exception, and with a Go division by zero; `line_paths_test.go` requires every `.kt` path named in the three outputs to exist. It fails with the old form (checked by rewriting the directives) and passes now. Docs: docs/debugging.md (path form), docs/dialect.md (Stack traces). The docs site was not rebuilt (only the stack-trace sentence changed; not run here, `../gokotlinDocs` is out of bounds for this scout).

Findings: Q755..3 in docs/open-questions.md.

Verification: `goldenTest -PupdateGolden` and `goldenTest` pass (527); `e2eTest -Pcase=line_paths` pass; `:compiler:driver:test :cli:test` and `e2eTest -Pcase=library_dependency`: see the scout report.
