# P-880 · The companion of a superclass starts first

| Field | Value |
|---|---|
| Stage / WP | S9 |
| Depends on | P-875 |
| Route | major |
| Spec | docs/dialect.md (Objects and companions), ADR-0017 |

## Goal
The first use of a class starts the companions of its superclasses before its own, as the JVM does.

## Scope
- in: silently wrong order: `open class Base { companion object { init { println("base") } } }`, `class Sub : Base() { companion object { init { println("sub") } } }`, `Sub()` prints `sub`, `base`; the JVM prints `base`, `sub`. The constructor of `Sub` runs the companion of `Sub` first, the base constructor that of `Base`
- in: a read of a companion property of `Sub` alone, which on the JVM starts `Base` too, and a base companion that throws
- out: interfaces: the JVM starts one only for a default member

## Acceptance criteria
- [ ] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [ ] A class whose superclass has no lazy companion keeps its Go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-875 (2027-01-01), older than that work (the same with 0.22.5-alpha).
