# P-323 · Enum entry arguments that need statements (`A(listOf("x").joinToString("+"))`)

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-321, Q792) |
| Depends on | P-321 |
| Route | major (class codegen) |
| Spec | docs/dialect.md (enums) |

## Goal
An enum entry's own constructor arguments may be any expression, evaluated once like P-321's computed `this(...)` arguments.

## Problem
`enum class E(val s: String) { A(listOf("x").joinToString("+")) }` is `unsupported: Block (origin INLINE_ARGS_CONTAINER)`; with an entry body it is `its constructor does not call the constructor of Op`. Not wrong Go, but the message does not say what to do.

## Scope
- in: reuse P-321's per-entry package variables (`GoNames.entryArgument`) for the entry's own arguments, with and without an entry body; if not feasible, a diagnostic that says "compute the value in a top-level `val` and pass that".
- out: other enum features.

## Acceptance criteria
- [ ] golden `enum_entry_computed_args` (plain entry, entry with body, effect evaluated once)
- [ ] Q792 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
