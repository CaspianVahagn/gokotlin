# P-708 · `Result.toString` of a failure ignores the `toString` of the exception

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The text of a `Failure(...)`, and of anything else that goes through `rt.ThrowableText`, is the `toString` of the exception.

## Evidence
Found by P-706 (probe `/var/tmp/sentinel/p706/noticed`). `class Told : Exception("t") { override fun toString() = "TOLD" }; println(runCatching<Int> { throw Told() })` prints `Failure(Told: t)`; JVM Kotlin prints `Failure(TOLD)`. The same for a `data class` exception. `rt.ThrowableText` calls `kotlinText()`, not the `String()` of the object; check the uncaught report and stack traces too.

## Scope
- in: the cases above
- out: other differences of names or enums

## Acceptance criteria
- [x] Golden with the output of JVM Kotlin, normal and `--prod` (or a diagnostic with `.kt:line:col`)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: `rt/throwable.go`: `ThrowableText` and `ThrowableBase.Error()` ask the `String()` of the most-derived object; `kotlinText` stays the text of `Throwable`'s own `toString`. Golden `exception_to_string`; the uncaught report compared by hand (probe `/var/tmp/sentinel/p708/u`).
- Deviations: none.
- Findings: P-726 (`super.toString()` of an exception is refused).
- Verification: the golden against JVM Kotlin (also `--prod`), `go vet` / `go test` in rt, goldens with exceptions.
