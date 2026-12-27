# P-715 · **Silently wrong.** `Result` has no `equals`: `Result.success(1) == Result.success(1)` is false

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
Two results are equal when both hold an equal value, or both hold an equal exception, as on the JVM; `hashCode()` compiles.

## Evidence
Found by P-712, 2026-12-27 (Kotlin's `Result` is a value class over the value or its `Failure`, both have `equals` and `hashCode`).

```kotlin
println(Result.success(1) == Result.success(1))                        // JVM true, gokt false
println(listOf(Result.success(1)).contains(Result.success(1)))         // JVM true, gokt false
println(Result.success(1).hashCode() == 1.hashCode())                  // JVM true, gokt: diagnostic
```

`*rt.Result[T]` has no `Equals` and `HashCode`, so two of them are compared by identity.

## Scope
- in: `==`, `equals`, `hashCode`, elements of collections, keys of maps and sets; `Result.failure(e)` (equal when the exceptions are, for an ordinary one the same object)
- out: `Result` as a value class (S5-07 / S6)

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `rt.Result` has `Equals` and `HashCode` (value or exception, any type argument); `Result` declares `equals` / `hashCode` with intrinsics; a `Result` as a key is hashed (`TypeMapper.isHashKey`).
- Deviations: none.
- Findings: P-730 (`hashCode` of stdlib exceptions), P-731 (`Result<List<E>?>` of null).
- Verification: golden `result_equals` (new), `TestResultEquals`, JVM comparison normal and `--prod`.
