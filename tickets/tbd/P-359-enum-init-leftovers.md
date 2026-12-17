# P-359 · Enum initialisation leftovers: impure body initialisers per entry (silently wrong), lambda arguments with `try` (crash), table-only cycles (Q848, Q849, Q842)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-355 |
| Depends on | P-355 |
| Route | major (class codegen, enum tables) |
| Spec | docs/dialect.md (enums) |

## Goal
Enum initialisation matches Kotlin for body property initialisers that run code, never crashes the compiler, and never emits Go with an initialization cycle.

## Scope
- in:
  - **Q848 (silently wrong):** a property initialiser of the enum body that runs code or reads a `var` (`val id = next()`, `val at = calls`) is a table evaluated for all entries at once: `A(tick()), B(tick()); val at = calls` gives 2, 2 where Kotlin gives 1, 2. Evaluate it per entry, after that entry's arguments (P-355's variable machinery).
  - **Q849 (crash / broken Go):** a lambda entry argument with a `try` in its body dies with `StackOverflowError`; one with an inlined collection call (`{ x -> listOf(1, 2).map { it * x }.sum() }`) fails `go vet` with `undefined: it`.
  - **Q842 rest:** cycles of tables alone (`B(A.s + "!")`, a body initialiser reaching its own table) are Go init cycles without a diagnostic: report them with `initCycleFree`'s graph (or avoid them as `resolveEntryReads` does).
- out: Q850 (readability of single-variable entries).

## Acceptance criteria
- [ ] golden for each item (working Go with Kotlin's output, or a `.err` diagnostic for an unavoidable cycle); no `StackOverflowError`
- [ ] Definition of Done (CLAUDE.md) satisfied
