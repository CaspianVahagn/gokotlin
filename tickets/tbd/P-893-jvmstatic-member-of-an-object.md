# P-893 · `@JvmStatic` in an object: the arguments before the start

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x (proposed; a decision first) |
| Depends on | P-887 |
| Route | scout |
| Spec | ADR-0069, docs/dialect.md (kotlin.jvm annotations) |

## Goal
Decide whether the order of the JVM for a `@JvmStatic` member of an `object` is followed or is by design different.

## Scope
- in: `object O { init { println("O") }; @JvmStatic fun s(n: Int) = n }`, `O.s(log("a"))` prints `a`, `O` on the JVM, where the call is a static one that starts the class after the arguments; gokt prints `O`, `a`, as for a function without the annotation. The same for a write to a `@JvmStatic var`
- out: a companion (`@JvmStatic` and `@JvmField` make no difference there, P-887) and `@JvmField` in an object (the same order as here, probed)

## Acceptance criteria
- [ ] A golden compared with JVM Kotlin, or a line in the won't-fix list: ADR-0069 says that the annotations of `kotlin.jvm` have no effect
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-887 (2027-01-02), older than that work. Proposal: won't fix, with the line; the annotation is for Java callers.
