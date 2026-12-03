# P-48 · Gradle tasks with inputs and outputs (split from P-04)

| Field | Value |
|---|---|
| Stage / WP | S8 (plan S8.2), ADR-0026 follow-up |
| Depends on | P-04 (the digest of build inputs, option A) |
| Route | scout |
| Spec | ADR-0026 item 6 ("the tasks never run up to date"), P-04 options A and B |

## Goal
`goktBuild`, `goktStubs` and `goktRun` are up to date when nothing that affects the output changed, and `gen/` can come from the Gradle build cache.

## Scope
- in: declare inputs (Kotlin sources, `go.mod`, `go.sum`, the toolchain classpath, `gokotlin {}` values, `GOFLAGS`/`GOTOOLCHAIN`/`GOPROXY` as inputs, the content of local `replace` targets via a shared function with P-04) and outputs (`gen/`, `build/gokt/bindings`); `@CacheableTask` only for `goktBuild` and `goktStubs` (not `goktRun`/`goktDebug`, which run a program)
- in: TestKit: second `goktBuild` is UP-TO-DATE; editing a `.kt`, `go.mod`, a replaced module, or the toolchain version re-runs it; FROM-CACHE after `clean` with the build cache on
- in: the generated `gen/` must not contain absolute paths in the normal (non-debug) build, otherwise a cache hit from another checkout is wrong: verify (`LinePaths.RELATIVE` is the default, debug mode is machine specific and must be excluded from caching)
- out: the digest itself (P-04); a daemon (P-49)

## Acceptance criteria
- [ ] the TestKit cases above in `gradle-plugin` tests; `./gradlew -p gradle-plugin check` green
- [ ] debug builds are never cached; Q226/Q227 noted if the per-project `gokt-bind` copy breaks relocatability
- [ ] Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Cache `goktBuild` in the shared Gradle build cache | (a) yes; (b) local up-to-date check only | (a) is correct once the input list is complete (see Scope) and gives CI a warm start; choose (b) if a remote cache is not planned: it removes the relocatability risk |
