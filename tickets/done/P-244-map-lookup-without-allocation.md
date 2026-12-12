# P-244 · `m[k] ?: d`, `m[k] != null`, `m[k]?.let { }` as Go's `v, ok := m[k]` instead of a heap-allocated `rt.Lookup` box

| Field | Value |
|---|---|
| Stage / WP | Readable Go output (owner request 2026-12-12, measured over 399 goldens / 74k lines and genki gen/ 259 files / 100k lines) |
| Depends on | P-243 |
| Route | major |
| Spec | `rt.Lookup` (rt/null.go), elvis / safe-call / null-check lowering |

## Goal
Reading a map with a default allocates nothing and is the idiomatic Go comma-ok form.

## Scope
- in: the consumers elvis, `== null` / `!= null`, `?.let`/`?.` and smart cast after `if (m[k] != null)` of a `Map<K, V>` lookup; `getOrDefault` / `getOrElse` if they also go through `rt.Lookup`. Keep `rt.Lookup` where a real `V?` value escapes (stored, returned, passed).
- out: nullable primitives in general (escape analysis): record a Q row with an estimate instead.

## Acceptance criteria
- [ ] `inventory[sku] ?: 0` is `v, ok := inventory[sku]; if !ok { v = 0 }` (or an equivalent without `&`), a stored zero value is still not `null` (golden)
- [ ] rt.Lookup count in genki (65) and goldens (35) reported before/after; a Go benchmark in rt or a note with `go build -gcflags=-m` showing no escape for the new form
- [ ] Definition of Done (CLAUDE.md) satisfied, in particular item 3 (readable output) and 4 (`//line` mappings stay correct)

## Notes
Measured: `rt.Lookup` returns `&v`, one allocation per lookup.

Golden `.go` files change wholesale: regenerate with `-PupdateGolden`, but every `.out` (program output) must stay byte-identical, which is the behaviour check. `gokt/` (generated launcher) is regenerated with `./gradlew launcherSync`; `launcherCheck` must pass. Report before/after counts of the targeted patterns and total generated lines.

## Completion note
- Date: 2026-12-12
- Summary: a local `val v = m[k]` of a Go-map `Map<K, V>` whose `V?` is a box (what was `rt.Lookup`) is Go's comma-ok when every read of `v` is a null test or a smart cast to `V`.
  - `IrToGo.splitLookupsOf` finds these variables (per function, property initializers included). `variable()` declares `v, ok := m[k]` (`_` for the side nobody reads; the key struct of a data class key as in `containsKey`). The tests read `!ok` / `ok` (`operator`), and the smart casts read `v` (`typeOperator`).
  - Covered: the temporaries of `m[k] ?: d`, `m[k] ?: return`/`throw`, `m[k]?.let { }`, and the user's `val n = m[k]; if (n != null)`.
  - `if (m[k] != null)` / `== null` without a variable is `if _, ok := m[k]; ok {` (`lookupNullTest`, like `containsKey`).
  - `ExpressionToStatementLowering.unboxed` casts a branch's value to `T` when it is the box of a `T?` stored into or returned as a `T` (the `else` of an elvis is the bare temporary), so the value read is visible.
  - Any other read (the `Int?` passed, returned, stored, printed, compared with a value) keeps `rt.Lookup`. A stored zero stays non-null: `ok` is the presence.
- Deviations from ticket/spec (+ ADR link): the ticket's premise ("`rt.Lookup` returns `&v`, one allocation per lookup") holds only when the box escapes. `rt.Lookup` is inlined, and Go's escape analysis keeps a box that does not escape on the stack. The change is for readable Go; the speed gain is within noise (see Verification).
- Findings / open questions added to docs/open-questions.md: Q601 (nullable primitives in general: the measurement, and an estimate for a `(T, bool)` representation across calls).
- Verification:
  - `./gradlew goldenTest -PupdateGolden`: 472 passed; no `.out` changed.
  - New golden `map_lookup_comma_ok`: elvis with a default, `throw` and a second lookup in one function (`ok`, `ok_1`); `val` + test; `?.let` as a value and as a statement; `!= null` / `== null` in an `if`; a data class key; a mutable map in a loop. The stored `0` of `"pear"` prints `pear: 0`, `present pear=0`, `yes`, `has`, and the escaping `lookup(...)` / `show(m[k])` keep `rt.Lookup`.
  - `:compiler:backend:test`: green. `launcherSync` + `launcherCheck`: OK.
  - `rt.Lookup(` over the same 399 golden files as the baseline: 35 -> 27. The 27 left all pass the `Int?` on (`println(m[k])`, `rt.EqVal(m[k], 1)`, a returned `Int?`, the value of `m.remove(k)`).
  - Benchmark (scratch module over this tree's `rt`, `go test -bench . -benchmem -count 3`, Go 1.26):
    - old `rt.Lookup` + nil test: 21.6-24.6 ns/op, 0 B/op;
    - comma-ok: 20.2-24.3 ns/op, 0 B/op;
    - `rt.Lookup` whose box is stored: 25.6-32.8 ns/op, 8 B/op, 1 alloc/op.

    `go build -gcflags=-m`: `inlining call to rt.Lookup[...]` in both forms; `moved to heap: rt.v` only for the stored box.
