# P-766 · The message for a data class as a generic key names `*Point`, a class that the program does not have

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | - |
| Route | drone |
| Spec | P-743 (style of the messages) |

## Goal
The older messages of `TypeMapper.argumentProblem` / `keyArgumentProblem` follow the style of P-743 / P-755: Kotlin's spelling, the names of the program, a way out that works, no ticket or ADR numbers.

## Evidence
Review of P-764 (2026-12-27): `index(ps) { it }` with `data class P` reports "type argument P for K of index, which uses it as a map key or set element: a data class or Pair key is a key struct in a Set / Map but `*Point` as a plain K, so one Go type could not serve both (P-129, ADR-002...". P-741 noted `kotlin.Exception` in the same messages.

## Acceptance criteria
- [x] Every message of the two functions read and corrected; the ways out run against the JVM; diagnostic goldens updated
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: the five older messages of `TypeMapper.keyArgumentProblem` / `argumentProblem` rewritten (hashed key, data class / `Pair` key, nullable key, bound, `T?` inside another type). They write types as Kotlin does, name the real use (`Map<String, T?>`, `() -> T?`, was always `List<T?>`) and a way out that was run. Goldens `generic_arguments_unsupported`, `generic_arguments_way_out`. After the docs review also the messages of the widening family in `IrToGo` (list, set, tuple, function type, spread): both types in full and the copy that the program writes, made from the types (`valueCopyText`, `mapText`); golden `widening_copies` runs each kind of copy.
- Deviations from ticket/spec: none. The old way out for a nullable key (write the function for this type) did not work, `Set<Int?>` is refused as well; it is now `filterNotNull()` or a list.
- Findings: P-768 (an element stored without its conversion, internal error); the copy for an `Iterable`, an `Iterator` or a tuple of a type parameter has a typed local until then.
- Verification: the ways out against JVM Kotlin (normal and `--prod`), 317 related golden cases, unit tests of backend, driver, frontend-bridge. Full suites: with the gate (P-754).
