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
- [x] golden `test_t_parameter` (+ diagnostics for a wrong parameter type or count)
- [x] e2e `kotlin_tests` uses `t.tempDir()`, `t.cleanup { }`, `t.helper()`
- [x] ADR-0031 amendment, `docs/dialect.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Probe P6/P7 shows the `t.*` calls already compile once `t` exists.
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: `TestLowering` accepts a `@Test` function with no parameter or exactly one of type `go.testing.T` (not nullable, no default); the generated wrapper's `t` gets that type and is passed on: `func TestX(t *testing.T) { defer rt.TestRecover(t); <hooks>; X(t) }` (top level, `subject.X(t)` in a class, `Obj.X(t)` in an object). The test function keeps the user's parameter name (`fun x(tt: T)` is `func X(tt *testing.T)`, called `X(t)`): two Go functions, no second `t`, no binding. `GoNames.receiver`: a class whose methods take `t: T` does not use that name for its receiver (`TimerTest` -> `tt`, the class initials), so the method's parameter stays `t` instead of becoming `t_`. Hooks unchanged (no parameters); `@Ignore` unchanged (`t.Skip`, the test is not called). `B` / `F` are out of scope (diagnostic: benchmarks and fuzz tests are not supported).
- Diagnostics (at the parameter): another type, also `T?` and `B` / `F`; a second parameter; a default value. At the function: an extension receiver, context parameters (new: these were silently accepted before), type parameters, `suspend`.
- Tests: golden `test_t_parameter` (`go test`, expected fail: file hook + `t.tempDir()` + `t.cleanup { }` + helper with `t.helper()`, another name `tt` with a plain `tt.run`, a helper failure reported at the caller's line, a test without `t` next to them, class `TimerTest` with `@BeforeTest` / `@AfterTest` and receiver `tt`, `@Ignore` with `t`, an object); golden `test_t_parameter_unsupported` (the diagnostics); e2e `kotlin_tests` (`usesTheGoTest(t: T)`: `t.tempDir()`, `t.helper()` in `assertDirectory`, `t.cleanup { }` in a plain subtest checked after it, `t.log`).
- Docs: ADR-0031 amendment (P-284), `docs/dialect.md` (kotlin.test table row, "The Go test's `t`" paragraph, not provided list, httptest phase 2 line). Docs-site pages are left to the sentinel (outline in the major report).
- Findings: Q705..3 in `docs/open-questions.md` (receiver/parameter clash in general, hook diagnostic position, plain `t.run` and assertions).
- Deviations: none from the ticket; the receiver naming rule is an addition for readable Go (DoD 3), recorded in the ADR amendment.
- Verification: `goldenTest -Pcase=` `test_t_parameter`, `test_t_parameter_unsupported`, `test_basic`, `test_coroutines`, `test_failure`, `test_fresh_instance`, `test_go_names`, `test_hooks`, `test_assertions`, `test_assert_not_null`, `httptest_dsl` pass; `e2eTest -Pcase=kotlin_tests` pass; `:compiler:backend:test` pass.
