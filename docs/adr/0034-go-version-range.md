# 0034 · Supported Go range: 1.26 and 1.27, `go 1.26` as the language line

## Status

Accepted (owner 2026-12-03, P-50: decision 1 (b) the two newest minors, 2 (a) no tip / release candidates, 3 (a) one binding golden set per minor)

## Date

2026-12-04

## Context

`go 1.27` was the language line of `rt`, `bind`, `go.work`, the `gokt init` template, the export `go.mod` and every test module, although nothing had checked what the code needs. With `GOTOOLCHAIN=auto` an older `go` binary downloads 1.27 and runs it, so a "matrix" over those files tests 1.27 every time (Q305). Users inherit the line: a module that requires `rt` needs a `go` line at least as high as `rt`'s.

## Research (P-50 step 1, 2026-12-04)

Go 1.26.11 (go.dev/dl, sha256 verified) in `/tmp`, `GOTOOLCHAIN=local`, the `go` lines lowered to 1.26:

| Check | Result |
|---|---|
| `rt`: `go vet`, `go test -race ./...` | pass, unchanged source (the runtime error messages pinned in `rt/convert_test.go` are the same in 1.26 and 1.27) |
| `bind`: `go vet`, `go test ./...` | pass, unchanged source; the test modules had to say `go 1.26` (a `go 1.27` line is refused by 1.26: "go.mod requires go >= 1.27") |
| `bind` golden JSON | differs: `implementedBy` lists and the API of `strings`, `net/http` and `encoding/json` (about 500 lines in all) change with the standard library, as Q17 predicted |
| goldens, e2e, interop with the 1.26 `go` on PATH | see the P-50 completion note |

`rt` and the generated code need no 1.27-only API, so the fallback (a) is not taken.

## Decision

- Supported: **Go 1.26 and newer** (the two newest minors are tested: 1.26 and 1.27). The language line of every module that gokotlin writes or owns is `go 1.26` (`go 1.26.0` where a dependency needs it: `bind` and `go.work` because of `golang.org/x/tools` v0.53.0, `tests/e2e/gin_sqlite`; the go command writes that form itself, and `1.26.0` is the first 1.26 release, so it is no stricter in practice): `rt`, `bind`, `go.work`, the `gokt init` template, `gokt export` (`DEFAULT_GO`), the native launcher (`gokt/`), the test modules (`tests/e2e`, `tests/interop`, `tests/cli`, `tests/plugin`) and the module the golden runner writes.
- `gokt build` stops with `Go 1.26 or newer required (found go1.25.4)` on an older `go` (`GoVersionCheck`); `gokt doctor` makes the same check. A newer minor is accepted; the matrix names the tested ones.
- The nightly pipeline `.woodpecker/matrix.yaml` runs the `rt`/`bind` tests, the stdout-only goldens and the e2e apps per `GO_VERSION` with `GOTOOLCHAIN=local`. No Go tip, no release candidates.
- The binding goldens are one set per minor: `bind/testdata/go1.26/`, `bind/testdata/go1.27/`. The test picks the set of the running Go and fails with the list of supported minors for any other. Moving the range: add a directory and an entry in `supportedMinors` (`bind/internal/app/app_test.go`), drop the oldest, change `GoVersionCheck.MIN_MINOR`, the `go` lines and the docs.

## Consequences

- A user on Go 1.26 can use gokotlin; `gokt init` modules are valid on both minors.
- Code in `rt` and in generated Go must not use API added in Go 1.27; the matrix is what catches it.
- A Go minor release is a reviewed golden diff (`cd bind && go test ./... -update` with that toolchain), not a surprise.
- Delve stays pinned to the newest minor (out of scope per the ticket).
