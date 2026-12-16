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
- [x] ADR with the chosen option, rejected ones and numbers (a prototype golden or hand-written Go for the goktmark `Segment` case).

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-332, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).

## Completion note
- Date: 2026-12-16
- Summary: [ADR-0055](../../docs/adr/0055-struct-values.md) (Proposed). Chosen: (1) a `value class` with several properties is a Go struct value
  with value receivers (Kotlin's own `FullValueClasses`, experimental in 2.4.21, already on in the IDE: FIR forbids `===` and mutation), `X?` the box in
  phase 1 and `rt.Opt[X]` in phase 2; (2) `Pair` / `Triple` results of non-inline functions and interface methods are Go multiple results, decided by the
  root declaration, null as a `nil` component (niche) or a trailing `ok`; (3) immutable Go structs (`time.Time`) held by value after P-310. Rejected:
  `@GoStruct` on data classes, `Pair` as a struct value, an opt-in `@GoResults` (fallback of Q811), per-site struct choice, the niche for value classes
  (kept in Q812). Follow-up tickets P-347 (phase 1, 0.10.x), P-348 (phase 2, 0.10.x), P-349 (phase 3, 0.11.0), P-350 (phase 4, 0.11.0, after P-310).
- Evidence:
  - FIR / fir2ir spike (reverted, not in the diff): `FullValueClasses` on in `Session.kt`, `ValueClassGuard` ignored: a three-property value class
    resolves and fir2ir generates `equals` / `hashCode` / `toString`; `===` is a FIR error, `copy` and `componentN` do not exist; the four single-property
    value-class goldens differ only in the `//line` of generated members (origin `GENERATED_FULL_VALUE_CLASS_MEMBER`).
  - Hand-written Go, `docs/research/2026-12-p332-struct-values/` (before = gokotlin output of `before/shapes.kt.txt`, after = the proposed Go):
    allocs/op 71 -> 7 (`ArrayList<Segment>`), 264 -> 72 (`Text.value` merges), 96 -> 0 (`open` pair + `Block` element), 136 -> 72 (`time.Time` field);
    costs: `Segment?` box 0 -> 1, a value through an interface in a non-inlined callee 0 -> 64 per 64 calls; `rt.Opt`-like nullable 0.
  - goktmark profile on a `/tmp` copy (project untouched): `_data.md` 19567 allocs/op, README `-gfm` 9247; per-site table and the counters
    (`lastOpenedBlock()` 3812 / 2602 non-null results per conversion) in the ADR; estimate after phases 1-3: ~11.3k / ~5.8k (upstream 10625 / 5936).
- Deviations: the brief says `-XXLanguage:+FullValueClasses` "is already on": it is on in the IDE model (Gradle plugin, ADR-0010 / ADR-0026), not in the
  compiler session (`Session.kt`); P-347 turns it on there. No golden added (the evidence is the Go module above, which builds and tests on its own).
- Findings added to docs/open-questions.md: Q811 .. Q816 (placeholders, to be numbered by the sentinel); Q790 row points at ADR-0055 / P-350.
- Verification: `(cd docs/research/2026-12-p332-struct-values && gofmt -l . && GOWORK=off go vet ./... && GOWORK=off go test -count=1 ./...)` clean / ok;
  `go test -run xxx -bench . -benchmem -count=3` in `before/` and `after/`: allocs/op and B/op identical across runs (table in the ADR);
  `goldenTest -Pcase=value_class` and `-Pcase=value_class_unsupported` PASS after the spike was reverted (`git diff -- compiler` empty).
