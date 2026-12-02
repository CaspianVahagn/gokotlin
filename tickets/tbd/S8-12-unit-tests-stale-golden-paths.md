# S8-12 · Unit tests read the pre-S8-04 golden paths; the build cache hid the failures

| Field | Value |
|---|---|
| Stage / WP | S8 (plan), follow-up of S8-04 |
| Depends on | S8-04 (the per-case layout, already in the tree; its pending GUI check does not block this) |
| Route | drone |
| Spec | tickets/tbd/S8-04-ide-golden-per-case.md (layout `tests/golden/<case>/<case>.kt`); CLAUDE.md Commands |

## Goal
`./gradlew check --rerun-tasks --no-build-cache` is green again, and a change under `tests/` re-runs the unit tests that read it.

## Scope
- in: the 5 tests that fail on a clean HEAD (`9063da7`, verified 2026-12-02 with `--rerun-tasks --no-build-cache`): they still read flat paths such as `tests/golden/hello.kt` / `fib.kt`
  - `:compiler:frontend-bridge` `FrontendBridgeTest` "fib resolves arithmetic and comparison against the stdlib"
  - `:compiler:driver` `DriverTest` "output is deterministic", `ExpressionLoweringTest` "every temporary is used", `IsolationTest` "irDump prints the user file IR calling println from the stdlib", `LineCoverageTest` "every function and statement of the committed cases carries a source position"
- in: declare the test inputs (`tests/golden`, `tests/debug`, `stdlib/src`, whatever each test reads) on the `test` tasks of `compiler/*` (`inputs.dir(...)` with `PathSensitivity.RELATIVE`), so Gradle's build cache (`org.gradle.caching=true`) cannot replay a stale green result
- in: if several tests resolve case paths, one shared helper (case name → `tests/golden/<case>/<case>.kt`)
- out: changing golden cases or the runner

## Acceptance criteria
- [ ] `mise exec -- ./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` green
- [ ] touching a file under `tests/golden/` makes `:compiler:driver:test` run again (not FROM-CACHE / UP-TO-DATE)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Found during the P-14 review: the handoff's "gate green" and the S8-09 gate run were cache hits for these tasks. Until this is done, verify with `--rerun-tasks --no-build-cache`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
