# P-886 · The companion of an enum class and of a value class starts at the first use

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.8 (proposed) |
| Depends on | P-884 |
| Route | major |
| Spec | docs/dialect.md (Enums, Value classes, Objects and companions), ADR-0017 |

## Goal
The `init` block and the initialisers of such a companion run when the JVM runs them, or the difference is in the docs and a warning tells the program.

## Scope
- in: silently wrong: `enum class E { A, B; companion object { init { println("E") } } }`, `println(E.A)` prints `A`; the JVM prints `E`, `A`. The block never runs when no member of the companion is used. The same for `E2.A.f()` with `val t = log("E2")` in the companion
- in: silently wrong: `@JvmInline value class V(val n: Int) { companion object { init { println("V") } } }`, `println(V(3).n)` prints `3`; the JVM prints `V`, `3`
- An entry is a number and a value class is its value: a check at every use is too much. Only a companion that runs code may cost anything (`companionRunsAtFirstUse`), and ordinary enums and value classes keep their Go

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`, or a warning and a line in `docs/dialect.md` and the won't-fix list
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-884 (2027-01-01), older than that work. Q89 (an enum's own `init` at program start) is another case, by design.

## Completion note
- Date: 2027-01-01
- Summary: a companion of an enum class or a value class whose start the program can notice (`NoticedStarts`: it prints, writes, may fail, or reads what may change) starts where the JVM starts it. Enum: the pass `EntryStarts` puts `eClassInit.Run(initECompanion)` in front of the first read of an entry, `entries` or `values()` on each path, behind what is evaluated before it; `EValueOf` starts it itself. Value class: `NewV` begins with the start, and for a class without `@JvmInline` it also stands in front of the call (P-884). Across packages and libraries too (header role `quiet`, private companion of an enum kept). The start is a link in `StartOrder`, and the tables of such an enum may be set in a Go `init()`. Every other enum and value class keeps its Go.
- Deviations from ticket/spec (+ ADR link): ADR-0017, amendment P-886. Two differences are warnings (golden `enum_companion_start_warnings`): an entry argument that reads an entry of another such enum starts it at program start (Q89), and the JVM starts all enums of the `when`s of one class or file together. Two more are in `docs/dialect.md` and the won't-fix list: an entry that is read before it is made, and hand-written Go that uses `EA` or `V(3)`.
- Findings / open questions added to docs/open-questions.md: none. New ticket P-887 (a companion function of an ordinary class starts the class after its arguments).
- Goldens: `enum_companion_starts`, `_start_order`, `_when`, `_throws`, `_cycle`, `_cycle_unsupported`, `_concurrent` (-race), `_harmless`, `_start_library`, `_start_warnings`, `value_class_companion_starts`, `value_class_companion_start_order`; changed: `companion_init_kinds`, `companion_value_library`, `enum_by_lazy` (the start in `valueOf` and in front of entries). `HeaderLibraryRoundTripTest` has a case.
- Verification: 266 small programs against JVM Kotlin 2.5.0, normal and `--prod`: 255 the same, the other 11 explained (Q89, an unfinished entry, P-887, exception texts, map order, the probe itself). The goldens about enums, value classes, companions and start order: 308 normal (three changed, above), 305 `--prod`; the 15 new and changed ones again at the end. `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test`: green but for the expectation of the new library test, which was wrong (checked on the JVM), corrected and run again. The full gate is run after the batch.
