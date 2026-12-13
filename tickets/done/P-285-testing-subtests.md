# P-285 · `gokotlin.testing`: rt.Subtest and T.subtest; `gokotlin.httptest`: T.testServer (spec 08 §6 phase 2)

| Field | Value |
|---|---|
| Stage / WP | stdlib workflow DSLs (spec 08, owner review 2026-12-13) |
| Depends on | P-277, P-278, P-284 |
| Route | scout |
| Spec | docs/spec/08-stdlib-dsls.md#6-testing--nethttphttptest--gokotlinhttptest-and-gokotlintesting |

## Goal
Crash-safe subtests and table tests, and a test server bound to the test's lifetime.

## Scope
- in: `rt.Subtest` (each `t.Run` func literal gets `defer rt.TestRecover(st)`, `rt/testing.go:22`), `t.subtest(name) { st -> }`, table tests as a `for` over data classes; `t.testServer(h)` with `t.Cleanup`
- out: an assertion library, `test("name") { }` (rejected, §7.3 #13)

## Acceptance criteria
- [x] e2e `kotlin_tests` / `kotlin_tests_failing`: a failing and a panicking subtest reported by name
- [x] rt table test for `Subtest`
- [x] docs page
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
P-278 could not list `testing.T.Context` non-null: the stubs declare `context()` only on the interface `testing.TB`, and `bind.nonNull` defaults do not resolve interface methods (Q689). `t.context()` stays `Context?` until that is solved; solve it here or keep the `!!`.
—
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.

## Completion note (2026-12-13)
- Summary: `rt.Subtest[T](t, name, f) bool` in `rt/testing.go` (generic over the type that has `Run(string, func(T)) bool`, so `rt` still does not import `testing`; `t.Run(name, func(st) { defer TestRecover(st); f(st) })`). New extension `stdlib/ext/testing/Testing.kt` (`gokotlin.testing`, header `// gokt-ext-go: testing`): `external fun rtSubtest` (`@GoName("Subtest", pkg = rt)`) and `inline fun T.subtest(name, block): Boolean`. `T.testServer(handler): Server` in `stdlib/ext/httptest/Httptest.kt` (`httptest.NewServer` + `t.Cleanup(func() { srv.Close() })`). No compiler change.
- `t.context()` stays `Context?` (Q689 kept open): the fix needs a non-null form for interface receivers in the binder, not a small change. A test writes `t.context()!!`; documented.
- Tests: rt `TestSubtest` (table: pass, assertion, other exception; with a fake runner), `TestSubtestGoesOn`, `TestSubtestRealT`; golden `test_subtest` (table with passing, failing and panicking rows, `t.testServer`); e2e `kotlin_tests` (`table` with `st.parallel()`, nested subtests, `testServerLivesWithTheTest`), e2e `kotlin_tests_failing` (`SubtestTest.kt`: `--- FAIL: TestFailingSubtests/fails` and `/panics`, `afterwards` still passes).
- Docs: `docs/dialect.md` (httptest table row and phase 2 line, kotlin.test "The Go test's `t`" with the subtest paragraph), CHANGELOG. Docs-site pages are left to the sentinel.
- Findings: Q723, Q724 in `docs/open-questions.md`; Q707 closed.
- Deviations: none. `rt.Subtest` is generic (not in the spec's sketch) because `rt` must not import `testing`.
- Verification: `(cd rt && go vet ./... && go test ./...)`, `goldenTest -Pcase=test_subtest`, `test_t_parameter`, `httptest_dsl`, `e2eTest -Pcase=kotlin_tests`, `kotlin_tests_failing`, `:stdlib:checkStdlibExt` pass.
