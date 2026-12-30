# P-845 · A map entry that an object reads is live in inlined functions too

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | P-840 |
| Route | major |
| Spec | see scope |

## Goal
An `object` in the lambda of a function of a map reads the current value of the entry, as a closure there and an object in a `for` loop (P-840) do.

## Scope
Silently wrong with 0.22.1-alpha, normal and `--prod` (JVM `w`, here `x`):

```kotlin
interface R { fun read(): String }
fun main() {
    val m = mutableMapOf(1 to "x")
    m.forEach { e -> val o = object : R { override fun read() = e.value }; m[1] = "w"; println(o.read()) }
}
```

- `m.entries.forEach`, `map` and `filter` behave the same way. P-580 gives captured values to the object as constructor arguments (`InlinedObjectLowering`, `CapturedValues`), so the object has a copy of the entry
- in: the forms above, nested objects, `e.key`, a removed key, a `(k, v)` destructuring (whose `v` is a copy on the JVM too and must stay one)

## Acceptance criteria
- [ ] Golden with the forms; the output is the one of the JVM, normal and `--prod`
- [ ] No existing golden without a write to the map changes
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
