# P-668 · Type tests between types of the standard library in an inlined body

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | P-663 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`x is List<*>` of an inlined `T` that is an `ArrayDeque`, and the like, have the answer of JVM Kotlin.

## Evidence
Found by P-663, 2026-12-26. A diagnostic (`unsupported: instanceof from ... to ...`), where the JVM prints:

| Test in `inline fun <T> f(x: T)` | Argument | JVM |
|---|---|---|
| `x is List<*>` | `ArrayDeque(listOf(1))` | true |
| `x is CharSequence` | `StringBuilder("a")` | true |
| `x is R` with a reified `R` = `Array<String>` | `arrayOf(1)` | false |

Also refused: `a == b` of an inlined body where `a` is of a class with an `equals` of its own and `b` of another class (`eq<Any>(E(1), D(1))`: `operator EQEQ on E, D`); the JVM calls `E.equals`.

P-663 does not answer the tests of the table: the classes of the stdlib here say less about their supertypes than Kotlin's, so "not a subclass" is not known to be `false`.

## Scope
- in: the call of the program's `equals`; a table of the Kotlin supertypes of `ArrayDeque`, `LinkedHashMap`, `LinkedHashSet`, `StringBuilder` and the ranges, for `InlinedConstantConditions.instance`; the element types of an `Array<T>`
- out: values of these types used as the supertype

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied
