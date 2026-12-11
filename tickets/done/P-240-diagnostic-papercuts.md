# P-240 · Diagnostic papercuts: embedded-field hint, same-named private classes, local-class cascade, `toString()` of a Go `Stringer`, `onTimeout`, the `_2` hint (GK-060, GK-061, GK-062, GK-069, GK-071, GK-091)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave 2 (genki `docs/gokotlin-findings.md`, verified on master after 0.6.1-alpha, 2026-12-11) |
| Depends on | — |
| Route | major |
| Spec | frontend-bridge diagnostics, `GoNames` clash warning, call mapping of Go types |

## Goal
Each listed diagnostic names the real cause and the fix; one is replaced by working code.

## Scope
- in: GK-091 (feature): `x.toString()` on a Go type that has `String() string` is `x.String()` (pointer and value receivers); without `String()`, the diagnostic names `fmt.sprint(x)`. GK-061: `Unresolved reference 'FileHeader'` on a bound Go type gets `(the embedded Go field FileHeader is 'fileHeader')`. GK-062: two `private class Dup` in two files of one package give `Cannot access 'class Dup': it is private in file`: either rename the second like file-private functions (`_2` + warning) or a diagnostic naming the clash (`Go packages share one namespace: private class Dup is also declared in P1.kt`); pick the cheaper correct one. GK-069: after `unsupported: local class Denied`, drop the follow-up errors for its uses (`call to main.gk069.Denied.<get-v> has no Go mapping`). GK-071: `Unresolved reference 'onTimeout'` inside `select` names `onAfter`. GK-060: the `_2` clash warning for a **public** function adds `or make it private` (a private function keeps its lowercase name and cannot clash; verified).
- out: `is List<*>` from `Any?` (GK-068, documented limitation, P-241).

## Acceptance criteria
- [x] a diagnostic test per item (frontend-bridge or CLI test), golden for GK-091 (`Buffer.toString()` and a value-receiver `time.Duration.toString()`)
- [x] no other diagnostic text changes
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
All six reproduced on master (`/tmp/gkv/a`, `/tmp/gkv/c`).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary:
  - GK-091 (feature): `x.toString()` of a Go type (the fake override of `Any.toString` in a stub class) is the type's `String() string` method: `IrToGo.goToString` + `GoCalls.stringMethod` / `stringCall` (declared stub member or one inherited from a stub interface; `recv` value / pointer / interface; no parameter, one `string` result, no `error`), called through `GoCalls.call`, so value receivers, promoted methods and nil checks are as for `x.string()`. Without one: `unsupported: call to go.bytes.Reader.toString has no Go mapping: the Go type bytes.Reader has no String() method; format it with go.fmt.sprint(x) (Go's default format)`. A dropped `String()` / `Error()` call is `_ = x.String()` (`IrToGo.discarded`; `go vet` unusedresult). Goldens `go_stringer_tostring` (`*bytes.Buffer`, `time.Duration`, `time.Time` value receiver on a struct, `fmt.Stringer`, statement position) and `go_stringer_tostring_unsupported`.
  - GK-061: `ImportDiagnostics.goMember`: an unresolved name on a class of a `go.*` package whose member (or a member of a Go supertype) has that `@GoName(name = ...)` gets `(the embedded Go field FileHeader is 'fileHeader')` / `(the Go field Progs is 'progs')` / `(the Go method Section is 'section()')`; "embedded" when another member has `via` = that name. Reads the FIR symbol provider and the annotations, no text.
  - GK-071: an unresolved `onTimeout` inside a call of `kotlin.select` (tree: the call's resolved callable id, the diagnostic's range) or on a `SelectScope` receiver gets `(use onAfter(d) { }, the Go time.After case: import gokotlin.concurrent.onAfter)` (the import from `LibraryNames.extensionPackagesOf`).
  - GK-062: new `frontend/PrivateClassClash.kt`: top-level classes / type aliases of one `ClassId` in two or more user files, one of them private, are an error at each declaration after the first, `Go packages share one namespace: private class Dup in p1.kt and private class Dup in p2.kt are one name in the package; rename one of them`, reported right after resolution (also when the frontend reports nothing). The frontend's consequences in those files are dropped: redeclaration / `NONE_APPLICABLE` naming the class, `INVISIBLE_REFERENCE` / `INAPPLICABLE_CANDIDATE` of it or its members, an unresolved member on it, a type mismatch naming it, and argument errors inside a call that resolved to its constructor or a member. Chose the diagnostic over a `_2` rename: FIR resolves a class by `ClassId` alone (not by file visibility as for functions), so a rename means rewriting the raw FIR of a file before resolution.
  - GK-069: `LocalClassUses` (backend/codegen) + `IrToGo.FileGen.problem`: a diagnostic whose element names a local class (its type, the class of a called member or constructor, a type operator target, a field's class, a receiver or IR-operator operand type) is not reported once that local class is reported, and one reported earlier (a function's return type before the class in its body) is withdrawn (`GoktDiagnostics.withdraw`). Local classes are matched by offsets + name (the inliner's copy of `run { class L }`). `GoktDiagnostics.reports` (monotonic, counts suppressed ones) replaces `diagnostics.all.size` in IrToGo's "did anything report?" checks, so a suppressed use does not turn into a generic `... (no Go translation)`.
  - GK-060: `IrToGo.reportRenames` appends ` or make it private` for a renamed top-level function or final class member that is not private, not an accessor / override / open member, and wanted an exported name.
  - Tests: `ImportDiagnosticsTest` (GK-061 with a stub mimic, GK-071), `PrivateClassClashTest` (GK-062: three frontend outcomes, public + private + typealias over three files, unrelated error kept, other packages / nested classes untouched), `DriverTest` (GK-060 incl. a check that the private versions keep `userDto` / `settings`; GK-069 incl. the inliner copy and an unrelated error kept). Goldens `go_name_hints_unsupported` (real `debug/elf` and `bytes` stubs, `select`), `private_class_clash_unsupported` (two files), `local_class_unsupported`.
  - Docs: `docs/dialect.md` (rename paragraph, naming table row for the clash, local classes, `select` "No onTimeout", Calling Go: `toString()` of a Go type and Go names in Kotlin); ADR-0001 internal API table (ImportDiagnostics row extended, PrivateClassClash row).
- Deviations from ticket/spec (+ ADR link): the GK-091 golden has no separate value-receiver-only case: `time.Duration` (named non-struct type, value receiver) and `time.Time` (struct, value receiver) are both in `go_stringer_tostring`. The `discarded` change (`_ = x.String()`) is needed for `go vet` of a dropped `toString()`; it also applies to a dropped `x.string()` / user `String()` call, which failed vet before. No ADR.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `mise exec -- ./gradlew :compiler:frontend-bridge:test` -> pass; `mise exec -- ./gradlew :compiler:backend:test :compiler:driver:test` -> pass; `mise exec -- ./gradlew goldenTest -Pcase=<c>` for `go_stringer_tostring`, `go_stringer_tostring_unsupported`, `go_name_hints_unsupported`, `private_class_clash_unsupported`, `local_class_unsupported`, `classes_unsupported`, `objects_anonymous_unsupported`, `objects_anonymous`, `name_clash_type_function`, `discarded_value`, `go_bytes_string`, `go_named_int`, `default_tostring`, `go_iface_writer`, `concurrent_select` -> pass. Full gate left to the sentinel.
