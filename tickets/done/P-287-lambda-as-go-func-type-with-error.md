# P-287 · A Kotlin lambda as a named Go func type with an `error` result (`fs.WalkDirFunc`) (spec 08 X3)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#07-cross-cutting-prerequisites; ADR-0038 (consequences: convert constructor only for func types without `error`) |

## Goal
`walkDir(fsys, ".") { path, d, err -> ... }` compiles: a lambda converts to a named Go func type whose result is `error`.

## Scope
- in: the convert constructor / SAM-like adaptation of ADR-0038 extended to func types with an `error` result (the lambda returns `GoError?` or throws; a thrown exception becomes the `error`, per ADR-0006); `Cmd.Cancel` (`func() error`)
- out: func types with several results

## Acceptance criteria
- [x] golden `go_func_type_error_result`: `fs.WalkDirFunc`, `filepath.WalkFunc`, returning `fs.SkipDir`, throwing
- [x] ADR-0038 amendment, `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Probe P1: today `Argument type mismatch ... 'WalkDirFunc?' was expected`.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: three parts.
  - Stub (`launcher/src/main/kotlin/StubTypes.kt` `TypeMapper.funcAliasConv`, `StubGen.kt` `isAliasable` / `alias`): a named func type that is not generic, not variadic, has at most one result, no methods but Go-side hooks, and whose only conversion is `error` is a `typealias` of its Kotlin function type without `@GoNamedType` (`fs.WalkDirFunc` is `(String, DirEntry, GoError?) -> GoError?`, `filepath.WalkFunc` likewise); every Go parameter, result and field of it carries the `fn:` token of the underlying func (`namedConv`). `walkDir(fsys, ".") { path, d, err -> }` and `walk(root) { path, info, err -> }` compile.
  - Backend (`GoCalls.directLambda` / `goLambda`, `IrToGo.goFuncLit`, `ClassHost.goFuncLit`): a lambda written at the place, passed to a Go parameter or assigned to a Go field whose conversions are only `error`s (parameters, a single result), is Go's func literal itself, `func(path string, d fs.DirEntry, err error) error { ... }`: an `error` parameter is read as `rt.WrapError(err)` (`err != null` is `err != nil`, also for any `rt.WrapError(x) == nil`), `return v` is `nil` / the Go error itself for `rt.WrapError(e)` / `rt.ErrorOf(v)`, so `return@walkDir skipDir` returns `fs.SkipDir` (identity, WalkDir's `==`). Function values, lambdas with a `try`, `[]byte` / struct parameters and several results keep the P-65 wrapper.
  - Semantics (ADR-0006 / S5-08 rule): for a Go func type with a single `error` result, an exception thrown by the Kotlin lambda is the returned error, `defer rt.Caught(&result)` (new `rt.Caught`, the exported `caught` of the S5-08 wrappers); left out when the body is safe by the P-246 predicate. A runtime error is the Kotlin exception of its kind, any other panic goes on. Applies to the P-65 wrapper too.
- Tests: golden `go_func_type_error_result` (WalkDir with `skipDir` directly and from an inlined `forEach`, `errPermission` as another error, a thrown user exception and its identity, `walkDirResult`, a lambda without handler, the error parameter in a closure and an `is`, `result` names taken, a lambda with a `try` (wrapper), `flag.FlagSet.Func` (one plain parameter; Go wraps the thrown exception), a `func(w, r, error)` field (no result), `filepath.Walk` with `filepath.SkipDir`, a function value of the alias, `exec.Cmd.Cancel` returning and throwing on exec's goroutine). Rewritten goldens: `go_field_writes`, `go_func_field_reads` (`CheckRedirect` literal), `ext_star_imports_together`, `go_nonnull_stdlib`, `concurrent_named_imports`, `go_nonnull_results`, `concurrent_context` (`ctx.Err() == nil` without `rt.WrapError`). Unit tests: `StubGeneratorTest` (new P-287 case, the stays-a-class case reworked), `rt` `TestCaughtTurnsTheThrownExceptionIntoTheResult`. `gokt/` regenerated (`Http.go`, `tui/Fields.go`, `StubGen.go`, `StubTypes.go`).
- Docs: ADR-0038 amendment (P-287), `docs/dialect.md` (alias rule of func types, *Writing slice and function fields*). Docs site left to the sentinel (outline in the major report).
- Deviations: the convert constructor of a func type **with methods** and an `error` result is not added (no Go standard type is one, Q711); the alias form covers `WalkDirFunc` / `WalkFunc`. The throw-to-error rule also changes P-65 for plain `func(...) error` callbacks (`CheckRedirect`, huh validators): ADR amendment, Q715.
- Findings: Q711 .. Q716 in `docs/open-questions.md`.
- Verification: see the major report (goldens one per invocation, `rt` vet/test, `launcherSync`, `launcherCheck`, `:compiler:backend:test`, `StubGeneratorTest`).
