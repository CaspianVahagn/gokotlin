# P-122 · `List<Double>` widened to `List<Double?>` panics at run time

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by koktbench (gokotlin weather API), Q478 |
| Depends on | — |
| Route | scout |
| Spec | ADR-0021 (`rt.WidenList`), Q88, Q212 |

## Goal
Passing a `List<T>` of a Go value type (`Double`, `Int`, `Long`, `Boolean`, `String`, ...) where `List<T?>` is expected produces correct Go (a `[]*T` built from the values) or a `GoktDiagnostic`, never a run-time panic.

## Scope
- in: the widening `List<T>` -> `List<T?>` for primitive / value element types (argument, assignment, return, data class field, `MutableList` snapshot semantics as in ADR-0021); a check of the same case for `Set` / `Map` values (Q212: report if not supported, do not panic)
- out: widening between class hierarchies (already handled by P-17)

## Acceptance criteria
- [ ] golden `widen_nullable_primitive_list`: `fun total(xs: List<Double?>) = xs.size` called with `listOf(1.0).mapIndexed { i, _ -> i + 0.5 }`, plus `Int`, `String` and a data class field of type `List<Double?>`; prints the expected output, no panic
- [ ] generated Go readable (a small loop or an `rt` helper with a concrete conversion, not `WidenList[*float64]` over `any`)
- [ ] unsupported combinations (Set/Map) are a `GoktDiagnostic` with `.kt:line:col`
- [ ] Q478 resolved; Definition of Done (CLAUDE.md) satisfied

## Notes
Repro (gokt v0.2.0-alpha.8): `Exception in thread "main" ClassCastException: interface conversion: interface {} is float64, not *float64` from `rt.WidenList` (`rt/tuples.go`). The cause: `WidenList[T]` type-asserts each element to the target type, which fails for value -> pointer. koktbench workaround: `mapIndexed<String, Double?> { ... }`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: A list of a Go value type used as a list of its nullable type (`List<Double>` as `List<Double?>`, argument, assignment, return, data class field) is `rt.PtrList(xs)` (new, a copy of the values' addresses) instead of `rt.WidenList[*float64]` (IrToGo: `valueToPtrList`, in `listWiden` and `convertGo`). A `Map` whose Go map type differs is a GoktDiagnostic (`mapWidens`); a nullable `Set` element is already one. Goldens widen_nullable_primitive_list / _set / _map; rt TestPtrList. Q478 resolved.
- Deviations from ticket/spec (+ ADR link): none (no ADR; ADR-0021 widening rules unchanged for reference types)
- Findings / open questions added to docs/open-questions.md: none new
- Verification: `./gradlew build goldenTest` (all golden cases green), `./gradlew check`, `(cd rt && go vet ./... && go test ./...)`
