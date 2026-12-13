# P-289 · Zero value of a reified type parameter: `var v: T` is Go's `var v T` (spec 08 X5)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#05-inline-reified-lambdas |

## Goal
An inline function with a reified `T` can declare an uninitialised target of `T` for Go to fill (`unmarshal(b, ptr(v))`).

## Scope
- in: scalars, `String`, collections and Go structs; a class `T` is rejected with a diagnostic (§0.5: its zero value is a nil pointer, `new(T)` skips Kotlin defaults)
- out: class targets

## Acceptance criteria
- [ ] golden `reified_zero_value` + a negative golden for a class `T`
- [ ] `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
—
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
