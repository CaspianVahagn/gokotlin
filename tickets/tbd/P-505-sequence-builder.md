# P-505 · `sequence { yield(x) }` and `iterator { }`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0023 and ADR-0029, amendments.

## Goal
A sequence can be written with `yield` / `yieldAll` (closes Q214 for sequences).

## Notes
Research: `docs/research/2026-12-stdlib-audit/adr-sequences.md` (A1-A4, experiments E1-E4). A Go `iter.Seq` is a push function: `sequence { yield(1) }` is `func(yield func(int) bool) { if !yield(1) { return } }`, without a coroutine and without a `ctx`. The reason in ADR-0023 (no suspend lambdas) is out of date.

## Scope
- in: `yield` in loops, branches, `try`, lambdas of inline functions; `yieldAll` of a collection, a sequence and an iterator; infinite sequences; an early end by the consumer (`take`, `first`): code behind the last `yield` does not run
- in: a `catch` around a `yield` never sees an exception of the consumer (also `use { }` and `runCatching`)
- in: `@RestrictsSuspension` on `SequenceScope`, so that `delay()` in the block is Kotlin's own error
- in: helper functions on `SequenceScope` (A2), `finally` on an early stop (A3); a `yield` in a `finally` is a diagnostic
- out: `iterator { }`, `seq.iterator()`, `asIterable()` (A4: they need `iter.Pull`, and nobody would call `stop`); their message names a way out and no longer says that the dialect has no suspend functions

## Acceptance criteria
- [ ] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [ ] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [ ] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [ ] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/sequences.mdx`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (2)
```kotlin
sequence { yield(1); yieldAll(listOf(2, 3)) }.toList()
iterator { yield(1) }.next()
```

## Completion note
