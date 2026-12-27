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
