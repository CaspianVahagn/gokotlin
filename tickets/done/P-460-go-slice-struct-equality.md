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
- [x] Golden with the diagnostics for each operation, for slices and maps.
- [x] No new diagnostic in the sample projects (nats-gokt, gokt-mqqt, goktmark, gokt-realword, eva) or in an existing golden without a review of the case.
- [x] dialect.md, CHANGELOG; Definition of Done (CLAUDE.md) satisfied.

## Notes
- `lower/GoSliceFieldLowering.kt`: `visitFunctionAccess`, the `EQUALS` branch of `GoSlices.MAP`.

## Completion note
2026-12-23.

- `CopyWrites` in `lower/GoSliceFieldLowering.kt` has a flow graph of the copies that a value may hold. The new inner class `Comparisons` uses it: a comparison (`==`, `===`, `equals`, `contentEquals`, `contains` / `in`, `indexOf`, `lastIndexOf`) is an error when one operand holds only copies of a Go slice or map of structs that did not escape, and the other operand holds none of these. `remove`, `-=`, `containsAll`, `minus`, `containsValue`, `assertEquals`, `assertContentEquals` are inlined at that point and are covered by the same rule. What the graph does not know makes a comparison possible, so nothing is reported on a guess.
- Accepted as before: the elements of a list read once (`val l: List<Attr> = s.attr; l.contains(l[0])`), a list that may hold an element of another origin, a comparison with an empty list or `null`, members (`any { }`, `map { }`).
- A function that compares its parameters is judged per call, with a warning at the call (`has(s.attr, s.attr[0])`), not an error: the function is right for its other callers.
- `distinct`, `toSet`, `groupBy { it }`, `associateBy { it }` were already reported (no Go struct as a map key, P-18); golden added.
- Checked: `[]error`, `[]uint32`, `[][]byte` compare right (`contains`, `indexOf`, `==`) and are not affected.
- Deviations: the `==` branch of Go maps (P-452) keeps its own message. No ADR; amendment in ADR-0009.
- Not reported, false in Go: a copy kept in a property or in a `var` of a loop and compared with a later read of the slice; structs in a `List<Any>`; `hashCode()` of two reads. The first two are in dialect.md.
- Finding: lists of lambdas are never equal to themselves (`val l = listOf(f); l == l`, `l.contains(f)`), with and without Go; not part of this ticket.
- Tests: goldens `go_struct_identity_unsupported`, `go_struct_identity`, `go_struct_set_unsupported`; e2e `go_map_struct_fields` extended.
- Verification (targeted): 248 golden cases (every case that imports a Go package or declares a library override) pass, no existing golden changed; e2e `go_slice_func_fields`, `go_map_struct_fields`, `nats_client`, `third_party` pass; launcher check up to date; copies of nats-gokt, gokt-mqqt, goktmark, gokt-realword, eva build without a new diagnostic. The full gate is pending at the sentinel.
