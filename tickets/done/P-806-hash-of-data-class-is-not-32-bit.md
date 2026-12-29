# P-806 · `hashCode()` of a data class or value class is not cut to 32 bits

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | docs/dialect.md (width of `hashCode`), Q118 |

## Goal
The generated `hashCode()` gives the number that Kotlin gives, as the documentation promises.

## Scope
- in: `data class D(val a: Double, val b: Double)`: `D(1.0, 2.0).hashCode()` is 34327232512, while `(1.0 to 2.0).hashCode()` is -32505856, the value of the JVM: `result*31 + h` runs in 64 bits
- in: data classes, value classes with several properties, a user `hashCode` that calls `super` or a generated one, nested and generic ones
- in: first look for the reason in Q118 and the golden files; if it was decided, correct `docs/dialect.md` instead
- in: cost: maps with such keys and the size of the generated code, before and after
- out: a user's own `hashCode` with `31 * x + y` (P-794)

## Deliverables
- `compiler/backend` or `rt/hash.go`; goldens

## Acceptance criteria
- [x] Equal to the JVM for the cases above, normal and `--prod`
- [x] No slowdown beyond ±0.05 in goktmark and gokt-1brc
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found while checking value classes (2026-12-28).

## Completion note
- Date: 2026-12-29
- Reason: not a decision. Since S3-02 the backend emits the `hashCode` body of fir2ir as it is, `result = result*31 + h`; Kotlin's `Int` arithmetic is 64 bits wide here (D1), so the sum was never cut.
  `rt.HashCombine` of the same commit (used by `Pair`, `Triple`, collections) cuts every step. Q118 called the two "the same arithmetic, 32-bit", which was wrong. The golden `data_class_typed_members` (P-472) held such sums
  (`34409051351`), but it imports Go packages, so its `.out` came from the Go run. The two never "diverged": they were different from the first day.
- Summary: a generated `hashCode` ends with `return int(int32(result))`. One cut is enough: `+` and `*` in 64 bits have the low 32 bits of the same sum in 32 bits, whatever a component has above them.
  A single property is cut where its hash may be wide (a class of the program with its own `hashCode`, an interface, `Any`, a type parameter), not where `rt` or another generated `hashCode` gives
  it (`HashWidth`, codegen/TypedMembers.kt; the cut is in `IrToGo.returnOf`). In rt the hash of a map `Entry` and of a `Result` is cut too; pairs, lists, sets and maps were.
- A `hashCode` of the program keeps the 64 bits of `Int` (D1, P-794) and every path calls that same method, so equal values have equal hashes; what is built over it takes the low 32 bits.
- Changed goldens: only the `return` of generated `HashCode()` methods in the `.go` files; `data_class_typed_members.out`, five lines, checked with JVM Kotlin after replacing its Go types by `Long`, `UInt` and `Int`.
- Cost: one machine instruction per hash. Old / new time, median: maps and sets with data class keys 1.007 (fill), 0.996 (set), 0.945 (get; 0.981 with aligned functions, so mostly the placement of the
  code); `hashCode()` alone 0.90 to 0.92 (0.1 to 0.4 ns). goktmark 1.02, gokt-1brc 1.00 and 0.97; in both only the `HashCode` functions, which nobody calls, have other machine code. The machine was not idle.
- Verification: `goldenTest` 1208 passed; `goldenProdTest` 1193 passed, 15 skipped; tests of backend, driver and frontend-bridge, `checkStdlib`, `launcherCheck`, `go vet` and `go test` in `rt` green (goldens `data_class_hash_32_bit`, `value_class_hash_32_bit`, `rt` `TestHashWidth`); expected output from JVM Kotlin 2.5.0 (`-XXLanguage:+FullValueClasses` for
  value classes without `@JvmInline` or with several properties).
