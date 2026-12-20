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

## Completion note (2026-12-20)

- Summary: `stdlib/src/kotlin/jvm/JvmInline.kt` declares `kotlin.jvm.JvmInline` (`@Target(CLASS)`, no effect). The frontend has no `kotlin.jvm.*` default import (its default imports are the Wasm session's, see `LibraryNames.DEFAULT_IMPORTS`), so `stdlib/src/kotlin/Annotation.kt` adds `public typealias JvmInline = kotlin.jvm.JvmInline` in package `kotlin`: `@JvmInline` resolves without an import, `import kotlin.jvm.JvmInline` resolves to the same class. No frontend-bridge change.
- Deviations: no `@Retention` (gokotlin's stdlib has no `AnnotationRetention`; the annotation is a plain no-op, so it does not matter). The `kotlin.JvmInline` alias also resolves, which Kotlin/JVM does not do: recorded as Q1048.
- Golden `tests/golden/jvm_inline_value_class/` (`jvm_inline_value_class.kt` with the import, `Bare.kt` without it): the annotated classes' Go has the same shape as the bare `Plain` (`type Named int`, `NewNamed`, `V`, `String`, `HashCode`, `Equals`).
- Dialect: `docs/dialect.md` Value classes section has the `@JvmInline` bullet. Q801 moved to `docs/close_questions.md`.
- Findings: Q1048 (kotlin.jvm default import).
- Verification: `goldenTest -Pcase=jvm_inline_value_class` pass; `goldenTest -Pcase=value_class` pass; `:stdlib:build` pass.
- Docs site (`../gokotlinDocs`) not touched: the value-class page needs the sentence from the drone report.
