# P-460 · **Silently wrong.** `==`, `contains`, `indexOf` on a Go slice field of structs compare fresh copies: never equal

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, noticed in P-452, confirmed by the sentinel 2026-12-23) |
| Depends on | P-443, P-452 |
| Route | major |
| Spec | docs/dialect.md ("The elements of a Go slice field", P-443; "A Go map field with struct values", P-452) |

## Goal
A comparison by identity of the copied elements of a Go slice of structs is reported, never silently false.

## Scope
- in:
  - Repro with `go.encoding.xml.StartElement` and one `Attr` in `s.attr`:

    | Kotlin | Generated Go | Prints |
    |---|---|---|
    | `s.attr == s.attr` | `rt.Equals(rt.OrEmpty(rt.PtrAll(s.Attr)), rt.OrEmpty(rt.PtrAll(s.Attr)))` | `false` |
    | `val a = s.attr[0]; s.attr.contains(a)` | `slices.Contains(rt.PtrAll(s.Attr), a)` | `false` |
    | `s.attr.indexOf(a)` | `slices.Index(rt.PtrAll(s.Attr), a)` | `-1` |

  - The rule that P-452 has for `==` of a Go map of structs (a diagnostic that names what to compare instead) for slices of structs too, and for every operation that compares elements by identity: `contains` / `in`, `indexOf`, `lastIndexOf`, `remove(element)`, `containsAll`, `minus`, `distinct`, `toSet`, `containsValue` of a map. `any { it.name == "x" }` and `indexOfFirst { }` stay as they are.
  - A slice whose elements compare by value in Kotlin (`[]uint32`, `[][]byte` per its own rule) is not affected; check `[]error`.
- out: giving Go structs value equality (ADR-0055).

## Acceptance criteria
- [ ] Golden with the diagnostics for each operation, for slices and maps.
- [ ] No new diagnostic in the sample projects (nats-gokt, gokt-mqqt, goktmark, gokt-realword, eva) or in an existing golden without a review of the case.
- [ ] dialect.md, CHANGELOG; Definition of Done (CLAUDE.md) satisfied.

## Notes
- `lower/GoSliceFieldLowering.kt`: `visitFunctionAccess`, the `EQUALS` branch of `GoSlices.MAP`.
