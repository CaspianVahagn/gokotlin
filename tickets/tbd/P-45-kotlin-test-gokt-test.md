# P-45 · `kotlin.test` and `gokt test` (split from P-03)

| Field | Value |
|---|---|
| Stage / WP | S8 (plan S8.3) |
| Depends on | R-01; **owner decision 1** below; P-03 (command table) for the CLI word |
| Route | research → scout (the design is in ADR-0031, Proposed) |
| Spec | gokotlin-implementation-plan.md S8.3; ADR-0031; docs/spec/07-test-harness-and-cli.md |

## Goal
A gokotlin project has Kotlin tests: `@Test fun x()` below `src/test/kotlin` becomes `func TestX(t *testing.T)` in a `_test.go` file next to the generated package, `gokt test` runs them with `go test` and failures point at `.kt` lines.

## State today
- The e2e projects (`tests/e2e/*/app_test.go`) are tests **written in Go** next to the generated code; `./gradlew e2eTest` runs `go test -race ./...`. There is no `kotlin.test` in `stdlib/` (no `@Test`, no `assertEquals`).
- `ProjectLayout.load` reads only `src/main/kotlin`; the Gradle plugin disables the JVM `test` task unless `-PideProbe`. A user cannot run a Kotlin test at all.
- Go reports `t.Fatalf` positions from `runtime.Caller`, which honours `//line`: a failure raised in a generated `_test.go` that carries `.kt` `//line` directives prints the Kotlin line with no extra work (to be verified in the first spike).

## Scope
- in: stdlib package `kotlin.test` as gokotlin sources: `@Test`, `@BeforeTest` / `@AfterTest` (as per-test setup in the generated function), `@Ignore` (`t.Skip`), `assertEquals`, `assertNotEquals`, `assertTrue`, `assertFalse`, `assertNull`, `assertNotNull`, `assertFails`, `assertFailsWith<T>`, `fail`, `assertContentEquals`; message of a failure is `expected:<..> but was:<..>`; the context `t` reaches an assertion either through an implicit rt global per goroutine or a hidden parameter (decision 2)
- in: test sources `src/test/kotlin` compiled in the same Go packages as `src/main/kotlin`, output `_test.go` files (generated with `// Code generated` header, `//line` per statement); a project's own package-private access works because the generated files share a package
- in: `gokt test [-- go test flags]`: builds, then `go test ./... ` with `GOWORK=off`, exit code of `go test`; `-run`, `-race`, `-v` passed through; Gradle task `goktTest`
- in: a test class form (`class FooTest { @Test fun ... }`, one instance per test) and top-level `@Test fun`
- in: golden cases for the test lowering (`.go` + `_test.go` expected files, a `.test` marker that runs `go test`), e2e: a project whose tests are Kotlin
- out: parameterized tests, test lifecycle annotations of JUnit 5, coroutine tests (`runTest`, ADR-0029 has no virtual time), mocking, coverage, `go test -bench` mapping; kotlin.test assertions that need reflection

## Deliverables
- `stdlib/src/kotlin/test/*.kt`; lowering `compiler/backend/.../` (test discovery + `_test.go` emission); `cli` `test` command + `ProjectLayout` test sources; `gradle-plugin` task `goktTest`; golden runner support for `_test.go`; ADR-0031 accepted; `docs/dialect.md` chapter "Testing"

## Acceptance criteria
- [ ] ADR-0031 accepted (owner decisions below answered)
- [ ] a failing `assertEquals` prints `file.kt:<line>` of the assertion (verified in an e2e test that expects a failing sub-run through a negative case)
- [ ] `gokt test` runs `-race` clean on a coroutine test project (no `runTest`, uses `runBlocking`)
- [ ] output deterministic; `gofmt -l` / `go vet` clean on `_test.go` files
- [ ] Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = (c) `gokt test` = build + `go test ./...` in the first release, Kotlin `@Test` through `go test` when kotlin.test lands. #2 = (c) assertions panic with an `rt` `AssertionError`, the generated `TestX` recovers into `t.Fatalf`. #3 = (a) `src/test/kotlin` into the same Go package as `_test.go`. #4 = (a) a fresh instance per test.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | What does `gokt test` mean | (a) run Kotlin `@Test` functions through `go test` (plan S8.3); (b) only `go test ./...` after a build, tests stay hand-written Go (what `e2eTest` does today); (c) both: (b) in the first release, (a) when kotlin.test lands | (c): (b) is a few lines and unblocks users now; (a) is the real feature and is the L part of this ticket. The command word is the same, so (b) is not wasted |
| 2 | How does an assertion find `*testing.T` | (a) a hidden parameter on every `@Test` function and on assertion helpers that call it (explicit, no global; needs the lowering to thread `t` through test helper functions: a user helper that asserts must be `@Test`-scoped or take a scope receiver); (b) a goroutine-local current test in `rt` (`runtime/debug`-style goid map, or the `testing.T` stored in a context value) so any function can assert; (c) assertions `panic` with a `rt` `AssertionError` (`Throwable`) and the generated `TestX` wrapper `recover`s into `t.Fatalf` | (c): consistent with the exception model (D-series: Kotlin exceptions are panics), helpers can assert anywhere, `assertFailsWith` is the normal `try`/`catch`, no goroutine-local tricks; one recover per generated test function. The failure position comes from the stack of the `AssertionError` (`//line` aware). (a) rejected as it infects every helper signature |
| 3 | Test sources location and package visibility | (a) `src/test/kotlin`, generated into the same Go package as `_test.go` (internal access); (b) a separate `_test` Go package (black-box only) | (a): matches Kotlin's `internal` and Go's in-package tests, and the generated packages are already one-per-Kotlin-package |
| 4 | Test class instances | (a) fresh instance per test (JUnit/kotlin.test semantics); (b) one per class | (a): the semantic Kotlin users expect |
