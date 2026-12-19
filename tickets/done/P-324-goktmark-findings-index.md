# P-324 · goktmark findings (port of yuin/goldmark v2.2.0): MK-01..MK-32

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | — |
| Route | split: P-325..P-338 |
| Spec | goktmark `PLAN.md`, README findings table |

## Goal
Index of the gokotlin findings of the goktmark port; every MK item has a ticket (or a won't-fix decision), in priority order.

## Items → tickets (priority order)

| priority | ticket | MK | why this rank |
|---|---|---|---|
| 1 | P-325 | MK-17 | silently wrong at run time (NPE) |
| 2 | P-326 | MK-03 | blocks: compile hangs on ordinary code |
| 3 | P-327 | MK-26 | generated Go does not compile |
| 4 | P-328 | MK-05, MK-12, MK-11 | generated Go does not compile / vet |
| 5 | P-329 | MK-18 | Go interop behaves wrong (`io.EOF` wrapped) |
| 6 | P-330 | MK-24 | +2.2 MiB in every binary |
| 7 | P-331 | MK-23, MK-22 | hidden allocations in hot paths |
| 8 | P-332 | MK-04 (Q790) | struct values: biggest perf lever, needs an ADR |
| 9 | P-333 | MK-01, MK-02 | byte/string copies, no byte builder |
| 10 | P-334 | MK-08, MK-19, MK-13 | interop / typing gaps with workarounds |
| 11 | P-335 | MK-25, MK-15, MK-14, MK-16, MK-10, MK-09 | stdlib gaps |
| 12 | P-336 | MK-07, MK-20, MK-06, MK-21 | naming, cosmetic |
| 13 | P-337 | MK-27..MK-32 | readable Go |
| 14 | P-338 | (all perf items) | investigation: allocations, leak patterns, smells |

**Blockers for goktmark** (the port cannot reach its goal without them; everything else has a working workaround):
- P-327 blocks the nesting HTML-writing DSL (a value-class receiver over `BufWriter`, GM-02 / GM-06).
- P-331 and P-332 block allocation parity with upstream (`BlockParser.open(): Pair`, `Segment`, `SingleLineValue`: allocs/op 3.7x upstream).
- P-326 blocks upstream's form of `util_cjk.go` (range tables instead of the `||` chains and the 173-case `switch`).

The goktmark showcase removes each workaround (`// MK-nn` sites) when its ticket is released.

## Completion note
- Date: 2026-12-19
- Summary: every MK item of the index has a done ticket: MK-17 P-325, MK-03 P-326, MK-26 P-327, MK-05 / MK-12 / MK-11 P-328, MK-18 P-329, MK-24 P-330, MK-23 / MK-22 P-331 (rest of MK-22 P-349), MK-04 P-332 -> P-347 / P-348 / P-349, MK-01 / MK-02 P-333, MK-08 / MK-19 / MK-13 P-334 (MK-08's bridge cost P-345), MK-25 / MK-15 / MK-14 / MK-16 / MK-10 / MK-09 P-335, MK-07 / MK-20 / MK-06 / MK-21 P-336, MK-27..MK-32 P-337, and the perf investigation P-338 (idle-machine part done today: goktmark allocation parity 1.02x / 0.99x). Findings after the index (MK-33 P-344, MK-34 P-345, MK-36 P-365, MK-37 P-366) are done too. Left open by decision, not by ticket: goktmark's two fixed-size array sites (a Go array value has no Kotlin form) and Q839 (public class with a property and a function of one name, MK-20).
- Verification: `ls tickets/done/P-32[5-9]* P-33[0-8]*`, goktmark README findings table.
