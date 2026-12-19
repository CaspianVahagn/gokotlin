# P-198b · Library header emission from FIR with Go names

| Field | Value |
|---|---|
| Stage / WP | P-198 (ADR-0045 B') |
| Depends on | P-198a |
| Route | major |
| Spec | ADR-0045 amendment "Amended for P-198 (2026-12-14)"; docs/research/2026-12-p198-header-spike.md (Q1 table, prototype gaps) |

## Goal
A library compile writes a header `.kt` that a consumer's frontend accepts in place of the library's sources and that names every Go declaration.

## Scope
- in: header writer in `frontend-bridge` (FIR decides; source ranges for `inline` bodies and defaults, nothing chosen by text scanning); everything in the spike's Q1 table, including the prototype gaps: Go-name annotation per declaration (from `GoNaming` of the library's backend run), field vs accessor shape, inferred types with type-alias abbreviations and type annotations (`@GoNamedType`), private declarations reached from a default, non-public sealed subclasses, `internal` with a marker; deterministic output.
- out: reading the header on the consumer side (P-198c); library mode and helpers (P-198d); cache (P-198e).

## Acceptance criteria
- [x] golden cases: header of a library covering every Q1 row (sealed with internal subclass, private default, accessor property, inferred `@GoNamedType` type, overloads with mangled names, clash-numbered names)
- [x] genki's library header is accepted by the frontend of `app/` without errors
- [x] new Kotlin internals named in ADR-0001
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-19)
- Summary: the frontend drafts the header from FIR after a successful resolve and before fir2ir (fir2ir cleans the FIR bodies): `HeaderWriter.draft` (`compiler/frontend-bridge/.../LibraryHeader.kt`) computes the keep set as a fixpoint over FIR declarations and resolved references (non-private roots; private declarations named by defaults, `inline` bodies, signatures, annotations, type aliases, enum entry arguments; every direct sealed subclass), cuts the text along light-tree nodes (bodies, initialisers, delegates, `init` blocks, dropped declarations and imports of only dropped ones), writes inferred types out (`TypeText`: abbreviation, custom type annotations, function types, `T & Any`; an unspellable type is the error `LIBRARY_HEADER`) and leaves a slot per declaration. `HeaderWriter.finish` ties the slots to IR via `FirMetadataSource`. The driver (`Driver.compile(header = HeaderRequest(sources, base, outDir))`) fills the slots after `IrToGo.generate` with `IrToGo.headerNames` (`GoNaming.headerNames`, `erased`, P-230 helpers recorded in `GoktContext.defaultHelpers`) and writes `<outDir>/<path below base>`. Format: `@file:gokotlin.internal.GoHeader` plus `@gokotlin.internal.GoHeaderNames("role=Name", ...)` per declaration (`stdlib/src/gokotlin/HeaderNames.kt`); roles and a sample in ADR-0045 "Amended in P-198b". The Go output does not change with a header request.
- Golden runner: `<case>.header` lists library sources; each header is compared with `<source>.header` (`Lib.kt.header`, `-PupdateGolden` writes it) and the case's other sources must analyse with the headers as stubs (FailKind `HEADER`); spec 07 table and flowchart updated.
- Goldens: `header_library` (sealed with internal and private subclasses, private default and the private declarations it names, private class reached through a private value's type, overloads `Show_Int`/`Show_String`, clashes `Data_2`/`tone_2`/`empty_2`, inline + `@PublishedApi`, internal, const, accessor and lateinit properties, `@Throws`, interface bodies, open class, enum with entry body, data class, object, companion, generic member, extension, type alias abbreviation `lib.Handler`, inferred `@GoNamedType` alias `go.text.template.FuncMap` also inside `List<...>`); `header_cuts` (chains through a private inline function, private constructor and private type alias from defaults, Unit expression body, `where`, vararg, `by lazy`, private setter with body, extension property, getter with its own type, annotation naming a private const, member default naming private members, nested sealed subclasses, value class, `fun interface`, annotation class, nested class, `@GoName`, reified inline).
- Genki check (frozen copy `/tmp/p198a/genki`, throwaway cli test, deleted): `app/` compiled from its `request.json` with a header request for the 84 library files: `gen/` byte-identical to the compile without a request; `FrontendBridge.analyze(app sources, stubs + 84 header files)` has no errors; the 84 header files alone analyse without errors. Header 4656 lines for 11258 source lines, 1401 `@GoHeaderNames`.
- Deviations: none from the ACs. Beyond the brief: imports that name only dropped declarations are cut (a file importing its own private declaration would not analyse); `@GoOverloads` variants are not recorded (Go-only API, ADR); a header request with `@file:GoBuild` files is refused with an error (P-198f). No user-visible change: no CHANGELOG entry, no dialect or docs-site change.
- Findings added: Q905 (fully qualified type names shadowable), Q906 (demand-driven names in the header: input for P-198c/d), Q907 (pre-existing: P-230 helper of a default calling a private inline function fails).
- Verification: `./gradlew goldenTest -Pcase=header_library` / `-Pcase=header_cuts` PASS (twice each, byte-identical headers); existing `default_arg_private_cross_package`, `default_arg_private_cross_package_unsupported`, `open_class_private_other_instance`, `go_iface_packages`, `collection_fusion_inline`, `when_is_var_subject_assign` PASS (unchanged Go); `:compiler:frontend-bridge:test` (incl. new `LibraryHeaderTest`, 6 tests), `:compiler:backend:test`, `:compiler:driver:test`, `:tests:runner:test` green; generated Go gofmt/vet clean (runner stages).
