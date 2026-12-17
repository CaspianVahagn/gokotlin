# P-380 · Fixed-size arrays: a never-resized `val` lookup table as a Go array (`[256]bool`) (P-368 owner decision)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368 cause 7) |
| Depends on | owner decision (ADR) |
| Route | research (ADR draft) -> major |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 7, "Owner decisions"), ADR-0055 (value rules), ADR-0019 (nil collections) |

## Goal
`val triggerable = BooleanArray(256)` (a property or top-level value that is never reassigned and never escapes as a slice) is a Go `[256]bool`, indexed without a slice-header load, and without a bounds check when the index is masked (`c and 0xff`).

## Scope
- in: ADR draft first: which declarations qualify (constant size, `val`, not passed where a `BooleanArray` / slice is expected, or passed as `arr[:]`), element types (`Boolean`, `Byte`, `Int`, `Char`, object references), what `.size`, iteration, `copyOf`, `fill` become, how a library API exposes it. Then the lowering.
- out: `Array<T>` of generic size, local arrays (Go keeps them on the stack already when they do not escape; measure first).

## Acceptance criteria
- [ ] ADR accepted by the owner.
- [ ] golden `fixed_size_array_table` (with `.escape`): the qualifying and the non-qualifying forms.
- [ ] goktmark `triggerable` / `charFlags` / `htmlEscapeTable` as Go arrays; bench A B B A (the P-368 scratch experiment measured -2 to -5 % / -2.5 % for `triggerable` alone); `-d=ssa/check_bce` shows the bounds check gone in `parseBlock`.
- [ ] Definition of Done (CLAUDE.md) satisfied.
