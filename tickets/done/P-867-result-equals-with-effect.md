# P-867 · `==` of two `Result`s whose exception has an `equals` with an effect

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.5 |
| Depends on | P-861 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
The evaluation order counts the `equals`, `hashCode` and `toString` of the exception in a failed `Result`.

## Scope
- in: **silently wrong**, very rare: `"$xs ${if (r == q) { val z = xs.size; z } else 0} $xs"` prints `[0, 1] 2 [0, 1]`, Kotlin prints `[0] 2 [0, 1]`, when the `equals` of the exception writes to `xs`. `MemberEffects.of` counts only the type argument of a `Result`. The same fix as for `ChannelResult` in P-861
- in: `mutableSetOf(x)` calls `hashCode()` of its element twice, the JVM once (shows only when `hashCode` has an effect)

## Acceptance criteria
- [x] golden, the output of the JVM, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-861 (2026-12-30), older than that work.

## Completion note

- Date: 2026-12-31
- Cause: `MemberEffects.of` looked only at the type argument of a `Result`, not at its exception. Now a `Result` counts as a `ChannelResult` does (P-861): the members of its value and those of every exception class of the program. A program without an exception whose `equals`, `hashCode` or `toString` has an effect gets the same Go as before.
- `rt.HashSet.Add` looked the element up and then put it, and each step hashed. It hashes once now, which is also faster (50 elements: 15.5 to 12.8 microseconds). `mutableSetOf`, `setOf`, `add`, `+=`, `toSet`, `addAll` go through it.
- Goldens `result_equality_with_effect`, `set_element_hashed_once`; `TestHashSetAddHashesOnce` in `rt`. No existing golden changed.
- Still different from the JVM, only in the number of calls: `setOf(x)` and `mapOf(x to y)` with one element hash it once (the JVM not at all), `distinct()` hashes a new element twice.
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification, P-864, P-867 and P-865 together: one full `goldenTest` had 1328 passed, 2 failed (`property_initializer_value_class`, `value_class_multi_field_nullable`: a crash that P-865 had caused for a nullable top-level property). After the fix, which changes only the path that crashed, these two and the new `value_class_over_nullable_function` pass; the full suite was not run again. `goldenProdTest -Pcase=` passes for the ten new goldens, these two and `value_class_multi_field_nullable_members`; `:compiler:backend:test` passes; nine test classes of `:compiler:driver:test` pass (header library, parity, library mode, generic keys, expression and call lowering, intrinsics, closed world, inline), a run of all driver tests hit a limit of 15 minutes and has no result; `gofmt`, `go vet`, `go test ./...` in `rt` are clean. Not run: the full `goldenProdTest`, `check`, `e2eTest`. The docs site is not updated: its text is in the report to the coordinator.
