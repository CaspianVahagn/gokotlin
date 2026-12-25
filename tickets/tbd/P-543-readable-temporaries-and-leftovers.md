# P-543 · Readable Go: unnecessary temporaries, `_ = x` leftovers, `defer close(ch)`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | P-496 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
No temporary where nothing can change in between, and no leftovers.

## Evidence (0.19.0-alpha, gokt-physics; programs and Go output: `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- **PH-004:** `p.a + (m dot n) + p.b * (n dot n)` becomes three temporaries: a member of a value class that only reads `val`s changes nothing
- **PH-013:** `p.move(V(3.0))` is `_t1 := p.Move; _t1(NewV(3.0))`; a Go callback with a struct parameter is a literal inside a literal; a private `inline fun` whose calls are all inlined stays in the file
- **PH-005:** `retainAll { x -> }` leaves `_ = len(*xs)` and renames `x` to `element`; `removeAll { }` has the leftover too
- **PH-019:** `_ = red` behind a used local, in the initialiser of a top-level property only; also in a `val fib = sequence { var a = 0; ... }` (P-505)
- **PH-021:** `defer { ch.close() }` is `defer func() { close(ch) }()`; expected `defer close(ch)` where the operands cannot change later
- P-497 (review): `set.sortedByDescending { }` builds a slice and copies it again (`append([]*K{}, result_3...)`); `set.first()` is `loop: for { for ... { break loop }; panic(...) }`; `m.entries.first()` and `m.values.single()` make a slice of the whole map; `k := key_1` behind `key_1 := key_1.AsValue()`
- P-540 (review): `groups.mapValues { it.value.size }` makes `_t3 := rt.Entry[K, V]{Key: key, Value: value}` only to read `_t3.Value`
- P-531: `a.last().code - b.last().code` makes a temporary

## Scope
- in: one place that answers "has this call an effect" (constructors of value classes, members that only read `val`s, `strutil` functions), used by every pass that asks
- in: evaluation order stays Kotlin's: a counterexample test for each form that loses its temporary

## Acceptance criteria
- [ ] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [ ] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
