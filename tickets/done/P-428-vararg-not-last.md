# P-428 · A `vararg` that is not the last parameter is a Go slice parameter in place (EV-005)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
`fun row(vararg tokens: Style, onClick: (() -> Unit)? = null, block: Ui.() -> Unit)` compiles: a non-last `vararg` is a plain `[]T` parameter in its position, and the call builds the slice literal (a spread `*xs` copies as for a last vararg).

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
```kotlin
fun row(vararg tokens: String, onClick: () -> Unit) {}
fun main() { row("a", "b") {} }
```
Today: `unsupported: vararg parameter that is not the last one of row (a Go variadic parameter is last; S1-06)`. Every Kotlin builder DSL with options uses this shape; eva's markup DSL has eight positional `Style` slots as a workaround (EV-004/EV-005).

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: Q1082.

## Acceptance criteria
- [ ] golden `vararg_not_last`: trailing lambda, named arguments after the vararg, spread, empty call, defaults, overload with a last vararg, generic `vararg T`, a member and an extension
- [ ] exported functions: the Go signature is the slice parameter (export golden, `api.txt` form documented); a last vararg stays Go variadic
- [ ] dialect.md / S1-06 row updated
- [ ] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-21
- Summary: a `vararg` that is not the last parameter is the plain Go slice parameter in its place (`func Row(tokens []string, onClick func(), block func())`); a last one stays the Go variadic `...T`. `IrToGo.signature` no longer reports it (the parameter's Go type is that of its array type, `declType`); `callArgs` builds the argument in `notLastVararg`: the slice literal of the elements converted as for a variadic (`argAs`, P-221), `[]T{}` for no elements (never nil, P-325 / ADR-0019), a single spread as for a last vararg (`slices.Clone(xs)` only where the callee may write, Q51; a new or widened array as it is), a mix through `sliceOf`, an array value (a temporary, a `@GoOverloads` variant's parameter) as it is. Type inference counts the slice as evidence (`FirstOr([]string{"q"}, "f")`, no explicit `[string]`), and `contradictsInference` reads it as one Go argument. The P-325 entry check (`varargEntry`) applies to the vararg wherever it is: a Kotlin call never passes nil, but `row(*xs)` inside a function called without elements and a Go caller of an exported function can, so `if xs == nil { xs = []T{} }` stays gated by `EmptyVarargs.mayShowNil`; passing the array itself on to a non-last vararg of a function with a body counts as harmless there (the `@GoOverloads` variants carry no redundant check). `DefaultArgsLowering`: a default after the vararg may read it (`fun sized(vararg xs: Int, n: Int = xs.size)`); a call without elements gets the empty `IrVararg` of the instantiated type (function / constructor type arguments, a generic class's from the receiver via `DefaultArgHelpers.supertypeOf`, now `internal`), which moves into a temporary as any read argument (`_t1 := []int{}; Sized(_t1, len(_t1))`); a type that still names a type parameter is a diagnostic.
- Neighbours checked (goldens): trailing lambda, named arguments after the vararg and out of order (source evaluation order), spread / empty spread / mixed, defaults, overload with a last vararg (`Pick_IntArray(xs ...int)` / `Pick_IntArray_Boolean(xs []int, flag bool)`), generic `vararg T` and `T : Comparable<T>`, nullable generic elements, member, extension, constructor property, secondary constructor delegating with a spread, interface method + open class + override + `super` call, `inline` functions (also one spreading its vararg into a non-last vararg), `reified` (checked by hand, not kept), `suspend` (ctx first), local function, `fun interface`, `::row` as `(Array<out String>, () -> Unit) -> Int`. Kotlin itself rejects a reference adapted to element parameters (`Inapplicable candidate(s)`), so no adapter path exists. `--prod`: goldenProdTest.
- Deviations from ticket/spec (+ ADR link): none (the brief expected the P-325 prologue to be unnecessary; it is kept, gated as before, because a spread of a nil vararg and a Go caller still pass nil; see Summary). The brief's `docs/dialect.md` change covers S1-06 and the export Types table; the docs site text is proposed in the sentinel report, not edited.
- Findings / open questions added to docs/open-questions.md: none. Q1082 moved to docs/close_questions.md (resolved).
- EV workaround: eva-ui-task-manager `src/main/kotlin/eva/hud/Style.kt:270` (`Spec.of(s1..s8)`, comment `EV-005`) and the eight `s1..s8: Style = none` slots of the element functions in `src/main/kotlin/eva/hud/Ui.kt` (lines ~142-190) can become `vararg style: Style` before `onClick` / `block`. The app is not touched here.
- Verification: `goldenTest -Pcase=vararg_not_last`, `-Pcase=vararg_not_last_shapes`, `-Pcase=export_vararg_not_last` -> PASS; `:compiler:driver:test --tests '*CallLowering*' :compiler:backend:test` -> PASS (`CallLoweringTest`: the negative test is now `a vararg parameter that is not last is a Go slice parameter, the call passes the slice`, plus `a default after a vararg that reads it ...`); a Go test against the export golden's Go (`Styled(nil, 1, 1)`, `Styled1()`, `Styled2(nil, 3)`, `Row(nil, ...)`, `NewPanel(nil, ...).Add(nil, 2)`) -> ok; `gokt-api dump` of it -> `func Row([]string, func(), func())`, `func Tail(string, ...int) int`, `func Styled1(...string) string`; `goldenTest goldenProdTest` -> PASS (700 passed; prod 686 passed, 14 skipped export / library cases), no existing golden `.go` changed.
