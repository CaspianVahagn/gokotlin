# P-728 · Two instances of a class without fields are one object

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
`E() === E()` of `class E` is `false`, as in Kotlin.

## Evidence
Found by P-726 (probe `/var/tmp/sentinel/p726`, before and after it): a class without fields is `struct{}` in Go, and Go gives every zero-size allocation one address. `val a = E(); println(a == E())` prints `true`,
`setOf(E(), E()).size` is `1` and `a.hashCode() == E().hashCode()` is `true`; JVM Kotlin prints `false`, `2`, `false`. An open class is not affected (its struct holds `self`).

## Scope
- in: `==`, `===`, `hashCode`, sets and maps of instances of a final class without fields that the program constructs (also anonymous objects and classes that only implement interfaces)
- out: empty arrays (Q803), `object` declarations (one instance)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod`
- [ ] Only classes whose identity can be observed change their Go, or the cost is stated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: the struct of a final `class` (also anonymous and local ones) without any field is `struct { _ byte }`, with a comment (`codegen/ClassCodegen.kt`, `declare0`). `object`, companion, open classes (they hold `self`), value and enum classes are unchanged.
- Deviations from ticket/spec: no analysis of who observes identity. It would have to follow every instance through interfaces, type arguments, collections, data class properties, `Any` and Go libraries, and a library cannot know its consumers; one hole is silently wrong Go. Cost of the simple rule, stated: one 1-byte allocation for an instance that escapes (none for one that does not), two lines in the struct; 158 expected files of 149 existing goldens changed, only by the field. Never-constructed and test classes get it too.
- Findings: `Box(Unit)` of a generic class is still of size zero (P-740). `Any()` is refused by the compiler, so `Any()` locks and markers do not arise.
- Verification: golden `identity_no_fields` (normal and `--prod`); a probe against JVM Kotlin SAME and SAME-PROD; 196 related goldens; backend, driver and frontend-bridge unit tests; `launcherSync` (`gokt/tui/Theme.go` has the field) and `launcherCheck`.
