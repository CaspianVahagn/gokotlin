# P-840 · An `object` in a destructuring `forEach` over a map

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-830 |
| Route | major |
| Spec | compiler/backend |

## Goal
An `object` expression can read the names of `m.forEach { (a, b) -> }`.

## Scope
Reproduced with 0.22.1-alpha (JVM: 1, here the internal error `undefined: a`):

```kotlin
interface R { fun read(): Int }
fun main() { mapOf(1 to 2).forEach { (a, b) -> val o = object : R { override fun read(): Int = a }; println(o.read()) } }
```

- These work: `for ((a, b) in m)`, `listOf(1 to 2).forEach { (a, b) -> }`, `m.forEach { e -> ... e.key ... }`
- in: the cause, also for local classes and for the other inlined functions over a map with a destructuring lambda (`map`, `filter`, `any`, `onEach`)

## Acceptance criteria
- [ ] Golden with the forms above; the output is the one of the JVM, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
