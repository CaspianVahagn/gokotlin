# P-181 · Readable Go file modes: an octal form for `FileMode` (GK-045)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-045"; `docs/dialect.md` literals |

## Goal
Source can state `0600` readably and the generated Go shows `0o600`.

## Scope
- in: pick and document one form (ADR): a `0o600` literal accepted by the frontend, or a stdlib helper (e.g. `fileMode("0600")` or `perm(...)`) that folds to a constant
- in: the generated Go prints the octal form for `fs.FileMode` constants

## Acceptance criteria
- [x] golden with `os.chmod(path, <mode 0600>)` emitting `0o600`
- [x] docs `interop/` page shows the form
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-045. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10 (recovered and finished 2026-12-11 after the crash of 2026-12-10)
- Summary: [ADR-0049](../../docs/adr/0049-readable-file-modes.md). The source form is standard Kotlin, `FileMode("600".toInt(8))`: the stdlib gets `String.toInt(radix)` (`strutil.AtoiRadix`, rt; `NumberFormatException` for bad digits, `IllegalArgumentException` for a radix outside 2..36, table test in `rt/strutil`), and `IrToGo.radixConstant` folds a call of two literals with a radix that Go can write (2, 8, 10, 16; ASCII digits, no sign, at most 2^31-1 so that the untyped constant behaves like an `Int` literal and cannot overflow a constant expression; zero is `0`) into the untyped Go constant in that base: `0o600`, `0xff`, `0b101`, `42`. Anything else stays the run-time call. `GoCalls.fileModeLiteral`: the P-64 conversion `FileMode(<integer literal>)` of `io/fs.FileMode` (also `os.FileMode`, an alias) with a value from 1 to `0o777` prints the literal in octal, so `FileMode(384)` and `FileMode(0b110_000_000)` are `fs.FileMode(0o600)` too. Golden `file_mode_octal` (`chmod`, `writeFile`, `mkdirAll`, a top-level `val`, the fold in the four bases, the run-time call for a variable, a sign, radix 36, a value above `Int.MAX_VALUE`, bad digits and a bad radix); goldens `go_named_int`, `go_named_int_ops` now show `fs.FileMode(0o644)` / `0o755`. The launcher (dogfooding) writes `FileMode("755".toInt(8))` instead of `FileMode(493) // 0755`; `gokt/` regenerated (`launcherSync`). Docs: `docs/dialect.md` (string table row for `toInt(radix)`, P-64 bullet), ADR index, docs site `interop/calling-go` (Structs, bytes, integers: the `FileMode("600".toInt(8))` form with its Go).
- Deviations from ticket/spec (+ ADR link): the form is `"600".toInt(8)` (Kotlin's own API) rather than a new helper such as `fileMode("0600")`; no new name in the dialect (ADR-0049, alternatives).
- Findings / open questions added to docs/open-questions.md: none
- Recovery (2026-12-11): the saved patch also carried unrelated, unfinished P-187 work (`Driver.kt` `destructuringOfUnresolved`, `LibraryNames.extensionPackagesOf`, `UnresolvedLibraryNameTest`); it was split off (kept as `/tmp/gokt-recovery/P-187-partial-found-in-P-181.patch`) and is not part of this ticket. Review fixes: the fold is limited to values up to 2^31-1 (before: 63 bits; `"7fffffffffffffff".toInt(16) + 1` would have been a Go constant-overflow compile error where the run-time call wraps), and `"0".toInt(8)` is `0` rather than `0o0`. The docs-site interop page was missing and was added.
- Verification (2026-12-11, targeted per owner instruction; the sentinel runs the full gate): `./gradlew goldenTest -Pcase=file_mode_octal -PupdateGolden` PASS, `-Pcase=go_named_int` PASS, `-Pcase=go_named_int_ops` PASS; `./gradlew :compiler:backend:test` PASS; `./gradlew launcherSync` (no change beyond the patch) and the launcher tests (`gokt-jvm test` in `launcher/`) PASS; `(cd rt && go vet ./... && go test ./...)` PASS.
