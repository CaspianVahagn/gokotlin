# P-377 · `is` / `as` / `as?` to a Kotlin interface still call `runtime.assertE2I2` (Q880, P-369 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368 / P-369) |
| Depends on | P-369 |
| Route | major (codegen: statement-level lowering of type tests) |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 1), Q880 |

## Goal
A type test or cast to a Kotlin interface target costs Go's per-site cached assertion, as a class target already does after P-369.

## Scope
- in: `x is I`, `x as I`, `x as? I` where `I` is a Kotlin (or Go) interface and the target is not a type parameter or `ByteArray`. P-369 made `rt.Is` / `As` / `AsOrNil` inlinable, but instantiated through a generic shape an interface target still goes `runtime.assertE2I2` -> `getitab` -> `itabTableType.find`. Options: emit the comma-ok assertion at the site where the expression is a statement or a condition (`if _, ok := x.(I); ok`), hoist an `as` into a statement before its use, or a non-generic helper per interface in the output package. Pick by `-gcflags=-S` evidence.
- out: class targets (done in P-369), type-parameter targets (keep `IsView` ...).

## Acceptance criteria
- [ ] golden `cast_interface_site` (with `.escape`): `is`, `as`, `as?` of an interface target as a condition, an expression and an argument; CCE / NPE messages unchanged.
- [ ] `go build -gcflags=-S` of the golden: no `runtime.assertE2I2` / `getitab` call for the covered forms (quote in the completion note).
- [ ] goktmark profile (idle machine): `itabTableType.find` share down from 1.5 % / 2.4 % (P-368 note), allocs unchanged.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
`rt.As` sits at inline cost 80 exactly (P-369 comment and `cast_inline.escape` pin): do not grow it.
