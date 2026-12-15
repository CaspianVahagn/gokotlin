# P-321 · **Silently wrong.** Enum secondary constructor with a computed `this(...)` argument skips the primary's `init`

| Field | Value |
|---|---|
| Stage / WP | post-POC (found in P-317, Q786) |
| Depends on | P-317 |
| Route | major (class codegen) |
| Spec | docs/dialect.md (enums), CLAUDE.md conventions (never silently wrong Go) |

## Goal
An enum entry made through a secondary constructor whose `this(...)` argument needs statements runs the primary constructor's `init` blocks and property initialisers, or the compiler reports it.

## Problem
```kotlin
enum class Tag(label: String) {
    A(listOf("x", "y"));
    init { println("init $label") }
    constructor(parts: List<String>) : this(parts.joinToString("+"))
}
```
prints nothing from `init`. `ClassCodegen.runsOf` only looks at `body.statements.firstOrNull()`; since P-317 the argument statements come before the delegating call. If the primary sets a property, a misleading "property label of enum Tag is not set by the constructor of A" is reported instead.

## Scope
- in: find the delegating call the way P-317's `ClassCodegen.delegationHead` does (every top-level statement before the first delegating call is argument evaluation) in `runsOf`, and run the argument statements during the entry's initialisation; otherwise a `GoktDiagnostic`.
- out: other enum features.

## Acceptance criteria
- [x] golden `enum_secondary_computed`: the snippet above prints `init x+y`; a variant with a property set by the primary works
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: edits handed to the sentinel)

## Completion note
- Date: 2026-12-15
- Summary: `ClassCodegen.runsOf` splits each enum constructor with `enumDelegation` (the P-317 `delegationHead`, now a file-level function, plus the old first-statement `IrEnumConstructorCall` form). A secondary constructor whose `this(...)` has statements in front of it (P-317) gets, per entry, package variables for the arguments of the call (`GoNames.entryArgument`, named `<enum><Entry><Param>`, allocated from `enumArgumentHeads` so they take part in the package's name resolution): `var tagALabel = func() string { parts := []string{"x", "y"}; ...; return result }()`, `var labelJoinedN, labelJoinedText = func() (int, string) { ... }()` for several (new `VarDecl.more`, printed `var a, b = ...`). The IIFE binds the secondary constructor's parameters that the argument code reads to the entry's values, runs the head statements and returns the arguments, so they are evaluated once and in Kotlin's order. The delegated constructor then runs with synthetic variables for its parameters, which `ClassCodegen.capturedRead` resolves to those package variables: the tables (`var labelN = [...]int{1, labelJoinedN, ...}`), the primary's `init` blocks and the secondary body read them. A chain of such constructors gives one level of variables per constructor. `CtorRun` carries the constructor's own statements (all of the primary's; after the call for a secondary), so the head is not repeated in `init()`. Go orders the package initialisation by dependency, so the variables are set before the tables and every `init()`.
- Deviations from ticket/spec (+ ADR link): none. Ordering note documented in `docs/dialect.md` (enums): an effect in such an argument runs during package variable initialisation, before every `init()` (as an effect in a property initialiser already did).
- Findings / open questions added to docs/open-questions.md: Q786 resolved and moved to docs/close_questions.md; Q792 (an enum entry's own argument that needs statements, `A(listOf(..).joinToString())`, is a diagnostic with an unhelpful message, `unsupported: Block (origin INLINE_ARGS_CONTAINER)`).
- Verification: new golden `enum_secondary_computed` (the ticket's snippet; properties set by the primary, a body property, two arguments with an effect evaluated once, a secondary body, plain and computed entries mixed, an empty list, a two-level chain) PASS; `enum_init`, `enums`, `enum_entry_bodies`, `enum_entry_state`, `enum_entries_print`, `enums_unsupported`, `exception_super_expression`, `local_class` PASS; a scratch case with an entry body and default arguments (`ADD(listOf("+", "+")) { override ... }`, `this(parts.joinToString(""))` into a primary with a default) PASS and removed.

