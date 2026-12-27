# P-735 · Go that does not compile: `toString()`, `hashCode()` or `equals()` of the result type `Nothing`

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
Such a class compiles, or the declaration is a diagnostic.

## Evidence
Found by P-724, 2026-12-27.

```kotlin
class S { override fun hashCode(): Nothing = error("h"); override fun toString(): Nothing = error("s") }
fun main() { println(S()); println(runCatching { S().hashCode() }.isFailure) }
```

`NewS().String() (no value) used as value`. Note: the JVM does not override `Any`'s method with one of the result `Nothing` (`println(S())` prints `S@...`), so P-724 left these three alone.

## Scope
- in: the three members of `Any`

## Acceptance criteria
- [x] Golden, or a diagnostic with a position
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `NothingOverrideLowering` reports a declared `toString`, `hashCode` or `equals` of `Any` with the result type `Nothing`, with the result to declare.
- Deviations from ticket/spec: none.
- Findings / open questions added to docs/open-questions.md: none.
- Verification: golden `any_member_of_nothing`; the way out (normal result, body throws) probed against JVM Kotlin, normal and `--prod`.
