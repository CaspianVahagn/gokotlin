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
- [x] golden `star_projection_cross_package` (two packages, `.packages`, `.kt`, `.go`, `.out`), `go vet` clean, output equal to Kotlin semantics
- [x] Q913 moved to `docs/close_questions.md`, CHANGELOG `### Fixed`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-19)
- Summary: `TypeMapper.classType` named the erased interface of a star-projected generic class `GoType.Named(null, name + "Any")`; for a class of another Go package `name` is already the qualified `lib.Box` (GoNaming registers the import), so the dotted string was rejected as a Go identifier. It is `QualifiedName.type(name + ERASED_SUFFIX)` now: `lib.BoxAny`, in every use that goes through the type mapping (parameters, properties, results, `is` / `as` / `as?`, `when` type switches, collection elements). Declarations of the interface (ClassCodegen) and the header role `erased=` (IrToGo) were already package-local and unchanged; the program against a header takes the qualified name the same way.
- Q912 covered too (cheap): golden `header_consumer` star-projects `lib.Box` in the program and calls `describeBox(b: Box<*>)` (`.demand` gains `library erasedInterface lib.Box`, program Go against the header identical to A); `HeaderLibraryRoundTripTest` demands `lib.Box` for a class only the program star-projects, library mode generates `BoxAny`, its header has `erased=BoxAny`, program vets and runs; `LibraryDemandTest` has the demand and the missing-`erased` error; `LibraryModeTest`'s A twin now includes the erased interface (A == library mode).
- Deviations: none. ADR-0045 "Known limits" (two paragraphs) updated to say Q913 / Q912 are fixed. The docs site (`../gokotlinDocs` `guide/generics.mdx`, row `Box<*>`) was not edited (outside the work copy): suggested wording "a generated interface `BoxAny` in the class's package (`lib.BoxAny` from another package)".
- Findings added: Q925 (`(3 as Any) as? Circle` is `3.(*Circle)`, go vet fails; pre-existing, one package, unrelated to star projections).
- Verification: `goldenTest -Pcase=` star_projection_cross_package, star_projection, star_projection_unsupported, box_into_comparable_star, type_test_of_comparable_star, ext_star_imports_together, header_consumer, header_consumer_classes, header_consumer_differences, library_mode_demand, library_mode_empty, library_mode_demand_unknown, header_library, protected_cross_package: all PASS; `:compiler:backend:test :compiler:driver:test :tests:runner:test` green (driver 272, 2 skipped); LibraryModeTest / LibraryDemandTest / HeaderLibraryRoundTripTest re-run after the last edits: green.
