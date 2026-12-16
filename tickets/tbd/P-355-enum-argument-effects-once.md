# P-355 · **Silently wrong.** An enum entry argument with an effect runs once per read of its parameter (Q843)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-323 |
| Depends on | P-323 |
| Route | major (class codegen, enum tables) |
| Spec | docs/dialect.md (enums) |

## Goal
Every enum entry argument is evaluated exactly once, entries in declaration order and arguments left to right, in every enum (not only in enums that have an entry needing statements).

## Problem
In an enum with no variable-form entry (P-321 / P-323), an argument with an effect is substituted into each table that reads its parameter: `enum class Dup(x: String) { A(tick()); val a = x; val b = x }` calls `tick()` twice; effects of different properties run table by table (a1, b1, a2, b2 instead of a1, a2, b1, b2).

## Scope
- in: use the per-entry package variables of P-323 (`entryArgumentsInVariables`) whenever an entry argument is not pure (`entryArgumentPure`), in every enum; pure arguments stay in the tables (no golden diffs for them).
- out: Q842 (an argument reading a property of another entry of the same enum: Go initialization cycle).

## Acceptance criteria
- [ ] golden `enum_argument_effects_once`: duplicate-read parameter, two properties from effectful arguments over several entries, order printed
- [ ] goldens with pure arguments unchanged
- [ ] Definition of Done (CLAUDE.md) satisfied
