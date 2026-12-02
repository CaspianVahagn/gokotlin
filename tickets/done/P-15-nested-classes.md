# P-15 · Nested classes (static nested, not `inner`)

| Field | Value |
|---|---|
| Stage / WP | S3 (plan), post-POC; P-14 follow-up (Q184) |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/dialect.md "Classes" (not-yet list), "Sealed classes"; plan §3.2 naming; docs/adr/0002-inheritance-lowering.md; Q184 |

## Goal
A class, data class, enum, interface or object declared inside a class or interface compiles, so `sealed class Lookup { class Found(val t: Todo) : Lookup(); data object Missing : Lookup() }` is idiomatic gokotlin.

## Scope
- in: nested (static) classes, interfaces, objects, data classes and enums inside classes, interfaces and objects, any depth; referenced as `Outer.Inner` from the same and other Kotlin packages
- in: Go naming of the nested type (e.g. `Outer_Inner` / exported `OuterInner`, a decision recorded in an ADR, next free number) and its uniqueness against top-level names; `toString` / `when` / `is` / sealed exhaustiveness unchanged
- in: the e2e `tests/e2e/gin_sqlite` uses a nested sealed hierarchy instead of top-level subclasses (workaround noted in P-14)
- out: `inner` classes (capture the outer instance; a later ticket), companion objects (exist, S3-03), `object X : SomeClass()` (P-16)

## Deliverables
- backend/frontend-bridge changes, ADR, golden cases (`nested_class`, `nested_sealed`, nested in another package via the e2e), `docs/dialect.md`

## Acceptance criteria
- [x] golden cases cover: nested class with constructor + method, nested data class, nested enum, nested interface, nested object, sealed class with nested subclasses in exhaustive `when`, two outers with a same-named nested class
- [x] an `inner class` is still a `.kt:line:col` diagnostic
- [x] `tests/e2e/gin_sqlite` uses `sealed class ... { class ... }`; `./gradlew e2eTest` green
- [x] Q184 dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: `NestedClassLowering` lifts nested classes to the file level behind their outer class; `GoNaming` names them by the outer chain (`LookupFound`); `ClassCodegen` reports `inner class` at the inner class position. Golden `nested_class`, `nested_sealed`, `nested_collision`; `classes_unsupported` and `DriverTest` now expect the inner-class diagnostic; e2e `gin_sqlite` `Lookup` is a sealed class with nested `Found`/`Missing`/`Failed` (`Missing` is a class, an object extending a sealed class is P-16). `docs/dialect.md` Classes updated.
- Deviations from ticket/spec (+ ADR link): ADR-0015; a nested class in a companion object stays unsupported
- Findings / open questions added to docs/open-questions.md: Q184 resolved
- Verification: `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` green; no existing golden .go changed
