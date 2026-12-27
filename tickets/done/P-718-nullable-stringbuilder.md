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
- [x] Golden with the output of JVM Kotlin, normal and `--prod`
- [x] The Go of a `StringBuilder` that is not nullable is unchanged
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `StringBuilder` joins the stdlib classes whose Go pointer is nil-able (`NIL_POINTER_STDLIB`); null prints `null` through `rt.ToString`; `==` / `===` of two builders are Go's `==`; `TypeMapper.hasNil` counts the pointer classes of that set, so a generic `T?` of a `StringBuilder`, `Regex`, ... is the pointer and no box of it (`first(listOf(sb))` printed an address). The first part of Q866 (`x?.length` of a smart-cast `ByteBuilder`) compiles already; golden `byte_builder_nullable` extended.
- Deviations: `==` / `===` of builders that are not nullable work too (were diagnostics).
- Findings: P-719 (the other identity members).
- Verification: goldens `string_builder_nullable` (new), `byte_builder_nullable`, JVM comparison normal and `--prod`.
