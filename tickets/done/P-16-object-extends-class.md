# P-16 · `object` (and `data object`) that extends a class

| Field | Value |
|---|---|
| Stage / WP | S3 (plan), post-POC; P-14 follow-up (Q185), S3-06 follow-up |
| Depends on | R-01; P-15 recommended first (nested sealed subclasses are the main use) |
| Route | scout |
| Spec | docs/adr/0002-inheritance-lowering.md; docs/dialect.md "Objects", "Sealed classes"; Q185 |

## Goal
`object None : Result()` and `data object Missing : Lookup()` compile: an object can extend an open, abstract or sealed class, with super-constructor arguments, overrides and `super` calls, following ADR-0002.

## Scope
- in: `object` / `data object` with a class supertype (plus interfaces), constructor arguments to the superclass, overriding open/abstract members, `super.m()`, use in exhaustive `when` / `is` (including across Kotlin packages together with the P-14 D2 rule: exported object types)
- in: `data object` `toString` (its name) and equality (singleton)
- in: Q188 (P-15 review): `GoNaming.marker` uses the final, clash-suffixed Go type name (`isBoxItem_2`), so an open nested `Box.Item` and an open top-level `BoxItem` do not share a marker
- out: anonymous `object : Class()` (exists, S3-26), companion objects that extend a class (a later ticket if needed)

## Acceptance criteria
- [x] golden cases: object extending an abstract class with an override and a `super` call; `data object` in a sealed class `when`; object extending an open class with constructor args
- [x] `tests/e2e/gin_sqlite` uses a `data object` for the not-found case (after P-15 / P-14 D2); `./gradlew e2eTest` green
- [x] golden case for Q188: open top-level `BoxItem` and open nested `Box.Item`, each with a subclass; `is` tells them apart
- [x] Q185 dispositioned; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: removed the `object ... extends a class` rejection in `ClassCodegen.supported`; an object is the final subclass of ADR-0002 (embedded base struct, `initShape` call, `self` set) plus the singleton accessor. `WhenLowering.typeTests` ignores the generated `equals` of a `data object`; `DataClassLowering.dropObjectIdentity` drops that generated `equals` (identity comparison, no dead type-test code), keeping `toString` and the constant `hashCode`. Q188: `GoNaming.marker` uses the final Go type name. Goldens `object_extends_class`, `data_object_sealed`, `nested_marker_clash`; the two diagnostic goldens `objects_unsupported` / `inheritance_unsupported` lost their now-supported `object : Base()` case. e2e gin_sqlite uses `data object Missing : Lookup()` across packages (`model` vs `store` / `web`).
- Deviations from ticket/spec (+ ADR link): none; no new ADR (ADR-0002 lowering applies unchanged).
- Findings / open questions added to docs/open-questions.md: Q185 and Q188 resolved; none new.
- Verification: `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` green (153 golden, 5 e2e); `git status tests/golden` shows no modified existing `.go`.
