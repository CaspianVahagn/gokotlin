# P-707 · The text of a nested exception class lacks the outer name

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
A nested exception prints the name that JVM Kotlin prints, without the package.

## Evidence
Found by P-706 (probe `/var/tmp/sentinel/p706/noticed`). `class Outer { class Deep : Exception("d") }; println(Outer.Deep())` prints `Deep: d`; JVM Kotlin prints `Outer$Deep: d`. The same for a subclass nested in a sealed exception class. Decide whether this is a difference to document or to fix (`Kind()`).

## Scope
- in: the cases above
- out: other differences of names or enums

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, normal and `--prod` (or a diagnostic with `.kt:line:col`)
- [ ] Definition of Done (CLAUDE.md) satisfied
