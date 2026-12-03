# P-17 · Generics representation gaps (from P-09)

| Field | Value |
|---|---|
| Stage / WP | S3 (plan), post-POC; split from P-09 on 2026-12-02 |
| Depends on | R-01, P-09 |
| Route | research → scout |
| Spec | docs/open-questions.md Q47 Q88 Q112 Q113 Q115 Q124 Q128; docs/adr/0004 (collections) |

## Goal
Decide (ADR) and implement how variance, nullable type arguments, star projections and `Iterable` values map to Go.

## Scope
- in: Q47 function-type variance / nullable function types / adapted callable references; Q88 `List<Circle>` as `List<Shape>`; Q112 `T?` with a non-nullable type argument; Q113 `Box<*>` member access and `is`; Q115 Go names of generic extensions; Q124 a class as an `Iterable<T>` value; Q128 arity-first constructor mangling
- out: Go generics in interop (P-19)

## Owner decisions (2026-12-03)
Guiding principle: **convert at the boundary**; Go types stay concrete and idiomatic, no uniform `any` representation.
- Q88: a `List<Circle>` used as `List<Shape>` is a copy into the target slice type, emitted only where the frontend widens (read-only `List`; a later change of the source `MutableList` is not seen by the copy: document).
- Q47: widening of function types is an adapter closure at the boundary; `(() -> Unit)?` is a nilable Go `func`. Reflection (`f.name`, `KFunction`) is **not a goal** (owner: it brings a load of other problems); keep it a diagnostic.
- Q124: `rt.Iterable[T]` Go interface; a class implements it, a list is wrapped where it is passed as an `Iterable`.
- Q112: `rt.Opt[T]` (value + present flag) for `T?` positions inside generic declarations only; non-generic nullable types unchanged.
- Q113: a non-generic erased interface per generic class (members with `any` in the `T` positions), generated only when a program uses `Box<*>` / `Box<out X>`; `is Box<*>` works, `is Box<Int>` stays impossible (as on the JVM).
- Q115: generic extensions are named `List_second`; receiver type mangling only on a real clash.
- Q128: constructor overloads mangle by arity first (`NewMid_2`), by type only on a tie.

## Acceptance criteria
- [x] ADR with the chosen representations (research first; list the rejected options): docs/adr/0021-generics-representation-p17.md
- [x] golden case per Q, or a diagnostic case where the ADR keeps a limit (Q47 Q88 Q112 Q113 Q115 Q124 Q128)
- [x] the Q rows dispositioned; Definition of Done (CLAUDE.md) satisfied (parts 1 and 2)

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note (part 1: Q47 Q88 Q113 Q115 Q124 Q128, part 2: Q112, Q113 rest, safe-call dead code)
- Date: 2026-12-03
- Summary:
  - Q88: `IrToGo.exprAs` copies a list into the target slice type (`rt.WidenList`, rt/collections.go) where the Go slice types differ.
  - Q47: a widened function type is an adapter closure (`funcWiden`); `(() -> Unit)?` is a nilable `func` (`FuncTypes`, `TypeMapper.isNilable`).
  - Q124: `Iterable<T>` is `rt.Iterable[T]` (rt/iterator.go, `SliceIterable`, `IterableOrNil`); `for` over an Iterable value is an iterator loop (`ForLoopsLowering`).
  - Q113: `Box<*>` of a generic final class is the generated interface `BoxAny` with `<Member>Any` methods on the struct (`codegen/ErasedClasses`, `ClassCodegen.erasedInterface`, `rt.Erase`).
  - Q115 / Q128: `GoNames` names an extension after the receiver's class only, and constructor overloads by arity (`NewMid_2`), by type only on a tie.
  - ADR-0021, ADR-0003 / ADR-0004 pointers, docs/dialect.md, open-questions dispositions.
- Deviations from ticket/spec (+ ADR link): Q112 (`rt.Opt[T]`) is not implemented; it is decided in ADR-0021 and scoped in Q212 for part 2. `Box<out X>` (X other than `Any?`) and open / sealed generic classes stay erased to `any` (ADR-0021).
- Findings / open questions added to docs/open-questions.md: Q212
- Verification: `./gradlew check :cli:test e2eTest` and `(cd rt && gofmt -l . && go vet ./... && go test ./...)`: see the scout report of the session.

### Part 2 (2026-12-03)
- Q112: `rt.Opt[T]` (rt/opt.go) for a whole-type `T?` of a generic declaration: `TypeMapper.isOpt` / `typeParameterType`, boundary conversions `toOpt` / `argAs` / `optResult` in `IrToGo`, smart cast, `!!`, `?:`, templates, `Equals` / `HashCode` through rt. Golden `generic_nullable_t`. A type parameter also used as `T?` inside another type keeps the legacy form (ADR-0021, Q212).
- Q113 rest: `BoxAny` for open, abstract and sealed generic classes (methods on the struct and on the class interface, called on `self`) and for `Box<out X>` (`rt.Widen` at the call site); golden `star_projection` extended. `Box<in X>` and generic interfaces stay erased (Q212).
- Dead code: the empty `then` of `if x == nil { } else { f() }` is now `if x != nil { f() }` (`IrToGo.whenStmt`, `negated`); four goldens changed.
- Existing goldens changed in part 2: `generics_more.go` (`FirstNonNull` takes / returns `rt.Opt[T]`), `nullability.go`, `nullable_collections.go`, `nullable_collections_more.go`, `function_type_widening.go` (safe call), `generics.go`, `generics_stdlib.go`, `star_projection.go` (regenerated); `generics_unsupported.kt` / `.err` (the old `Opt<Int>` diagnostic now needs `List<T?>`; `Box<in Fixed>`).
- Verification: `./gradlew check :cli:test e2eTest` (207 golden, 5 e2e) and `(cd rt && gofmt -l . && go vet ./... && go test ./...)`: pass.
