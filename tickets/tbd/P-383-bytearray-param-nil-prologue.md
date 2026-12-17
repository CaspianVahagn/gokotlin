# P-383 · Non-null `ByteArray` parameters: drop or shrink the `if p == nil { p = []int8{} }` prologue (P-368 cause 9, measure first)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, P-368 owner decision) |
| Depends on | owner decision |
| Route | research -> major |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 9, "Owner decisions"), ADR-0019 (nil collections) |

## Goal
A non-null `ByteArray` (and other slice) parameter costs no prologue where Kotlin code can never pass null, keeping the guarantee for values that come from Go.

## Scope
- in: measure first (inline cost added to small functions like `textWriter.Write_`, `renderText`; `-gcflags=-m=2` before / after on goktmark; bench A B B A). Then the decision: keep the prologue only on exported functions and Go-facing bridges (where Go may pass nil), drop it for unexported / Kotlin-only callers, or make nil and empty indistinguishable for read-only uses (ADR-0019 says what null means for a collection).
- out: nullable `ByteArray?` (unchanged).

## Acceptance criteria
- [ ] measurement in the completion note; close as won't fix (CHANGELOG) if the gain is not measurable.
- [ ] otherwise: owner decision recorded (ADR-0019 amendment), golden `bytearray_param_prologue`, exported functions keep the guarantee.
- [ ] Definition of Done (CLAUDE.md) satisfied.
