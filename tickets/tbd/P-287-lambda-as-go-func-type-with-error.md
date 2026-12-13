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
- [ ] golden `go_func_type_error_result`: `fs.WalkDirFunc`, `filepath.WalkFunc`, returning `fs.SkipDir`, throwing
- [ ] ADR-0038 amendment, `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Probe P1: today `Argument type mismatch ... 'WalkDirFunc?' was expected`.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
