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
- [x] `fun hash(s: String): Int { var h = 0; for (c in s) h = h * 31 + c.code; return h }` and `1 shl 33` are reported at `.kt:line:col`
- [x] The number of hits in the projects above is in the note, each judged as right or false
- [x] The way out in the message gives the number of the JVM (compare-jvm)
- [x] Definition of Done (CLAUDE.md) satisfied (open: docs site, full gate)

## Notes
- Source: the viability review of 0.21.0-alpha (owner, 2026-12-28).
- Checked with 0.21.0-alpha: `hash("hello world, hello")` is 8198082932389876890, `"hello world, hello".hashCode()` is -531983206 as on the JVM; `1 shl 33` is 8589934592 (JVM: 2).

## Completion note
- Date: 2026-12-29
- Summary: the warning `INT_HAS_64_BITS`, a checker over the resolved tree of the user's files (`IntWidth.kt` in frontend-bridge, run by `UserCheckers`), so `@Suppress` works. No generated code changes.
- Reported: a variable multiplied by the factor of a hash in a loop, a lambda, a `fold`, or as a member or top-level variable (`h * 31 + c`, `h *= 16777619`, `(h shl 5) + h + c`); an `Int` times an odd
  constant of 2^24 or more; `h xor (h ushr 16)` / `x xor (x shl 13)`; rotations whose counts are 32 together; `(v xor (v ushr 32)).toInt()` of a `Long`; a constant shifted by 32 or more, if the JVM has another number.
- Not reported, on purpose:
  - a variable shifted by 32 or more. The ticket had it in scope; its only hit in the projects is false (gokt-physics `World.pairKey`, `(min(a, b) shl 32) or max(a, b)`, a key of 64 bits). The JVM takes such
    a count modulo 32, so code that works there does not contain it.
  - `0x9E3779B9.toInt()`: a colour or a mask as often as a hash. Where it starts a reported variable, the message names the start value of the JVM.
  - `Int.MAX_VALUE + 1`: it wraps to `Int.MIN_VALUE` here too.
  - `override fun hashCode()`: the three goldens that write one are right as they are, the number rarely matters and generated hashes cut it (P-806).
  - factorials, powers, digits, `% m`, `/ 100`, `and mask`, `1 shl n`, sizes, CRC tables, and a step outside a loop such as `h += h shl 15`.
- Way out: `(...) shl 32 shr 32`. The lower 32 bits are right after `+ - * shl and or xor`, and on the JVM a shift by 32 is a shift by 0, so the same text gives the JVM's number in both.
- Hits, prototype (every candidate) against the final check:

  | Program | Kotlin lines | Candidates that differ or could | Reported | Judgement |
  |---|---|---|---|---|
  | 1211 goldens and debug cases | | 15 shifts of a constant by a count out of 0..31, 4 `3000000000L.toInt()`, 14 variables multiplied into themselves (`* 2`, `* 3`, `* 10`, `* 100`, one variable), 7 factors in a written `hashCode`; no mix, no rotation | 6 | right: `1 shl 40` three times, `1 shl 63` twice, `1 shl -1` once (`int_overflow`, `int64_semantics`, `constant_expressions`, `numeric_edges`), which show the 64 bits on purpose |
  | 3d-transform, eva-absolute-monitor, gokt-realworld, ray-trace | 15973 | 0 | 0 | |
  | gokt-1brc | 1061 | 10 `temp * 10 + digit` | 0 | all would be false |
  | goktmark | 19944 | 3 digits (`* 10`, `* 16`), 2 `1 shl i` | 0 | all would be false; its `hash shl 5` is a `ULong` |
  | gokt-mqqt | 6594 | 2 `shl shift` | 0 | false |
  | gokt-physics | 3460 | 1 `shl 32` of a variable | 0 | false |
  | nats-gokt | 5333 | 2 (`* 10`) | 0 | false |
  | genki (with `app`) | 22735 | 4 `1 shl 20` | 0 | false |
  | launcher | 14809 | 2 `* 0x400` of a surrogate | 0 | false |

  A file with the ticket's `hash` was put into each project as a control and was reported in each. There is no right hit in the projects: nothing in them was copied from JVM hash code. Of 11 well-known
  functions, copied as they are on the JVM: 6 differ and are reported (MurmurHash3, Jenkins, the supplemental hash of the old `HashMap`, Wang, sdbm, the hash of a list), 3 differ and are missed (Java's
  `Random`, CRC-32 with a table, a bit count by multiplication), 2 give the JVM's number (Adler-32, the BSD sum).
- Cost: the checks of our own over all files of goktmark and genki, with and without this one, ABBA, 12 rounds in one process: 22.9 against 23.6 ms and 29.0 against 26.6 ms (warm median), of a build of 20 to 40 s.
- Deviations: the check reads FIR, not IR, as our other warnings do (`@Suppress`, places); a variable shifted by 32 or more is silent, see above.
- Findings: none that need a ticket. For the release: the showcase project `3d-transform` does not build with Kotlin 2.5 (`Teapot.kt:59`, `outline.map { (r, h) -> }` of a value class): the known breaking change of P-514,
  `[r, h]` is the fix. genki needs `rt` v0.21.0-alpha in its `go.mod`.
- Verification: `goldenTest` 1213 passed, 0 failed, 0 skipped (new: `int_has_64_bits` with its `.warn`, `int_has_64_bits_way_out` with the output of the JVM and an empty `.warn`); no other golden changed. `goldenProdTest` of the two new cases;
  `:compiler:frontend-bridge:test` 97, `:compiler:driver:test` 344, no failure; `compare-jvm.sh` of the way out: SAME, SAME-PROD. Not run here: the full gate, the docs site (text in the report).
