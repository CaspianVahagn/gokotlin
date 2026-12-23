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

## Completion note (2026-12-23)

- `rt.Equals` compares two functions by their closure pointer (`funcValue`, the helper of `rt.Same`), only where it answered `false` before; a nil func is `null` in `Equals` and `Same`; `rt.HashCode` hashes a function by the same pointer (it panicked, Q107). Table test `TestEqualsFunctions`.
- Codegen (`IrToGo.neverEqualFunction`): a diagnostic where an operand of `contains` / `indexOf` / `lastIndexOf` (so `remove`, `-`), `equals` or `==` with an `Any` is made for that comparison alone: a bound or adapted reference, or a function used as another function type. Temporaries of inlined calls are followed only when read once; a `val` of the program is not.
- Acceptance: golden `function_value_equality` (stdout equals JVM Kotlin 2.4.21), `function_value_equality_unsupported` (`.err`); `rt` table test; no reflection in generated Go (`rt` itself uses `reflect` as before); dialect.md ("Function values"), CHANGELOG. `containsValue`, `assertEquals`, `==` / `===` of two function variables and a data class with a function property stay the diagnostics they were; functions as map keys / set elements are reported (P-18).
- Deviations: none; no ADR.
- Not detected, false in Go (in dialect.md): one member referenced twice through variables or parameters; a function wrapped into another function type where it is stored.
- Noticed, not changed: `val n: (() -> Unit)? = null; val a: Any? = n; a == null` is `false` (the nil func in `any` is not a nil interface); a generic function reference (`listOf<(Int) -> Int>(::identity)`) generates Go that fails the type check (`cannot infer T`); a `Set<Pair<(Int) -> Int, Int>>` compiles.
- Verification (targeted): `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` pass; `./gradlew goldenTest` (all golden and debug cases) 745 passed, 0 failed; `./gradlew launcherSync` no diff. Full gate pending at the sentinel.
