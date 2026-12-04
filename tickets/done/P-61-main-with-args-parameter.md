# P-61 · `fun main(args: Array<String>)` generates a Go `func main(args []string)`

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; found by P-51, the native launcher) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; docs/adr/0033-native-gokt-launcher.md (Consequences: gaps found while writing the front end become tickets) |

## Goal
A `main` that takes `args` either works (the arguments of the program) or is a diagnostic; never Go that does not compile.

## Scope
- in: `fun main(args: Array<String>)`: pass `os.Args[1:]`, or report it with `.kt:line:col` and the advice `go.os.args`
- out: `fun main(vararg`, `suspend fun main(args)` variants beyond what the same rule gives

## Deliverables
- `compiler/backend` (entry point), golden case `main_args`, `docs/dialect.md`

## Acceptance criteria
- [x] `fun main(args: Array<String>)` prints its arguments in a golden case (`gokt run -- a b`), or is rejected with a diagnostic that names `go.os.args`
- [x] `go vet` clean output for both forms
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51 (spike): `fun main(args: Array<String>)` compiles to `func main(args []string)` and `go run` fails with `func main must have no arguments and no return values` pointing at the generated file. The launcher uses `fun main()` and `go.os.args.drop(1)`.

## Completion note
- Date: 2026-12-04
- Summary: `fun main(args: Array<String>)` and `suspend fun main(args: Array<String>)` are `func main()` whose first statement after `defer rt.Uncaught()` is `args := os.Args[1:]` (`IrToGo.isArgsParameter` / `programArgs`); the line is left out when `args` is not read (Go rejects an unused variable). Any other parameter list of `main` (`vararg`, other types, two parameters) is the diagnostic `unsupported: main with parameters other than args: Array<String>` with `.kt:line:col`. Goldens `main_args`, `main_args_suspend`, `main_args_unused` (`.go` + `.out`, run with no arguments, `go vet` clean) and `main_args_unsupported` (`.err`). Checked by hand with `go run . a b`. `docs/dialect.md` Names table.
- Deviations: the criterion "`launcher/` uses the feature" is not done: the brief for this change excluded `launcher/` (follow-up P-69, Q373). The golden runner passes no arguments, so `.out` shows `args: 0`.
- Findings / open questions added to docs/open-questions.md: Q370 to Q373. New ticket: P-69.
- Verification: `./gradlew check :stdlib:checkStdlib :cli:test e2eTest interopTest` green; `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` green; IDE probe on the new goldens shows no `e: file:` line.
