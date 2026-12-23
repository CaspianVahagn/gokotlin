# P-462 · **Silently wrong.** A null function value stored in an `Any?` is not `null`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, noticed in P-461, confirmed by the sentinel 2026-12-23) |
| Depends on | P-461 |
| Route | scout |
| Spec | docs/dialect.md (nullable types; function values) |

## Goal
A nullable function value that is null stays null when it becomes an `Any?`, a type parameter value or an element of a `List<Any?>`.

## Scope
- in:
  - Repro: `val n: (() -> Unit)? = null; val a: Any? = n; println(a == null)` prints `false`, Kotlin `true`. Go puts the nil func into a non-nil interface.
  - Every conversion of a nullable function type to `Any?`: assignment, argument, return, `List<Any?>`, `?:`, `?.let`, a string template. See how a nullable collection or class pointer does it.
  - Also noticed: `fun <T> id(t: T) = t; listOf<(Int) -> Int>(::id).contains(::id)` generates Go that does not type-check (`cannot infer T`).
- out: function identity (P-461).

## Acceptance criteria
- [ ] Golden, output identical to JVM Kotlin (run it).
- [ ] dialect.md, CHANGELOG; Definition of Done (CLAUDE.md) satisfied.
