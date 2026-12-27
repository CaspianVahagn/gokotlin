# P-709 · Enum: `name` / `ordinal` as interface members, an entry body that reads its own `val`

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
Both compile, or have a diagnostic with a position that says what to write.

## Evidence
Found by P-705 (probe `/var/tmp/sentinel/p705/noticed`). (1) `interface Named { val name: String }; enum class Impl : Named { I }` used as a `Named` is an internal error (`Impl does not implement Named (missing method Name)`). (2) `A { override val sign = 1; override fun apply(x: Int) = x + sign }` is `unsupported: call of <get-sign>: a property of an enum entry body has no Go form`. (3) `super.hint()` in an entry body is a diagnostic since P-705 (was an internal error); the body of the enum member could be a function that the entry calls.

## Scope
- in: the cases above
- out: other differences of names or enums

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod` (or a diagnostic with `.kt:line:col`)
- [ ] Definition of Done (CLAUDE.md) satisfied
