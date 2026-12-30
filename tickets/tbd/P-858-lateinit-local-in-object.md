# P-858 · A `lateinit` local captured by an `object`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md |

## Goal
An anonymous object can capture a `lateinit` local.

## Scope
- in: the program below and its sibling forms, compared with JVM Kotlin
- in: a write inside the object, a read before the first write (the exception of Kotlin), `isInitialized`

```kotlin
interface R { fun read(): Int }
fun f(): R {
    lateinit var s: String
    val x = object : R { override fun read() = s.length }
    s = "abc"
    return x
}
```

Now an internal error: `cannot use &s (value of type *rt.Lateinit[string]) as *string`.

## Acceptance criteria
- [ ] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `lateinit_local_in_object`
- [ ] A form that stays unsupported is a diagnostic with a way out
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-851 (2026-12-30), older than that work. Not silently wrong: the build stops.
