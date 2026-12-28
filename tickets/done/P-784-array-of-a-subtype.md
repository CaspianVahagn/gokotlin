# P-784 · An `Array<Sq>` given as an `Array<out Shape>`: Go that does not type-check

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | ADR-0021 (widening), docs/dialect.md (arrays) |

## Goal
An array that Kotlin takes at a wider element type through `Array<out B>` is right, or a diagnostic at the place that names a way out. Never an internal error.

## Evidence
Found by the probes of P-781; the same without it:

```kotlin
interface Shape { fun area(): Int }
class Sq(val s: Int) : Shape { override fun area(): Int = s * s }
fun f(a: Array<out Shape>) = println(a.size)
fun main() {
    f(arrayOf(Sq(3)))                       // cannot use []*Sq{…} as []Shape value in argument to F
    val x = arrayOf(Sq(3)); f(x)            // cannot use x (variable of type []*Sq) as []Shape value
    val y: Array<out Any?> = arrayOf(3)     // []int as []any
}
```

`f(arrayOf<Shape>(Sq(3)))` compiles.

## Scope
- in: an `arrayOf(..)` / `Array(n) { }` written where the wider array is expected is made with that element type; an array that exists is a diagnostic with the copy to write, because a copy does not see a later write to the array; argument, `val`, result, property, element; elements that are a generic class of the program (`Array<Box<Sq>>`, P-781)
- out: the spread `*arr` into a `vararg` (P-224, a copy in Kotlin too)

## Acceptance criteria
- [x] The literal of the evidence prints what JVM Kotlin prints, normal and `--prod`; the array that exists is a diagnostic with a way out that was run; goldens hold them
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-28
- Summary: `WiderClassArguments` (P-781) treats `Array` like a class of the program: what is made at the place is made with the wider element type. New `lower/ArrayVariables.kt`: a local or top-level property that is another name of an existing array has its Go type in the IR too, and what is read from it is converted. An array that exists is reported in any other place (`IrToGo.arrayWidens` / `arrayProblem`). `ForLoopsLowering.narrowed`: the variable of a loop that is declared wider than the elements has their type.
- Found on the way and fixed: a null element read through a wider loop variable (`for (x: Shape? in listOf(Sq(2), null))`) or a wider array name was a typed nil, so `x == null` was false (silently wrong); with `--prod` the loop was an internal error.
- Deviations: none; ADR-0003 addendum (2026-12-28). The spread `*arr` is unchanged.
- Findings: Q1490 (elements that are a generic class of the program, read through another name).
- Goldens: array_wider_element_values, _alias, _way_out, _unsupported, _library, for_loop_wider_variable.
- Known limit: an array made by a generic function of the program needs the type written, `total(two<Shape>(..))`.
- Verification: a matrix of 21 element pairs and 32 uses (literal, other name, parameter) and about 100 small programs against JVM Kotlin, normal and `--prod`, compared with the unchanged compiler; the related goldens. The full gate is run by the sentinel.
- Follow-up, 2026-12-28 (regression found by the full suite): an `Array<() -> Unit>` of an override or of a generic class with `T` = `Unit` is a `[]func() struct{}`; `convertGo` reported it although the read needed no conversion. `ArrayVariables` gives such arrays their Go type (`UnitMembers.apply` for arrays), elements are converted where they are used. Goldens `unit_type_argument_arrays`, `_library`, `_unsupported`. `collection_changing`: `wide.addAll(arrayOf(1))` makes the array as an `Array<Any>`, so its line is that of `arrayOf` and the elements are appended at once.
