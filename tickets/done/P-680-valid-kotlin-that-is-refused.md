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
- [x] Goldens with the output of JVM Kotlin, normal and `--prod`
- [x] the three questions closed
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-26
- Summary:
  - Q667: `ReturnableBlocks` and `UnreadTemporaries` take an enum entry as a read. An object is dropped or moved as a mere value only when its first use runs nothing (`isInertObject`, `lower/Evaluation.kt`); an unread one whose initialiser does something is a statement (`ClassCodegen.objectStatement`).
  - Q810: `IrToGo.upcastToAny` answers a test or cast to `Any` that no run-time test takes; `WhenLowering` keeps `is Any` of such a subject out of a type switch.
  - Q1241: the implicit cast of an `Array<T>?` to `Array<*>` is the slice itself. `y in listOf(1, 2)` with `y: Int?` compiled already; the message of the probe was `y in intArrayOf(..)`, which Kotlin refuses too.
  - Goldens `unread_inline_arguments`, `cast_collections_to_any`, `safe_call_nullable_array`.
- Deviations: none.
- Findings / open questions: Q1420 (P-671), Q1421 (P-672).
- Verification: see the scout report; the programs of the three goldens print what JVM Kotlin prints, built normally and with `--prod`.

