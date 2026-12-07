# P-115 · A spread of Go struct values into a Go variadic, and a generic Kotlin class that implements a generic Go interface

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by P-102a (Q464, Q465) |
| Depends on | P-108 |
| Route | scout |
| Spec | ADR-0009 (P-107, P-108 amendments), ADR-0021 |

## Goal
`select.options(*list)` with a list of `Option<T>` compiles and runs, and `class Answer<T> : Accessor<T>` compiles, so the DSL `gokotlin.tui` (P-102a) loses its 16-option `when` and its index-based selects, and the command palette of P-102c can have any number of entries.

## Scope
- in:
  - a spread (`*list`, `*array`) into a Go variadic whose element is a Go struct by value (token `val`): the call converts the `[]*Option[T]` that Kotlin holds to `[]Option[T]` (an `rt` helper that dereferences each element), mixed with plain arguments too if cheap
  - slice-of-struct results and callback results (`optionsFunc { list }`, `newOptions(...)`): a conversion for `[]T` of Go structs by value
  - a generic Kotlin class that implements a generic Go interface (`class Answer<T> : Accessor<T>`, Go `Answer[T]` with `Get() T` / `Set(T)`), and the assertion `var _ huh.Accessor[T] = (*Answer[T])(nil)` for it
- out: `Value(*T)` for a Kotlin class `T` (Go would need `**T`; the Accessor is the way)

## Deliverables
- compiler (`GoCalls.arguments`, `ClassCodegen`) and `rt` helper, goldens or an e2e project (a local Go module with `Option[T]`, `Select[T].Options(...Option[T])`, `Accessor[T]`; `tests/e2e/go_generic_structs` is the base)
- DSL cleanup: `launcher/src/main/kotlin/tui/Fields.kt` (`withOptions`, `withManyOptions`, the index-based `SelectItem`, search for `Q464` / `Q465`), `./gradlew launcherSync`

## Acceptance criteria
- [x] an e2e case spreads a list of Go struct values into a variadic and runs
- [x] a generic Kotlin class implements `Accessor<T>` and a huh-shaped `Select[T].Accessor(...)` accepts it
- [x] the DSL uses both and has no `MAX_OPTIONS`; `launcherCheck` green
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q464, Q465. The DSL workarounds are small and marked, so this ticket is an optimisation of the DSL, not a blocker.

## Completion note
- Date: 2026-12-07
- Summary: stub token `vals` for a Go slice whose element is a struct by value (`[]Option[T]`; `compiler/driver/.../stubgen/TypeMapper.kt`), also as the result of a function value (`fn:>vals`) and a slice type argument of a generic interface (`Accessor[[]T]` is plain). `GoCalls`: a spread `options(*list.toTypedArray())` into a `val` variadic is `Options(rt.DerefAll(slices.Clone(list))...)`; a result `[]Option[T]` is `rt.PtrAll(...)`; a lambda result of `optionsFunc { list }` is converted back with `rt.DerefAll`; `GoInterfaces` has the same token for members that implement a Go method. `rt.DerefAll` / `rt.PtrAll` (`rt/gocall.go`, test `TestDerefAllPtrAll`). `ClassCodegen`: a final generic class whose members have the Go signatures of the interface (`class Answer<T> : Accessor<T>`) compiles; its assertion is `func _[T any]() { var _ widgets.Accessor[T] = (*Answer[T])(nil) }` (a package variable cannot name `T`). e2e `tests/e2e/go_generic_structs` extended (`NewOptions`, `OptionsFunc`, `Count` in the local module; 18 options spread, `Answer<Int>` as the accessor). DSL (`launcher/src/main/kotlin/tui/Fields.kt`): `withOptions`, `withManyOptions`, `MAX_OPTIONS` and the index-based selects are gone; `Answer<T> : Accessor<T>`, `Select<Choice<T>>` with `options(*optionsOf(builder))` and `accessor(picked)`; `JdkChoose.kt` offers every JDK (no cap of 14); `tui/README.md` lost the Q464 / Q465 rows.
- Deviations from ticket/spec (+ ADR link): the DSL does not bind `Select<T>` directly with the user's `T`: a Kotlin `T` has no `comparable` bound in Go, so `NewSelect[T]` inside a generic class does not compile (`T does not satisfy comparable`); the select runs over `Choice<T>`, a Kotlin class (a pointer, always comparable), and `finish()` copies the value. A spread mixed with other elements stays reported (not "cheap": it needs an `append` chain). ADR-0009 amendment (P-115), ADR-0040 amendment.
- Findings / open questions added to docs/open-questions.md: none new; Q464 and Q465 resolved. Noted: a Go `comparable` type parameter cannot be satisfied by a bare Kotlin type parameter (documented in dialect.md and ADR-0009).
- Verification: `./gradlew e2eTest -Pcase=go_generic_structs` PASS; `(cd rt && go vet ./... && go test ./...)` pass; `./gradlew launcherSync` + `launcherCheck` OK (the select of the JDK choice with 17 JDKs lists all 17: test `every JDK found is offered, no cap`); pty: `gokt jdk --choose` with 20 fake JDKs shows 22 options; `./gradlew check e2eTest` BUILD SUCCESSFUL (317 golden, 11 e2e, 9 interop).
