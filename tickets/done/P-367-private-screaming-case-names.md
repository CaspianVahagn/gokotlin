# P-367 · Private SCREAMING_CASE constants get a readable Go name

| Field | Value |
|---|---|
| Stage / WP | post-POC (readable Go) |
| Depends on | — |
| Route | drone |
| Spec | plan §3.2 (Go naming), `GoNames.kt` |

## Goal
`private const val MAX_CHILD_RUNE_SCAN = 4` is `maxChildRuneScan` (unexported camel case) in Go, not `mAX_CHILD_RUNE_SCAN`; exported stays as it is today (check and document).

## Acceptance criteria
- [ ] golden `naming_screaming_case` (private / internal / public const and val, a clash with an existing camel-case name gets the usual suffix).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Seen in goktmark GM-09 generated Go.

## Completion note (2026-12-17)

Done. `GoNameRules.withCase` (codegen/GoNames.kt): an unexported name that `isScreamingCase` (upper case letters, digits, at least one `_`, starts with a letter) is `screamingToCamel`: `MAX_CHILD_RUNE_SCAN` is `maxChildRuneScan`. Exported names are unchanged (`MAX_CHILD_RUNE_SCAN`), decided in the spec: the public Kotlin name is the Go API, and no existing rule shows otherwise. Clashes use the usual suffix (`maxChildRuneScan_2`, golden). The rule is applied in `withCase`, so every declaration kind that goes through it (top-level, members, fields) follows it.

- Golden `naming_screaming_case`: private const, internal const, public const, private val (var in Go), a private member val, and a clash with a private camel-case name.
- Goldens whose `.go` changed: none (no golden had a private SCREAMING_CASE name; the full run passes without `-PupdateGolden`). No `.out` changed.
- `launcherSync` changed 11 files under `gokt/` (`Add.go`, `Binding.go`, `JdkChoose.go`, `MainDeclaration.go`, `MoveRoot.go`, `Project.go`, `Readiness.go`, `SourceScan.go`, `StubGen.go`, `StubTypes.go`, `Tasks.go`), all private SCREAMING names renamed (`rESERVED_NAMES` -> `reservedNames`, `pLUGIN_ID` -> `pluginId`, `mAIN_STRING` -> `mainString`, ...). `go vet ./...` and `gofmt -l` in `gokt/` are clean.
- Not covered: a single upper case word (`ABC`, `URL`) is not SCREAMING_CASE by this rule and stays `aBC`. Finding for a follow-up if wanted.

Verification: `goldenTest -Pcase=naming_screaming_case` pass; full `goldenTest` 612 passed; `:compiler:backend:test :compiler:driver:test` pass; `launcherSync` (11 files in `gokt/`, see above); `go vet` in `gokt/`.
