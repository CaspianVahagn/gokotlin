# P-874 · `lazy` as a value: text, `isInitialized()`, `Lazy<Int>?`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 |
| Depends on | P-857 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
A `Lazy` that is a value behaves as in Kotlin.

## Scope
- in: `println(lazy { 5 })` prints the Go struct, `"$l"` prints `Lazy@..`; Kotlin: `Lazy value not initialized yet.`, then the value; a converted `Lazy` (P-859) shows the text of its source
- in: `Lazy.isInitialized()`; `val n: Lazy<Int>? = null`

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-857, P-862 and P-859 (2026-12-31), older than that work.
