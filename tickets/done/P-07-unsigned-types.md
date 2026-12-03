# P-07 · Unsigned integer types

| Field | Value |
|---|---|
| Stage / WP | S1 / S5 (plan) |
| Depends on | R-01 |
| Route | scout |
| Spec | docs/open-questions.md (Q40 Q155) |

## Goal
Add `UByte`, `UShort`, `UInt`, `ULong` to the stdlib and map Go unsigned types in the stubs without loss.

## Acceptance criteria
- [x] `UByte`, `UShort`, `UInt`, `ULong` in the stdlib (`stdlib/src/kotlin/Unsigned.kt`, `UIntRange` / `ULongRange` in `ranges/Ranges.kt`): literals, wrapping arithmetic, unsigned division, comparison, shifts, bit operations, conversions, `toString` and templates, `MAX_VALUE` / `MIN_VALUE`, ranges; golden cases `unsigned_basics`, `unsigned_more`
- [x] stub mapping of the Go unsigned types (Q155): `uint`/`uint32` -> `UInt`, `uint8`/`byte` -> `UByte`, `uint16` -> `UShort`, `uint64`/`uintptr` -> `ULong`, `[]byte` stays `List<Byte>`; ADR-0009 amendment; golden `go_unsigned`
- [x] Q40 and Q155 dispositioned; `docs/dialect.md`; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-03
- Summary: **Stdlib:** `Unsigned.kt` (bodyless members like the signed primitives, all Kotlin overloads incl. promotion `UByte + UByte` = `UInt`), conversions `toUByte` .. `toULong` on all numeric types, `UIntIterator` / `ULongIterator`, `UIntRange` / `ULongRange` shells with `until` / `downTo` / `step` / `reversed`. **Backend:** `Operators` (`UNSIGNED`, conversions, hash, unsigned width promotion for `compareTo` / comparisons, `shl` / `shr` of `UInt` / `ULong`, `Double.toUInt()` via `rt.DoubleToULong`), `IrToGo.const` (an unsigned literal is the IR constant of the signed type of its width: `200u` is the Byte -56, printed unsigned), folded constant conversions and wrapped constant arithmetic (`ULong.MAX_VALUE + 1uL`), `Templates` (`strconv.FormatUint`), `IrKit.cmp` (comparison of unsigned values for the loop and range lowerings), `ForLoopsLowering` (unsigned counting loops, a `downTo` loop that could pass 0 is guarded). **rt:** `HashUInt`, `HashULong`, `HashCode` of the unsigned kinds, `DoubleToULong`. **Stubs (Q155):** `stubgen/TypeMapper` + `PackageStub` as in the ADR-0009 amendment. **Decision:** `UInt` is Go's `uint`, 64 bit like `Int` (D1, D3), so it wraps at 2^64 and `UInt.MAX_VALUE` is 2^64-1, documented in dialect.md; D3 gets `UShort` -> `uint16`. A lone Go `byte` is `UByte`, a `[]byte` stays `List<Byte>`.
- Deviations from ticket/spec (+ ADR link): `UInt` is 64 bit (follows D3 / D1, not the JVM's 32 bit); `UShort` added to D3; [ADR-0009](../../docs/adr/0009-go-binding-stubs.md) amendment (no new ADR).
- Findings / open questions added to docs/open-questions.md: Q213
- Verification: `./gradlew check :cli:test e2eTest` green; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` green. Changed existing goldens: `go_bytes_string` (`.kt`, `.go`, `.out`: unsigned arguments, `reverse8(1u)` prints 128 not -128), `go_unsupported` (`.kt` only: `mul32(3u, 4u)`; the `.err` is unchanged). New goldens: `unsigned_basics`, `unsigned_more`, `go_unsigned`.

