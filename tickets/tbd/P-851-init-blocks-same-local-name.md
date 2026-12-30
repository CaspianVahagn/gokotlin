# P-851 · Two `init` blocks with a local of the same name: the second object gets the first value

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.4 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
An `object` in an `init` block captures the local of its own block.

## Scope
**Silently wrong**, rare, not new in 0.22.3. Prints `2 2`, on the JVM `2 3`:

```kotlin
interface R { fun read(): Int }
class H(val a: Int) {
    val x: R
    init { val s = a + 1; x = object : R { override fun read() = s } }
    val y: R
    init { val s = a + 2; y = object : R { override fun read() = s } }
}
fun main() { val h = H(1); println("${h.x.read()} ${h.y.read()}") }
```

The Go declares `s_1` for the second block and calls `newObjectObj2(s)`. Right already: a lambda instead of the object, and two blocks (`if`) of a function.

- in: the arguments of the constructor of a local object or class use the Go name of the captured variable, in every place where a name was changed to be unique.
- out: -

## Acceptance criteria
- [ ] golden `init_blocks_same_local`: the program above, a local class instead of the object, three blocks, `var` instead of `val`, a companion object; output from JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found by the agent of P-847 (2026-12-30).
