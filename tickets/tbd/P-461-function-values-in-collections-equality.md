# P-461 · **Silently wrong.** A function value in a list is never equal to itself (`==`, `contains`, `indexOf`, `remove`)

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, noticed in P-460, confirmed by the sentinel 2026-12-23) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (equality; collections) |

## Goal
A function value compares by identity, as in Kotlin, wherever `rt` compares elements; what cannot be compared is a diagnostic, never `false`.

## Scope
- in:
  - Repro:

    ```kotlin
    val f = { n: Int -> n + 1 }
    val g = { n: Int -> n + 2 }
    val l = listOf(f, g)
    println(l == l)            // Kotlin true,  gokotlin false
    println(l.contains(f))     // Kotlin true,  gokotlin false
    println(l.indexOf(l[1]))   // Kotlin 1,     gokotlin -1
    val m = mutableListOf(f, g)
    println(m.remove(f))       // Kotlin true,  gokotlin false (and nothing is removed)
    println(l == listOf(f, g)) // Kotlin true,  gokotlin false
    ```

    Generated: `rt.Equals(l, l)`, `rt.ListContains(l, f)`, `rt.ListIndexOf(l, f)`. Go cannot compare two funcs with `==`.
  - Two closures of one lambda expression with different captures are different values; one closure read twice is the same one.
  - Also: a data class with a function property, `Pair(f, 1) == Pair(f, 1)`, a map value (`containsValue`), `assertEquals`, `===` / `==` of two function variables, a listener list (`listeners.remove(listener)`), a nullable function type, a Go slice of functions.
- out: function values as map keys or set elements (reported today, check it).

## Acceptance criteria
- [ ] Golden with the cases above; output identical to JVM Kotlin (run it), or a diagnostic where Go has no answer.
- [ ] `rt` table test; no reflection in generated Go.
- [ ] dialect.md, CHANGELOG; Definition of Done (CLAUDE.md) satisfied.

## Notes
- `rt/equals.go`. An `any` that holds a func has the closure pointer as its data word: comparing it is identity, comparing the code pointer (`reflect.Value.Pointer`) is not (two closures of one lambda share it).
- Where codegen wraps a function for another func type (adapters, method values, bound references) each wrap is a new closure: find out where that breaks identity.
