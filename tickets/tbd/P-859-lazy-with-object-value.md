# P-859 · `lazy` with an `object` as its value

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
`lazy { object : R { .. } }` has the type that Kotlin gives the property.

## Scope
- in: the program below and its sibling forms, compared with JVM Kotlin
- in: private properties (Kotlin keeps the type of the object there), locals, a top-level property

```kotlin
interface R { fun read(): Int }
class U(val a: Int) { val t = lazy { object : R { override fun read() = a } } }
```

Now an internal error: `*rt.Lazy[*tObj1]` where `*rt.Lazy[R]` is needed. Way out: `lazy<R> { .. }`.

## Acceptance criteria
- [ ] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `lazy_object_value`
- [ ] A form that stays unsupported is a diagnostic with a way out
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-851 (2026-12-30), older than that work. Not silently wrong: the build stops.
