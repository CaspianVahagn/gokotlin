# P-332 · Research: struct values for small classes, multiple results for `Pair` / `Triple` (MK-04, Q790)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | P-331 |
| Route | research → major (ADR) |
| Spec | docs/dialect.md (classes, value classes, data classes), Q790, P-310 |

## Goal
Decide how gokotlin can give small immutable types (`Segment(start, stop, padding)`, `Pair<Int, Int>` results) Go's value semantics (no heap allocation, `[]Segment` contiguous), and write the ADR.

## Scope
- in: options: multi-property value classes (`-XXLanguage:+FullValueClasses` is already on; today reported unsupported); an annotation (`@GoStruct`) for final data classes without identity use; `Pair`/`Triple` return values as Go multiple results; Go structs held by value from bindings (`time.Time`, Q790). For each: semantics (identity, `===`, nullability = pointer?), interop, generics, cost in the compiler. Measure with goktmark: allocs/op are 3.7x upstream's (38.9k vs 10.6k on `_data.md`), mostly Segment / SingleLineValue / Pair.
- out: implementation (follow-up tickets from the ADR).

## Deliverables
- `docs/adr/NNNN-struct-values.md` (new), follow-up tickets.

## Acceptance criteria
- [ ] ADR with the chosen option, rejected ones and numbers (a prototype golden or hand-written Go for the goktmark `Segment` case).

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-332, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).
