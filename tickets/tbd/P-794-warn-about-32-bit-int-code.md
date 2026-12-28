# P-794 · A warning for code that relies on a 32-bit `Int`

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | major |
| Spec | docs/dialect.md D1, Q38 |

## Goal
Code copied from JVM Kotlin that needs the overflow of a 32-bit `Int` (hashes, checksums, random generators) is reported instead of silently giving another number.

## Scope
- in: `h = h * 31 + c.code` in a loop: an `Int` variable multiplied into itself; `x shl n` / `shr` / `ushr` of an `Int` with a constant count of 32 or more
- in: also look at `Int.MAX_VALUE + 1`, `xor` with `ushr` mixes, and `Int` constants such as `0x9E3779B9`; include a pattern only if it is nearly always meant as 32 bit
- in: count the hits on the goldens, the launcher, genki and the nine showcase projects first; a factorial or a power is a false alarm and must stay silent or be rare
- in: the message names a way out that works, and `@Suppress` silences it
- out: a change of D1; a 32-bit `Int` type

## Deliverables
- the check in the compiler, found through IR (never source text)
- diagnostic tests, `docs/dialect.md`, guide and agent reference

## Acceptance criteria
- [ ] `fun hash(s: String): Int { var h = 0; for (c in s) h = h * 31 + c.code; return h }` and `1 shl 33` are reported at `.kt:line:col`
- [ ] The number of hits in the projects above is in the note, each judged as right or false
- [ ] The way out in the message gives the number of the JVM (compare-jvm)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- Checked with 0.21.0-alpha: `hash("hello world, hello")` is 8198082932389876890, `"hello world, hello".hashCode()` is -531983206 as on the JVM; `1 shl 33` is 8589934592 (JVM: 2).

## Completion note
