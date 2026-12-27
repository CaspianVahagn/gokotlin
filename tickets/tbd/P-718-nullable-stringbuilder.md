# P-718 · `StringBuilder?` is refused

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md, docs/open-questions.md Q866 |

## Goal
`StringBuilder?` works as `ByteBuilder?` does (P-365).

## Evidence
Q866 and the review of P-712, 2026-12-27: `class Sb { var b: StringBuilder? = null }` is `unsupported: type kotlin.text.StringBuilder?`; `sb == null`, `sb!!` and `sb?.append("x")` are diagnostics as well. The Go type is `*strings.Builder`, which has a nil.

## Scope
- in: a field, a local, a parameter, a result, a type argument (`List<StringBuilder?>`), `lateinit`, `?.`, `?:`, `!!`, `== null`, smart casts, templates (`null` is printed as `null`); the first part of Q866 (`x?.length` of a `ByteBuilder` that is already smart-cast)
- out: —

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] The Go of a `StringBuilder` that is not nullable is unchanged
- [ ] Definition of Done (CLAUDE.md) satisfied
