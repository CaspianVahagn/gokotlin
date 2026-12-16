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
- [x] golden `enum_entry_computed_args` (plain entry, entry with body, effect evaluated once)
- [x] Q792 closed
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: edits handed to the sentinel)

## Completion note
- Date: 2026-12-17
- Summary: the real fix, no fallback diagnostic. An entry without a body whose arguments are not all values without effects is lowered by `ExpressionToStatementLowering.entryArguments` like a top-level initializer: a function `<entry-A>` returning the constructor call, whose statements (an inlined `joinToString` loop, the temporaries of an `if` / `when` / `try` / elvis, named arguments in another order) come before `return A(...)` in Kotlin's order; the initializer becomes a block of the new origin `GoktOrigins.ENTRY_ARGS` (it stays the plain call when that needs no statements and every argument is `entryArgumentPure`). `ForLoopsLowering` gives such an initializer a stand-in owner (`visitEnumEntry`, as P-144 did for top-level fields). The new file-level `entryCall` (ClassCodegen.kt) reads how an entry calls its enum: the plain call, the `<entry-A>` function, or the constructor of an entry body (the enum's constructor call after the statements its arguments need, where the old code demanded it first). `entryArgumentsInVariables` decides when the entry's own call goes through P-321's package variables: when its arguments need statements, and, in an enum where some entry has package variables (its own or a P-321 `this(...)`), when an argument is not pure (runs code or reads a `var`): Go initialises a table after the variables it reads, so an effect left in a table would come after those of later entries. `enumArgumentHeads` (GoNames' name allocation) lists the own call first, then the P-321 chain. `ClassCodegen.viaVariables` (the P-321 branch of `runsWith`, now shared) makes the runs: one func literal per entry returns all its arguments (`var mixedFirstN, mixedFirstText, mixedFirstFlag = func() (int, string, bool) { ...; return _t1, result_1, true }()`); tables, `init` blocks, secondary constructors (also P-321 chains) read them through `capturedRead`. GoNames names the locals of the argument functions. Evaluation: each argument once, left to right, entries in declaration order (Go picks the earliest declared ready variable; each entry's variables depend only on functions and earlier package state); as for P-321 the effects run while Go initialises the package, before every `init()` (documented).
- Deviations from ticket/spec (+ ADR link): none. Beyond the snippet: entries whose arguments run code but need no statements take the variable form only in an enum that already has one (ordering across entries); in other enums they stay in the tables as before (the pre-existing duplication of such an argument is Q843).
- Findings / open questions added to docs/open-questions.md: Q792 resolved and moved to docs/close_questions.md; Q842 (an entry argument that reads a property of an entry of the same enum is a Go initialisation cycle, pre-existing, `go vet` error, no GoktDiagnostic); Q843 (**silently wrong, pre-existing**: an effectful argument of an enum without variable-form entries is substituted wherever its parameter is read, so it runs once per read, and several of them run table by table; ticket to create).
- Verification: new golden `enum_entry_computed_args` (the ticket's plain entry, an entry body overriding an abstract member, computed and plain arguments mixed, effects counted once per entry in entry order and left to right, a parameter that is no property read by an `init` block, inline `map` / `joinToString`, `if` and `when` arguments, an entry body with a head and one without, an argument reading earlier entries' names, named arguments in another order, an entry into a secondary constructor with a P-321 chain) PASS; `enums`, `enum_init`, `enum_entry_bodies`, `enum_entry_state`, `enum_entries_print`, `enum_secondary_computed`, `enums_unsupported` PASS; scratch cases (removed) for defaults (`val extra: String = tick("default")`, `len: Int = s.length`), `try` / elvis / `firstOrNull ?:` arguments, an entry body with its own `init` and property, an effectful argument in an enum without heads (output unchanged) PASS; `./gradlew :compiler:backend:test` PASS; `./gradlew :compiler:driver:test --tests gokotlin.driver.NestedClassesLeakTest` PASS; full `./gradlew goldenTest` 592 passed, 0 failed, no existing `.go` changed.

