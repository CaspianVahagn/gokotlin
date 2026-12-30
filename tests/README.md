# tests

| Dir | Purpose |
|---|---|
| `golden/` | Kotlin® -> Go cases run by `./gradlew goldenTest` (spec 07) |
| `debug/` | Delve cases (S0-07) |
| `e2e/` | Go modules + Kotlin® sources built via `gokt` (S5-10) |
| `interop/` | Go-library interop fixtures |
| `compare/` | what `./gradlew compareJvm` knows: differences of generated programs from JVM Kotlin® (P-797, `docs/release.md`) |
| `runner/` | the golden runner (`gokotlin.tests.GoldenRunner`) and its own negative fixtures (`runner/src/test/resources/fixtures`, not golden cases) |

## Golden case files

Single-file case: `tests/golden/<case>.kt` + siblings. Multi-file case: directory `tests/golden/<case>/` with its `.kt` files and the `<case>.<suffix>` files at its root.

| Suffix | Meaning | Required |
|---|---|---|
| `.kt` | input | yes |
| `.out` | expected stdout of `go run` | yes, unless `.err` (or `.panic`) |
| `.go` | expected generated Go; for a generated `X.go` the file `X.go` next to the sources | optional |
| `.panic` | lines that must all occur in the panic stderr (`file.kt:line` once `//line` exists) | optional |
| `.err` | expected diagnostics (`file.kt:line:col: error: message`, relative to `tests/golden`) | optional (negative case) |
| `.skip` | case is SKIPPED; content = reason (reported, never counted as PASS) | optional |

Stages and FAIL kinds: compile -> `compile` / `diag diff`, then `gofmt`, `vet`, `golden diff`, `runtime`, `trace`, `stdout diff`. Each case runs in `build/golden/<case>/` (own `go.mod`, `GOWORK=off`, `GOFLAGS=-mod=mod`; `rt` is wired in with `replace` when the generated code imports it).

## Commands

```bash
./gradlew goldenTest                       # all cases, summary table, exit 1 on any FAIL
./gradlew goldenTest -Pcase=fib            # one case
./gradlew goldenTest -PgoldenJobs=1        # in one process; default: as many as free memory and processors allow, at most 4 (P-690)
./gradlew goldenTest -PupdateGolden        # rewrite/create the expected .go files (nothing else is touched)
./gradlew :tests:runner:test               # runner self-tests: one broken fixture per FAIL kind
./gradlew check                            # build + goldenTest
```

Review the diff of every `.go` file after `-PupdateGolden`: it must read like hand-written Go.
