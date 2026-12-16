# P-354 · **Silently wrong.** `is` / `as` of a Kotlin interface with the method set of another type is structural (Q834)

| Field | Value |
|---|---|
| Stage / WP | follow-up of P-345 |
| Depends on | — |
| Route | major (type tests, interface codegen) |
| Spec | docs/dialect.md (type checks and casts, interfaces), S3-08 |

## Goal
`x is I` / `x as I` / `as? I` / `when (x) { is I -> }` for a Kotlin interface `I` answer as Kotlin does (nominal), also when `I`'s Go method set equals another type's.

## Problem
Go's type assertion is structural. Only sealed interfaces and open classes carry a marker method today. So `interface Deep : BufWriter` (no own members) makes `anon is Deep` `true` for every `BufWriter`, and a Kotlin interface over a Go interface whose methods are all direct (`interface S : fmt.Stringer`) is satisfied by Go values. Kotlin says `false` in both cases.

## Scope
- in: decide when a Kotlin interface needs a marker method (always? only when its method set equals another interface's / a Go interface's, computed per program?) and emit it on the interface and every implementer; type tests then use the marker. Measure the cost (one extra method per implementer; no allocs).
- out: Go-side `is` on stub interfaces (Go semantics are structural there, by design).

## Acceptance criteria
- [ ] golden `iface_nominal_type_test`: `object : BufWriter` is not `Deep`; a Go `*strings.Builder` is not `S : fmt.Stringer`; positive cases still true; `when` branches order-sensitive cases.
- [ ] no other golden output changes (Go diffs only: markers)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found in P-345 (golden `iface_go_writer_direct_call` dropped the case to avoid locking in wrong output). Check how sealed interfaces emit their marker (ClassCodegen) and reuse it.
