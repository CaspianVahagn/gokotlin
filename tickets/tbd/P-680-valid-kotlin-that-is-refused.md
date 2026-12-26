# P-680 · Valid Kotlin that is refused: three old findings

| Field | Value |
|---|---|
| Stage / WP | S3, after 0.20.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md; Q667, Q810, Q1241 |

## Goal
Each of these compiles and gives the result of Kotlin.

## Evidence
Still so with the released 0.20.0-alpha (2026-12-26):
- Q667: `inline fun u(c: Color): Int = 5`, `u(Color.RED)`: `unsupported: GetEnumValue`
- Q810: `xs as Any?`, `xs is Any` with `xs: List<Int>?`: `unsupported: cast from kotlin.collections.List? to kotlin.Any?`
- Q1241: `x?.isEmpty()` with `x: Array<String>?`: `unsupported: implicit cast from kotlin.Array? to kotlin.Array`; `y in listOf(1, 2)` with `y: Int?` (check whether it is still refused, the first error hid it)

## Acceptance criteria
- [ ] Goldens with the output of JVM Kotlin, normal and `--prod`
- [ ] the three questions closed
- [ ] Definition of Done (CLAUDE.md) satisfied
