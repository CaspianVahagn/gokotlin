# P-392 · Safe cast of a constant upcast to `Any` is a type assertion on an untyped constant (Q925)

| Field | Value |
|---|---|
| Stage / WP | pre-beta bug fix (found in P-391) |
| Depends on | — |
| Route | major (cast codegen, P-377 site assertions) |
| Spec | Q925 in `docs/open-questions.md`; P-377 / P-384 / P-386 (`codegen/InterfaceSites.kt`, `GuaranteedCasts.kt`) |

## Goal
`(3 as Any) as? Circle`, `(3 as Any) as? Box<*>` and the other cast forms on a constant upcast to `Any` compile and give Kotlin's result (`null` / `false` / `ClassCastException`).

## Scope
- in: `as?`, `as`, `is`, `!is` and `when (x) { is T -> }` whose operand is a literal or constant expression upcast to `Any` / an interface; today `c, _ := 3.(*Circle)` (a type assertion on an untyped constant: `go vet` / `go build` fail). The operand must be converted to `any` first (`any(3).(*Circle)`, typed as Kotlin's `Int` → Go `int`), or the result decided at compile time where Kotlin's is known. `(3 as Any) as? String` already compiles: find why and use the same path.
- out: —

## Acceptance criteria
- [ ] golden `cast_constant_operand` (`.kt`, `.go`, `.out`): every form above, with Int, Double, String, Boolean and `null` constants, targets a class, an interface, a star projection and `String`; `go vet` clean, output equal to Kotlin
- [ ] Q925 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
