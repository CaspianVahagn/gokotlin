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
- [x] The program and its sibling forms give the output of JVM Kotlin, in normal and `--prod` builds; golden `lateinit_local_in_object`
- [x] A form that stays unsupported is a diagnostic with a way out
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-851 (2026-12-30), older than that work. Not silently wrong: the build stops.

## Completion note

- Date: 2026-12-31
- **Summary.** A `lateinit` local is the holder `rt.Lateinit[T]`, but the field of the object that captures it had the type `*T` (`ClassCodegen.captureType`). It is `*rt.Lateinit[T]`; reads and writes are `r.s.Get("s")` and `r.s.Set(v)`.
- `::s.isInitialized` of a local is refused by Kotlin 2.5 itself, on the JVM too ("References to variables aren't supported yet"): nothing to do.
- A local *class* that uses a value of the enclosing function stays refused, `lateinit` or not, with the way out in the message (golden `local_class_unsupported`).
- Golden: `lateinit_local_in_object` (`.out` from JVM Kotlin 2.5.0): read, write, read before the first write, an object in an object, in a lambda, in a loop, in an inline function, as a superclass argument, that uses itself, of a class, list, function, interface and type parameter type. Changed goldens: none.
- Deviations: none. Findings: none.
- Verification: `:compiler:backend:test` 60, `:compiler:driver:test` 361 (2 skipped), `:compiler:frontend-bridge:test` 104, 0 failed; `checkStdlib`, `checkStdlibExt`, `launcherCheck` ok; one `goldenTest` for P-868, P-860 and P-858 together: 1325 passed, 1 failed (`sorted_of_nothing`, extended during the run, passes on its own since), 0 skipped; the golden is the same as JVM Kotlin, normal and `--prod`.
