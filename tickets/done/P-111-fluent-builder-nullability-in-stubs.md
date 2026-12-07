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
- [x] `newInput().title("Name").description("d")` compiles and the Go is `huh.NewInput().Title("Name").Description("d")`
- [x] existing goldens that bind such methods change only by dropped wrappers
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Q456. Today every link is `rt.NotNil(...)`; correctness is not at stake, readability is (Definition of Done 3).

## Completion note
- Date: 2026-12-07
- Summary: the stub generator (PackageStub `isFluent` / `isConstructor`) binds the result as non-null for a pointer-receiver struct method with parameters returning its own `*T`, and for a `New*` function returning a pointer to a struct of its package; a doc that mentions `nil`, no parameters, promoted/interface/override methods keep `T?`. Binding cache DATA_REVISION 8. Goldens `go_result_tuple`, `import_alias_go`, `use_go_closer` re-blessed: only the `rt.IfaceOrNil[io.Reader](...)` wrapper (and its unused import) around `strings.NewReader` / `bytes.NewBufferString` is dropped. New e2e `go_fluent_builders`; `go_generic_structs` and the huh spike are written without `!!` and build (spike: `go vet` clean).
- Deviations from ticket/spec (+ ADR link): rule is a shape heuristic with a doc `nil` opt-out and a "has parameters" condition, no run-time identity check (ADR-0009 amendment P-111 weighs the risk).
- Findings / open questions added to docs/open-questions.md: none; Q456 resolved.
- Verification: `check` + `e2eTest` BUILD SUCCESSFUL (321 golden, 9 export, 16 e2e passed).
