# P-487 · Override for one type argument of a member with `T?`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-480 |
| Route | major |
| Spec | docs/dialect.md; ADR-0003 |

## Goal
`interface Source<T> { fun next(): T? }`, `class Ints : Source<Int> { override fun next(): Int? }` compiles.

## Evidence
Q1222: a diagnostic with a position since P-480, Go that did not compile before. The way out is `fun next(): T` with `Source<Int?>`.

## Scope
- in: the override gets the `rt.Opt[int]` of the member it implements, as `TypeMapper.optParam` / `optReturn` do for a `Segment?`; results, parameters, properties; calls through the class and through the interface

## Acceptance criteria
- [ ] goldens with the output of JVM Kotlin
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
