# P-111 · Stubs: a method that returns its own receiver type is non-null (fluent builders: `newInput().title("x").value(...)` without `!!`)

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 huh spike (Q456); optimisation / readability |
| Depends on | S5-04 |
| Route | drone |
| Spec | ADR-0009 |

## Goal
No `!!` chain and no `rt.NotNil(rt.NotNil(...))` nest for the Go builder convention.

## Scope
- in: in the stub generator, `func (r *T) M(...) *T` is bound with a non-null result and `returns = "!"` without the `rt.NotNil` wrap (decide whether the rule needs the receiver to be named in the doc / is checked by pointer identity at run time in debug builds); stubs of `huh`, `lipgloss`, `gin` regenerate; golden
- out: constructors (`NewInput()` may be nil by the rule only if documented; keep non-null when the Go function is `New*` returning a pointer, decide)

## Acceptance criteria
- [ ] `newInput().title("Name").description("d")` compiles and the Go is `huh.NewInput().Title("Name").Description("d")`
- [ ] existing goldens that bind such methods change only by dropped wrappers
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Q456. Today every link is `rt.NotNil(...)`; correctness is not at stake, readability is (Definition of Done 3).

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
