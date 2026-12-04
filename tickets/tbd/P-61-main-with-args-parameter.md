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
- [ ] `fun main(args: Array<String>)` prints its arguments in a golden case (`gokt run -- a b`), or is rejected with a diagnostic that names `go.os.args`
- [ ] `go vet` clean output for both forms
- [ ] `launcher/` uses the feature where it worked around the gap (see Notes), `./gradlew launcherSync` and `launcherCheck` stay green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-51 (spike): `fun main(args: Array<String>)` compiles to `func main(args []string)` and `go run` fails with `func main must have no arguments and no return values` pointing at the generated file. The launcher uses `fun main()` and `go.os.args.drop(1)`.
