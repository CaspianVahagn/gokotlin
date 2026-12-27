# P-734 · A type test through `Any` does not see the class behind a view

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`is`, `as`, `as?`, `when` of an `Any` answer as on the JVM for an object that was upcast through a view, or the gap is accepted as a limit.

## Evidence
Found by P-723, 2026-12-27. Silently wrong (a documented limit for `Iterable`, P-208).

```kotlin
class It : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < 2 }
class ByArea : Comparator<Shape> { override fun compare(a: Shape, b: Shape) = 0 }
fun t(a: Any) = println(a is It)
fun f(v: Iterator<Number>) = t(v)          // JVM true, Go false; `a as It` throws
fun u(c: Comparator<in Sq>) = println((c as Any) is ByArea) // the adapter: JVM true, Go false
```

The same for a class that implements `Iterable<Sq>` passed as `Iterable<Shape>` (`rt.WidenIterable`).

## Scope
- in: `rt.WidenIterable`, `rt.WidenIterator`, the Comparator adapter (no `viewOf`)
- note: `rt.Unview` at the test of an `Any` against such a class would change the Go of programs that are right today (e.g. `equals(other: Any?)` of an `Iterable` class) and adds an assertion; `rt.Is` falling back to `Unview` makes every failed test slower. P-723 did neither.

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or an entry in the Won't fix list of CHANGELOG.md
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27: closed as won't fix (owner). Reason and workaround: Won't fix list of `CHANGELOG.md`; the limit is in `docs/dialect.md`.
