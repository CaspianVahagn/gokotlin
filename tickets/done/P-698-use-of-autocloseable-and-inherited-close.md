# P-698 · `use` of an `AutoCloseable` and an inherited `close()` are refused

| Field | Value |
|---|---|
| Stage / WP | S3 (type system), 0.21.0-alpha |
| Depends on | P-697 |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`use` takes every `AutoCloseable`, and `close()` / `compare()` can be called on an interface or abstract class that inherits them.

## Evidence
Found by P-697. `class R : AutoCloseable` with `R().use { }`: "Cannot infer type for type parameter 'R'". `interface G : AutoCloseable` with `g.close()`, `interface O : Comparator<Int>` with `o.compare(1, 2)`: "call of close: no Go method".

## Scope
- in: `use`, the two calls, the Go interface of the inheriting type

## Acceptance criteria
- [x] Golden `stdlib_member_name_group` with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `use` is an extension of `AutoCloseable?`; the Go interface embeds `rt.AutoCloseable` / `rt.Closeable` / `rt.Comparator` when it only inherits the method (`ClassCodegen.rtSupertypes`, `StdlibMembers.inheritedRtName`).
- Deviations from ticket/spec: none
- Findings / open questions added to docs/open-questions.md: none
- Verification: see P-697.
