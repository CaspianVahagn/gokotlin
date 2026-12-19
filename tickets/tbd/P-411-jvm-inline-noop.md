# P-411 · `@JvmInline` is a no-op annotation (Q801)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md (Value classes) |

## Goal
`@JvmInline value class X(val v: Int)` compiles unchanged, so Kotlin/JVM sources need no edit.

## Scope
- in: `kotlin.jvm.JvmInline` in the stdlib (annotation class, no effect), resolvable without an import as in Kotlin/JVM (default import of `kotlin.jvm.*` if the frontend needs it; check how Kotlin/JVM resolves it and mirror that).
- out: other `kotlin.jvm` annotations (`@JvmStatic`, `@JvmName`...: separate question if they come up).

## Solution (decided with the owner 2026-12-19)
Add the annotation to the stdlib; nothing in the backend reads it.

## Acceptance criteria
- [ ] golden `jvm_inline_value_class`: `@JvmInline value class` with and without the import compiles and runs, Go output identical to the bare `value class`
- [ ] dialect.md and the docs-site page on value classes mention it; Q801 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
