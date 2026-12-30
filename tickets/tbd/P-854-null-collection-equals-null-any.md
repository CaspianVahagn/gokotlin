# P-854 · A null collection against a null `Any?`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
`==` of an `Any?` and a nullable `List`, `Set` or `Map` tells null from empty.

## Scope
**Silently wrong**, on the JVM `true`:

```kotlin
class Box(var a: Any?, var l: List<Int>?)
fun main() { val b = Box(null, null); println(b.a == b.l) }
```

And after an empty list in `a` and null in `l`: `true`, on the JVM `false`. The operands go to `rt.Equals` without `rt.SliceOrNil` / `rt.MapOrNil` (`referenceEquality` in `IrToGo.kt`).

- in: every place where a nullable collection meets an `Any?`: `==`, `!=`, `in`, `contains`, `indexOf`, a `when` branch, keys and values of `Pair`, a generic `T`

## Acceptance criteria
- [ ] golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by the agent of P-828 (2026-12-30); not new in 0.22.3.
