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
- [ ] golden cases cover: nested class with constructor + method, nested data class, nested enum, nested interface, nested object, sealed class with nested subclasses in exhaustive `when`, two outers with a same-named nested class
- [ ] an `inner class` is still a `.kt:line:col` diagnostic
- [ ] `tests/e2e/gin_sqlite` uses `sealed class ... { class ... }`; `./gradlew e2eTest` green
- [ ] Q184 dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
