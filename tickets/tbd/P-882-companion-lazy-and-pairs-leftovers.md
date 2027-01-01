# P-882 · Internal errors: a top-level `by lazy` that reads itself, `map += pairs` with a wider map

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x (proposed) |
| Depends on | P-871 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
Programs next to those of P-871 compile, or get one message with the reason and a way out.

## Scope
- in: `val t: Int by lazy { f(1) }` with `fun f(n: Int): Int = if (n > 1) t else n + 5` at the top level: Go reports an initialization cycle, an internal error. In a companion object P-871 solved it: `GoNames.readsItself` finds the cycle and the variable is set in a function. The same for a top-level `val t = lazy { f(1) }`
- in: `m += listOf("a" to 1)` with an `m: MutableMap<String, Int?>`: internal error (`cannot use pair.Second (variable of type int) as *int value`). `putAll` has the signature of Kotlin since P-871 (`MutableMapLike<in K, in V>`); the `plusAssign` overloads in `MutableCollections.kt` need the same, and a test with an array and a sequence
- in: `enum class E { A; val m by lazy { 1 } }`: refused with "delegated property m", without a reason or a way out

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-871 (2027-01-01), older than that work (checked with the compiler of 0.22.5-alpha: the first two).
- The top-level `by lazy` that reads itself is the cause of the second line of P-879 too: do both together.
