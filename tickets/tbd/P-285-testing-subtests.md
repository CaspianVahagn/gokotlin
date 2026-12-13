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
- [ ] e2e `kotlin_tests` / `kotlin_tests_failing`: a failing and a panicking subtest reported by name
- [ ] rt table test for `Subtest`
- [ ] docs page
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
—
Spec 08 is the contract: the API surface (§x.4), the expected Go (§x.3) and the Idea/Verdict table of the package section. Owner answers 2026-12-13: OQ1 explicit `t` parameter, OQ2 client as its own ticket later, OQ3 order of §7.2.
