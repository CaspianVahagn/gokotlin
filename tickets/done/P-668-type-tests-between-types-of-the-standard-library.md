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
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27.

- `InlinedConstantConditions.SUPERTYPES`: the supertypes of JVM Kotlin of `ArrayDeque`, `LinkedHashMap`, `LinkedHashSet`, `StringBuilder` and the ten ranges and progressions, checked against JVM Kotlin 2.4.21. A tested type that is in the row is `true`; one of `KNOWN` or of the program that is not is `false`; anything else stays a diagnostic.
- `arrayInstance`: `Array<E>` against `Array<F>` by the classes of `E` and `F` (nullability and type arguments erased, as on the JVM); `false` only for a final `E`; `true` only where both are one Go slice type, so that the smart cast of the branch compiles (`[]*int` is no `[]int`, `[]string` no `[]any`).
- `IrToGo.programEquality`: `a.Equals(b)`, `a.Equals(rt.Erase(b))` for a nullable `b`, `rt.EqualsOther(a, b)` for a nullable `a`.

Limits, all a diagnostic: `is MutableList<*>` of an `ArrayDeque` (`ArrayList` is a typealias of `MutableList`); `true` answers for arrays of another Go slice (`is Array<*>` of an `Array<String>`); a nullable value of these types; `b` of another type than a class of the program, a primitive, `String` or a non-null collection; most uses of the value as the supertype (out of scope).

Found: P-704 (`==` does not call `equals` with a null right operand elsewhere; older).

Goldens `inlined_type_tests_of_the_library`, `inlined_equality_by_the_program` (output of JVM Kotlin 2.4.21, normal and --prod).
