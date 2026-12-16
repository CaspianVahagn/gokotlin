# P-334 · Interop and typing gaps: `write` on a Kotlin interface extending `io.Writer`, cast to a generic collection, function types with named parameters (MK-08, MK-19, MK-13)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | major (frontend / interop) |
| Spec | docs/dialect.md#calling-go-s5-07, S3-08 (casts) |

## Goal
Three Kotlin forms goktmark needed compile.

## Scope
- in:
  - MK-08: `w.write(p)` on `interface BufWriter : go.io.Writer` is "unsupported: call of write: no Go method"; through `val w: Writer = bw` it works.
  - MK-19: `pc.get(key) as ArrayList<X>` (from `Any?`) is unsupported (S3-08); a cast to a generic collection, unchecked as in Kotlin, to the Go instantiation.
  - MK-13: a lambda for a function type with named parameters (`typealias D = (next: X) -> X`) fails: "Type annotation class 'kotlin.ParameterName' of the inferred type is inaccessible".
- out: —

## Acceptance criteria
- [x] goldens `iface_extends_go_writer`, `cast_generic_collection`, `named_param_function_type` (new).
- [x] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-334, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note (2026-12-16)
- Summary:
  - MK-08: a call of a Go interface method through a Kotlin interface that extends it (`w.write(p)` of `w: BufWriter`, `interface BufWriter : Writer`, also `interface Deep : BufWriter`) inherits a fake override without a Go name of its own; `ClassCodegen.call` now resolves it through the overridden chain to the stub member (`GoImplements.stubFunction`) and emits the Go call `w.Write(p)` with the stub's `(n, error)` handling (`rt.Must`), exactly as through a `val w: Writer`. An exception of the implementer's `write` comes back as itself (golden catches it).
  - MK-19: `as` / `as?` / `as T?` and the smart cast after them to `List`, `Collection`, `MutableList` (`ArrayList`), `Map` / `MutableMap` (`HashMap`), `Set` / `MutableSet` with invariant concrete type arguments, from an `Any` / interface operand, are casts to the Go instantiation (`operatorTarget` accepts them for casts, not tests): `rt.As[*[]*Cell]`, `rt.AsOrNil[map[string]int]`, `rt.AsOrNilCast[...]`, `x.(map[string]int)` for the smart cast. `List` / `Collection` targets go through new `rt.AsList[E]` / `rt.AsListOrNil[E]` / `rt.AsListOrNilCast[E]` (rt/cast.go), which take the slice `[]E` of a read-only list and the box `*[]E` of a MutableList (a nil box is null). Another instantiation is a `ClassCastException` (`null` an NPE), as for other casts.
  - MK-13: `kotlin.ParameterName` (`@Target(TYPE) annotation class ParameterName(val name: String)`) added to `stdlib/src/kotlin/Annotation.kt`; the frontend puts it on inferred function types with named parameters. The Go func types carry no names (`map[string]func(Renderer) Renderer`).
- Deviations: none from the scope. Stricter than the JVM by design: a cast to a generic collection checks the Go instantiation (`listOf(1) as MutableList<Int>` and `as List<String>` throw at the cast), documented in dialect.md (Casts), Q807. Still reported: `is List<*>` (golden `casts_unsupported` unchanged), use-site projections, `Iterable` targets, casts between two collection types.
- Findings: Q806 (pre-existing, silently wrong: a null `List<E>?` / `Map<K, V>?` given to `Any?` is a typed nil, `a == null` is false), Q807 (strict instantiation check).
- goktmark (not edited): remove the MK-08 (`util/Util.kt` `writeBytes`), MK-19 (`extension/Table.kt`, `extension/Footnote.kt` holders) and MK-13 (`renderer/Renderer.kt` x3, `renderer/html/Html.kt`, `parser/Delimiter.kt`) workarounds, README rows, run `scripts/parity.sh`.
- Verification: `goldenTest -Pcase=iface_extends_go_writer` / `cast_generic_collection` / `named_param_function_type` (new) PASS; full `goldenTest` 563 passed, 0 failed (before the last change: the nullable smart cast `q?.size` after `q as MutableList<Cell>?`, re-verified with `cast_generic_collection`, `casts`, `casts_any_local`, `casts_cce`, `casts_unsupported`, `nullable_smart_cast_final_class`, `reified_casts` PASS); `:stdlib:checkStdlib` PASS; rt `gofmt -l`, `go vet`, `go test ./...` PASS (new `TestAsList`).
