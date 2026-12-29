# P-822 · `u.indices` of a `String` in a `var` is refused with a wrong message

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 or later |
| Depends on | P-814 |
| Route | major |
| Spec | docs/dialect.md (ranges) |

## Goal
`indices` of a `String` held in a `var` works at a call, as it does for a `val`.

```kotlin
fun main() { var u = "ab"; u += "c"; println(u.indices.fold(0) { a, x -> a + x + 1 }) } // JVM 6
```

Today: ``unsupported: operator `rangeTo` is not supported on `Int` and `Int`: this range is used as a value ...``. The program has no such range.

## Scope
- in: a `var`, a property, a call as the receiver of `indices`; the receiver is read once and before the other arguments (P-814)

## Acceptance criteria
- [x] Golden, same output as the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-814 (2026-12-29); the same with 0.22.0-alpha.

## Completion note

- Date: 2026-12-29
- Cause: `String.indices` was the only `indices` declared `inline` (since P-500; that gave `s.substring(t.indices)` a range with two bounds). After inlining, the receiver of a `var`, a property or a call is a temporary in a block (`val tmp0 = u; 0..tmp0.length - 1`), which no pass reads as a range.
- Summary: it is an ordinary getter again, as for a list or an array, so the passes see `<get-indices>` wherever it stands (`RangeShapes`). The functions that take two bounds from the call (`substring`, `slice`, `sliceArray`, `removeRange`, `replaceRange`, `asSequence`) read the `indices` themselves with `boundsAtCall` in `LowerUtil.kt`; so they also take the `indices` of a list or an array.
- Golden: `string_indices_of_var`, output from JVM Kotlin 2.5.0. Changed: `string_indices_trim_predicate.go` and `string_text_functions.go`, where the loop over a constant or `val` string is `for i := 0; i < _t1; i++` with `_t1 := len(s)` (was `i <= _t1` with `len(s) - 1`), the form that `docs/dialect.md` states; and `nullable_range.go`, the same loop over `s?.indices`, and its reversed form (`_t4 := len(_t3) - 1; for i := _t4; ...`), which is now what a list gives.
- Deviations: none.
- Verification: full `goldenTest`, for P-812, P-821 and P-822 together: 1255 passed, 2 failed (the goldens `nullable_range` and `sequence_with_index`, explained in P-822 and P-812; made again, both pass); full `goldenProdTest` 1242 passed, 0 failed, 15 skipped (export and library cases); `:compiler:backend:test` 53, `:compiler:driver:test` 345 (2 skipped) and `:compiler:frontend-bridge:test` 98, 0 failed; `:stdlib:checkStdlib` passed; in `rt` `gofmt`, `go vet` and `go test ./...`. Not run: `e2eTest`, `launcherCheck`, the sample projects, a benchmark. The docs-site text is in the report. Probes compared with JVM Kotlin 2.5.0, normal and `--prod`: about 120 lines of output, among them every stdlib function that takes a range.
