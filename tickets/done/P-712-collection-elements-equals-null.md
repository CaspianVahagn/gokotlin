# P-712 · **Silently wrong.** Elements of a collection compared with null do not reach the program's `equals`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-704 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A comparison of elements calls the `equals` of the program where the JVM does, or the difference is decided by the owner.

## Evidence
Left by P-704, 2026-12-27. With `class Yes { override fun equals(other: Any?) = other == null }`:

1. `listOf(Yes()) == listOf<Yes?>(null)`, `listOf<Yes?>(null).contains(Yes())`, `indexOf`: the JVM calls `equals(null)` and answers `true`, gokt `false` (`rt.EqualsRef`, `rt.Equals` inside `rt`).
2. A class of a precompiled library whose `equals` does something for null: the program that uses it does not see the body and keeps the plain comparison; the other way round, `a == b` of two `Any` inside a precompiled library does not call the `equals` of a class of the program for a null `b`.

## Scope
- in: both, only for programs that have such a class; the Go of all other programs must stay
- out: data classes and the usual `equals` (harmless for null, P-704)

## Acceptance criteria
- [x] Goldens with the output of JVM Kotlin for what is fixed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: the Go file of a class whose `equals` does something for null (or may be true for it, P-704) imports the new package `rt/nullequals`; its `init` switches the runtime for the whole program, before a package variable is set. With the switch `rt.Equals`, `rt.EqualsNulls` and the comparisons of lists, sets, maps, pairs, arrays and data classes ask a value that is not null for a null too, on the side that JVM Kotlin asks. `rt.EqualsWithNull` and `rt.EqualsNullsWithNull` of P-704 are gone. The compiler does what the runtime cannot: maps compared by `maps.EqualFunc`, `slices.Contains`, the operand order of the stdlib's walks (`@AsksArgument`, `@AsksElements`), an element of a wider type, `contentDeepEquals` (`NullEqualsLowering`, `WiderElementLowering`, `IrToGo`).
- Precompiled libraries (part 2): works in both directions. The switch reaches the library's Go, and the library's header records its classes (`null.equals=lib.Yes`, ADR-0045 amendment).
- Deviations: a map lookup of a `HashMap` asks the key that is looked up, not the stored one, in every program (JVM order; the same cost).
- Limits (docs/dialect.md): what a library inlined into its own Go before the class was known; one-element `setOf` / `mapOf`; a nested array behind `Any` in `contentDeepEquals`; the order of the calls in `ArrayDeque.lastIndexOf`; a Go type with `Equals(any) bool` is asked with nil in such a program.
- Findings: P-715 (`Result` has no `equals`), P-716 (operand order for an `equals` that is not symmetric, in programs without such a class).
- Verification: probes against JVM Kotlin (`p712/a`, `p712/b`); goldens `equals_null_in_collections`, `equals_null_in_collections_more`, `equals_null_library`, `equals_null_go_build` (new); `TestEqualsForNull`, `TestEqualsNilOfRuntimeClasses` in `rt`.
- Benchmark old to new, min ns, on a loaded machine (`p712/bench`): `Equals` with a null 19.5 to 13.7, `ListIndexOf` of 100 2226 to 1896, `EqualsRef` 3.2 to 3.0, `EqualsNulls` with a null 14.4 to 14.5 (13.7 to 15.0 in another run), `HashMap.Get` 46.2 to 49.0 with one key class and 58.6 to 53.0 with another. The old code with one test less also gives 49 for the first, so the layout of the code is the likely cause; to be repeated on an idle machine.
- Changed goldens, all of programs with such an `equals`, same output: `equals_argument_box`, `equals_called_with_null`, `inlined_equality_by_the_program`, `inlined_identity_of_other_objects`, `list_read_eval_order`, `template_text_order_library`, `template_text_order_unseen` (the import; the header entry).
- 2026-12-27, sentinel: the case `map == rev` of golden `equals_null_in_collections` compared two maps of two entries and printed the order of the comparison, which is random in Go: it failed now and then. It has one entry now (300 of 300 runs equal).
