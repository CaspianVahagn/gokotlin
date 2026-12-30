# P-848 · A jump in `finally` cancels a `return` of the `try`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | - |
| Route | major |
| Spec | compiler/backend |

## Goal
A `continue`, `break` or `return` in `finally` replaces the way out that the `try` or a `catch` has taken, as on the JVM.

## Scope
Silently wrong with 0.22.1-alpha; the JVM gives `end` for all three, here `ret`:

```kotlin
fun a(xs: List<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) continue } }; return "end" }
fun b(xs: Sequence<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) continue } }; return "end" }
fun c(xs: Sequence<Int>): String { for (x in xs) { try { return "ret" } finally { if (x > 0) break } }; return "end" }
```

- An exception in flight is cancelled correctly already (Q134, golden `finally_jump`): `try { error("boom") } finally { if (x > 0) continue }`
- in: `return`, `break` and `continue` in the `try` and in a `catch`, against `return`, `break` and `continue` in `finally`; nested `try`; labels; `use` and `withLock` around it
- `s3p0528` of `compareJvm -Pseed=3`

## Acceptance criteria
- [ ] Golden with all pairs; the output is the one of the JVM, normal and `--prod`
- [ ] No existing golden without a jump in `finally` changes
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
