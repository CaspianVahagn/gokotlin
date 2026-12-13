# P-284 · `@Test fun x(t: T)`: a Kotlin test gets Go's `*testing.T` (spec 08 X7, ADR-0031 amendment)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md#07-cross-cutting-prerequisites; docs/adr/0031-kotlin-test-and-gokt-test.md |

## Goal
A `@Test` function may declare one parameter of type `go.testing.T`; it is the Go test's `t`.

## Scope
- in: frontend/backend: accept the parameter (today `unsupported: test function withT has parameters`), emit `func TestX(t *testing.T)` with the existing recover; ADR-0031 amendment (owner answer OQ1 2026-12-13: explicit parameter); hooks (`@BeforeTest`) unchanged
- out: subtests (P-285)

## Acceptance criteria
- [ ] golden `test_t_parameter` (+ diagnostics for a wrong parameter type or count)
- [ ] e2e `kotlin_tests` uses `t.tempDir()`, `t.cleanup { }`, `t.helper()`
- [ ] ADR-0031 amendment, `docs/dialect.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Probe P6/P7 shows the `t.*` calls already compile once `t` exists.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
