# P-74 · Comparison and bit operations on named Go integer types

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling; follow-up of P-60, P-64, P-65, P-66, P-68) |
| Depends on | P-64 |
| Route | scout |
| Spec | docs/dialect.md (Calling Go); docs/adr/0009-go-binding-stubs.md (amendment of 2026-12-04) |

## Goal
`d > time.Second`, `mode or ModeDir`, `mode and ModePerm` work on values of `Duration` / `FileMode` (Q380).

## Scope
- in: the stub of named integer types (`compareTo`, `or`, `and`, `xor`, `inv`, `shl`, `shr`) and the codegen as the Go operators
- out: conversions between two named types

## Acceptance criteria
- [ ] golden `go_named_int_ops` compiles and runs; the Go is the plain operator
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by P-64 (Q380).

## Completion note
- Date: 2026-12-04
- Summary: the stub of a named Go integer type gets `compareTo`, infix `or` / `and` / `xor`, `inv()`, infix `shl` / `shr` (`PackageStub.integerConversions`). `GoCalls.integerMember` emits the Go operator (`^x` for `inv()`, the shift count is not converted, an explicit `compareTo` call is a diagnostic); `IrToGo` turns `less(compareTo(a, b), 0)` of such a stub into `a < b`. Golden `go_named_int_ops`.
- Deviations from ticket/spec (+ ADR link): none; ADR-0009 amendment and docs/dialect.md updated. `BindingCache.DATA_REVISION` unchanged (stub data not changed).
- Also: the numbers in the named-integer members are written `kotlin.Int` / `kotlin.Long` (constructors, `toInt`, `toLong`, `times`, `div`, the new members); a bare `Int` resolved to the Go class in a package with a type `Int` (`math/big`). Unit test in `StubGeneratorTest`.
- Findings / open questions added to docs/open-questions.md: Q380 resolved.
- Verification: `./gradlew goldenTest -Pcase=go_named_int_ops` pass; full gate see below.
