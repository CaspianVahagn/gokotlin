# P-740 · Two `Box(Unit)` are one element of a set

| Field | Value |
|---|---|
| Stage / WP | S3, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md |

## Goal
Two instances of a generic class whose fields all are of the type argument `Unit` are two objects.

## Evidence
Found by P-728 (probe `/var/tmp/sentinel/p728/u`): `class Box<T>(val t: T)`, `setOf(Box(Unit), Box(Unit)).size` is `1` in Go, `2` on the JVM. `*Box[struct{}]` points to a value of size zero.

## Scope
- in: generic classes whose fields all are of type parameters
- out: — (a `_ byte` in every such class would add padding to every other `Box<T>`; a diagnostic for the type argument `Unit` may be the better trade)

## Acceptance criteria
- [ ] Golden with the output of JVM Kotlin, or a diagnostic with line and column
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
2026-12-27: closed as won't fix (owner). Reason and workaround: Won't fix list of `CHANGELOG.md`; the limit is in `docs/dialect.md`.
