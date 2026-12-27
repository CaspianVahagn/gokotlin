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
- [x] Closed as a documented difference: no change of the output, so no golden (docs/dialect.md, Won't fix list in CHANGELOG.md)
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-27
- Summary: closed as a documented difference, no code change. `docs/dialect.md` states for `ClassName@hash` that a nested class prints `Item`, not `Box$Item`, and no package, and for the text of an exception the simple class name; `::class.simpleName` says the same. The text of exceptions now names the nested case. The JVM's name is the binary name with the package, so the outer name without the package would match neither.
- Acceptance: no golden, the output is the documented one.
- Verification: none beyond the reading of the documentation.
