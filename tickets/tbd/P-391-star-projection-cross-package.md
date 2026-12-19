# P-391 · Star projection of a generic class from another package: internal error (Q913)

| Field | Value |
|---|---|
| Stage / WP | pre-beta bug fix (found in P-198d) |
| Depends on | — |
| Route | major (TypeMapper, erased interfaces ADR-0021) |
| Spec | Q913 in `docs/open-questions.md` (added by P-198d); ADR-0021 (star projections, erased interface `XAny`); `TypeMapper.classType` |

## Goal
A program that star-projects a generic class of another Kotlin package (`fun f(b: lib.Box<*>)`) compiles: the erased interface is referenced with its package qualifier (`lib.BoxAny`).

## Scope
- in: every place that names the erased interface of a class from another package (parameter / property / result types, `is Box<*>`, casts, collections of `Box<*>`); today `TypeMapper.classType` throws `IllegalArgumentException: 'lib.BoxAny' is not a valid Go type name` (an internal error, not a diagnostic).
- out: library mode's demand of erased interfaces (P-198d, done).

## Acceptance criteria
- [ ] golden `star_projection_cross_package` (two packages, `.packages`, `.kt`, `.go`, `.out`), `go vet` clean, output equal to Kotlin semantics
- [ ] Q913 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [ ] Definition of Done (CLAUDE.md) satisfied
