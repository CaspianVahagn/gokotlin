# S3-13 · Generics + ADR-0003

| Field | Value |
|---|---|
| Stage / WP | S3.13 (plan) |
| Depends on | S3-05 |
| Route | scout |
| Spec | docs/spec/04-type-system.md#generics-s3-13-adr-0003 |

## Goal
Lower generic classes/functions/interfaces to Go type parameters where expressible and to erasure otherwise, and record the rules in ADR-0003.

## Scope
- in: generic classes (`Box[T any]`), generic functions, bounds (`T : Comparable<T>` -> constraint, `T : Any`), generic interfaces, declaration-site variance (`out`/`in`) checked by Kotlin only, generic methods on classes -> package funcs `Box_map[T, R any](b *Box[T], f func(T) R) *Box[R]` (Go has no generic methods), nullable `T?`, type args inferred at call sites or emitted explicitly when Go cannot infer, `Unit` as `struct{}` type argument (D9).
- in: erasure fallback to `any` + assertions for star projection, use-site variance, and unsupported bounds; `reified` handled by the inliner (S2-01).
- out: Go-generic interop (S5-04/S5-06); `Chan<T>` (S5-06); generic sealed edge cases beyond a golden case; export concerns (S6).

## Deliverables
- `docs/adr/0003-generics.md` (new) – rules from the 04-type-system flowchart, method-to-func lifting, erasure triggers, Go inference limits
- `tests/golden/generics.kt` + `.out` + `.go` (new) – Box<T>, Stack<T>, `map`-like method, bounded fun `max<T: Comparable<T>>`, `List<out Shape>`, star projection, nullable T
- `compiler/backend/src/main/kotlin/gokotlin/backend/lower/GenericsLowering.kt` (new) – method lifting, type-param mapping, erasure decision
- `compiler/backend/src/main/kotlin/gokotlin/backend/codegen/TypeCodegen.kt` – type params in struct/func emission
- `docs/dialect.md` – "Generics"

## Acceptance criteria
- [x] `class Box<T>(val v: T)` emits `type Box[T any] struct{ V T }` and `func NewBox[T any](v T) *Box[T]`
- [x] generic member `fun <R> map(f: (T)->R): Box<R>` emits package func `Box_map[T, R any](b *Box[T], ...)`; calls rewritten
- [x] `fun <T: Comparable<T>> max(a: T, b: T)` compiles, calls with Int and String
- [x] `Box<*>`/`Box<out Any>` falls back to erasure with a documented, tested assertion path
- [x] generic method overriding in an open generic class (S3-06): either works with the scheme or reports a gokotlin diagnostic with .kt position; behaviour stated in ADR
- [x] ADR-0003 exists and is linked from dialect.md
- [x] `./gradlew goldenTest` green incl. new cases; `gofmt -l` empty, `go vet` clean on generated Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Interface methods cannot be generic in Go either: lifted funcs cannot dispatch virtually; reject generic abstract/open members (diagnostic) unless ADR finds a scheme.
- Pitfall: `T` nullable (`T?` with `T=Int`) is `*T` only when instantiated; `Box<Int?>` -> `Box[*int]`.
- Go zero value for `T` (`var zero T`) is needed for `null`-returning generic funcs.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: generic classes, interfaces and functions are Go generics ([ADR-0003](../../docs/adr/0003-generics.md)). `TypeMapper` maps a type parameter to the Go type parameter of the same name and a generic class use to `*Box[int]` / `Source[int]`; `Generics.kt` builds type parameter lists and constraints (interface / open-class bounds, `any` otherwise) and finds supertype arguments; `ClassCodegen` puts type parameters on structs, interfaces, constructors and methods, lifts generic members of final classes to `Box_map[T, R any](b *Box[T], ...)`, forwards generic interface defaults with explicit type arguments and reports generic members of interfaces / open classes; `IrToGo` emits generic functions, instantiates parameter types at calls, and writes explicit type arguments only where Go cannot infer them. `T : Comparable<T>` is `[T any]` with `rt.Compare`; `T?` is the same Go type as `T` (`rt.Zero`, `rt.IsNil`, `rt.NotNil`), so a declaration that uses `T?` needs a nilable type argument; `Unit` is `struct{}`; `Box<*>` / `Box<out X>` are `any` (pass and cast back). rt: `Compare`, `Comparer`, `Zero`, `IsNil`; `NotNil` takes any type; `Equals` / `ToString` handle the box of `Int?` and `Unit`. Printer groups type parameters (`[T, R any]`). Goldens `generics`, `generics_more`, `generics_sealed`, `generics_unsupported`.
- Deviations from ticket/spec (+ ADR link): no `lower/GenericsLowering.kt` and no `codegen/TypeCodegen.kt`: the logic is `codegen/Generics.kt` and the existing `ClassCodegen` / `IrToGo` / `TypeMapper` (nothing needed an IR lowering: lifting is a naming and call-site decision). Generic `open` / `abstract` classes are reported (S3-22) instead of supported; generic members of open classes and interfaces are reported, as the ticket allowed ([ADR-0003](../../docs/adr/0003-generics.md)). `T?` limit and the erased `Box<*>` limits are in the ADR.
- Findings / open questions added to docs/open-questions.md: Q111 (generic open classes, S3-22), Q112 (`T?` needs a nilable argument), Q113 (`Box<*>` is `any`), Q114 (Q99 in user generic code; stdlib `reified`, S3-23), Q115 (naming of generic extensions); Q12 resolved. New tickets S3-22, S3-23.
- Verification: `./gradlew goldenTest -Pcase=generics` (also `generics_more`, `generics_sealed`, `generics_unsupported`) PASS; `./gradlew check :stdlib:checkStdlib` green (89 golden cases); `(cd rt && gofmt -l . && go vet ./... && go test ./...)` clean and ok; `:compiler:goast:test` (PrinterTest type parameter grouping) ok.
