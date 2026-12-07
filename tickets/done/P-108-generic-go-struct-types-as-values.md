# P-108 · Generic Go struct types as values: `huh.NewSelect[T]()`, `Select[T]` as a `Field`, `Accessor[T]` parameters

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 huh spike (Q458, Q459, Q460); blocks P-102a |
| Depends on | S5-04, S5-07, P-80 (Go iterators), ADR-0021 (generics representation) |
| Route | scout |
| Spec | ADR-0009, ADR-0021 |

## Goal
`newGroup(newSelect<Jdk>().title("Which JDK?").options(newOption("Temurin", jdk)))` compiles and generates `huh.NewGroup(huh.NewSelect[Jdk]().Title(...).Options(huh.NewOption("Temurin", jdk)))`.

## Scope
- in: results, receivers and parameters of generic Go struct types (`*Select[T]`, `Option[T]`, `MultiSelect[T]`) are convertible (today `returns = "!"` / `params = "!"`: `unsupported: call of the Go NewSelect: a result type that has no conversion`); the binder lists implementations (`implementedBy`, `: Field` in the stub) for generic types when the constraint holds for all type arguments; a generic Go interface (`Accessor[T]`) as a parameter accepts a Kotlin class implementing it; golden with a local Go module (generic struct with builder methods, interface it implements, a `func(T) error` validator)
- out: `Value(*T)` (P-107), nullability of builder results (P-111)

## Acceptance criteria
- [x] golden + run for a generic builder struct used with a Kotlin class and a `String` type argument; the generated Go has no `rt` wrapper around the generic calls beyond the nullability ones
- [x] the P-102 spike's `huh/` program can use `newSelect<Jdk>()` in a group (the hand-written Go prototype `out-huh/gen/cmd/sel` is the target)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q458, Q459, Q460. Evidence: `unsupported: type go.charm.land.huh.v2.Select?`, `Argument type mismatch: actual 'Select<String>?', but 'Field?' was expected`, hand stubs refused. Scratch: `${CLAUDE_JOB_DIR}/tmp/p102-spike/huh`.

## Completion note
- Date: 2026-12-07
- Summary: Binder: `bind/internal/walk/implements.go` checks a generic non-interface type over its own type parameters (`overOwnParams`), so `Select[T comparable]` lists `Field` and the stub is `class Select<T> : Field` (test `Pen` / `Slot` in `walk_test.go`, `testdata/gomod/synthetic`). Stub generator (`compiler/driver/.../stubgen/TypeMapper.kt`): `*Select[T]` (result, receiver), `Option[T]` by value (`val`) and generic interfaces (`Accessor[T]`) get an empty conversion token when their type arguments are plain (`plainArguments`), so `returns = "!"` / `params = "!"` are gone. Compiler: `TypeMapper.goTypeArgument` maps a class argument of a `!` type parameter to its pointer (`Select[*Jdk]`); `GoCalls.mixedUse` reports a member that takes `*T` of such a class argument (Go needs `**Jdk`); the assertion of a Kotlin class that implements a generic Go interface names the type arguments (`var _ widgets.Accessor[string] = (*Cell)(nil)`, was `Accessor[T]`; `GoImplements.reachableTypes`). e2e project `tests/e2e/go_generic_structs` (a local Go module `widgets` with `Select[T]`, `Option[T]`, `Accessor[T]`, `Field`, a `func(T) error` validator; Kotlin class and `String` type arguments). The huh spike with `newSelect<Jdk>()` in a group builds and runs.
- Deviations from ticket/spec (+ ADR link): the golden is an e2e project, not a `tests/golden` case: golden cases cannot import a local Go module. A class as the type argument is `*Jdk` (`NewSelect[*Jdk]()`), not `Jdk` as in the hand-written prototype, to keep one rule with ADR-0021 (a class is its pointer where Go uses the parameter bare); `Value(*T)` of a class argument is reported, an `Accessor<Jdk>` is the way. ADR-0009 amendment.
- Findings / open questions added to docs/open-questions.md: none new; Q458, Q459, Q460 resolved. Noted: a stale `build/gokt/gokt-bind` of a project hides a bind change until `build/gokt` is removed.
- Verification: `(cd bind && go vet ./... && go test ./...)` pass; `./gradlew e2eTest -Pcase=go_generic_structs` PASS; `./gradlew goldenTest` 317 passed; `./gradlew check`; huh spike built and run on the pty.
