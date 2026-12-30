# P-849 · Lambdas over a `List<Nothing>`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | P-832 |
| Route | major |
| Spec | compiler/backend |

## Goal
A collection function with a lambda works on a `List<Nothing>`, whose lambda never runs.

## Scope
- `s3p0006` of `compareJvm -Pseed=3`, line 95: `sequenceOf(..).mapNotNull { .. }` whose elements are `Nothing`, then a function with a lambda: "type `(Nothing) -> Boolean` has no Go type". The message names a way out that works
- in: reduce the program first (`-Ponly=6 -PreduceFindings`); then lists, sets and sequences

## Acceptance criteria
- [x] Golden; or, if the cost is out of proportion, a won't-fix proposal to the owner with the reason
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

- Date: 2026-12-30
- **Summary.** `s3p0006`, reduced: `sequenceOf(1, 2).mapNotNull { null }.filter { true }`. A `Nothing` as a type argument was a `struct{}` already (P-832), as the parameter of a function type or the type of a variable it had no Go type. It is a `struct{}` there too (`FuncTypes.map`, `signature`, `goType`).
- What followed from it: a lambda or function whose end Kotlin knows to be unreachable because it reads a `Nothing` (`{ it }`, `maxByOrNull`) ends with `panic(rt.Unreachable())`; the adapter of a function or a sequence with an element that cannot exist does the same, and the source of the sequence still runs; `none + sequenceOf("a")` widens the sequence of `Nothing`.
- Sets: `Set<Nothing>` is a `map[struct{}]struct{}`; as an argument where a set of another type is expected it is an empty set of that type (`NothingElements`, `emptySetAs`), as P-832 does for lists.
- Stay refused, with a message: a map with a key or value of the type `Nothing`, a `Set<Nothing>` in a variable of another set type and a `Set<Nothing>?` as an argument (golden `nothing_lambdas_unsupported`).
- Goldens: `nothing_lambdas` (`.out` from JVM Kotlin 2.5.0), `nothing_lambdas_unsupported`. Changed: `list_of_unit_unsupported` lost its line `sequenceOf(1).mapNotNull { null }.toList()`, which expected the old message and works now.
- Deviations: none.
- Findings: `Sequence<Int> + Sequence<Any>` gives Go that does not compile (older, reported for a ticket); `sorted()` on a `List<Nothing>` is an ambiguous call.
- Verification: on the final code of P-851 and P-849 together: `goldenTest` 1302 passed, 0 failed, 0 skipped; `:compiler:backend:test` 60 and `:compiler:driver:test` 359 (2 skipped), 0 failed; `compareJvm -Pseed=1` 990 programs, 976 the same, 6 refused as documented, 8 different, all of known causes; `compareJvm -Pseed=3 -Ponly=6` the same in both builds; the new goldens also with `--prod`.
