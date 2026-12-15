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
- [ ] golden `enum_secondary_computed`: the snippet above prints `init x+y`; a variant with a property set by the primary works
- [ ] Definition of Done (CLAUDE.md) satisfied
