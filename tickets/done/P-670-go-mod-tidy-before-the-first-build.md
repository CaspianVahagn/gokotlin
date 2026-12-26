# P-670 · `go mod tidy` before the first build: the type check warns that `rt` cannot be imported

| Field | Value |
|---|---|
| Stage / WP | S8, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (`gokt build` / `gokt run`) |

## Goal
A first build after `go mod tidy` runs without a warning that sounds like an error.

## Evidence
GG-013 of gokt-gg/ray-trace (2026-12-26, gokt of c6d1e0e5): `gokt init p`, `go mod edit -replace .../rt=<dir>`, `go mod tidy` (nothing imports `rt` yet, so the `require` goes), `gokt run`:
`warning: the generated Go was not type-checked (gokt-bind -check exited with 4)` and `could not import github.com/CaspianVahagn/gokotlin/rt (invalid package name: "")`. Then the module is added again and the program runs;
the second build is silent. Not reproduced for this ticket: the code is the launcher (`launcher/src/main/kotlin/NativeBuild.kt`, `typeCheckGenerated`), which another lane was changing.

## Scope
- in: the missing module is required before the check, or a message that names the missing `require`
- out: other findings of GG-013's project

## Acceptance criteria
- [x] the steps above print no warning (or one that names the missing `require`); a test of the launcher
- [x] `launcherSync`, `launcherCheck`; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary: After the compile, when the generated Go imports `rt` and `go.mod` does not require it, the launcher writes `go mod edit -require=rt@<compiler version>` and says so (`restoreRtRequire`, RtCheck.kt; not where a `go.work` has `rt`). Also from the sentinel: the checkout's native gokt (`NativeGokt.buildCheckout`) is built into a staging directory, with a copy of the last binary so that go build still skips an unchanged build (0.1 s, as in place), and renamed over it; four `gokt-jvm init` at once succeed.
- Deviations from ticket/spec: none
- Findings / open questions added: none
- Verification: RtCheckTest, launcherSync, launcherCheck; the ticket's steps with a `replace` and without one; a second build is up to date.

