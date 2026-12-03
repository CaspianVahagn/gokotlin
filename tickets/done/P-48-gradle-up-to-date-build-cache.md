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
- [x] the TestKit cases above in `gradle-plugin` tests; `./gradlew -p gradle-plugin check` green
- [x] debug builds are never cached; Q226/Q227 noted if the per-project `gokt-bind` copy breaks relocatability
- [x] Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decision 2026-12-03:** #1 = (a) `goktBuild` (and `goktStubs`) are `@CacheableTask` in the shared Gradle build cache; debug builds are never cached.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Cache `goktBuild` in the shared Gradle build cache | (a) yes; (b) local up-to-date check only | (a) is correct once the input list is complete (see Scope) and gives CI a warm start; choose (b) if a remote cache is not planned: it removes the relocatability risk |

## Completion note
- Date: 2026-12-03
- Summary: `GoktCommandTask` declares the inputs: `sources` (`**/*.kt` of `gokotlin { sourceDir }`, relative path sensitivity) and `sourceRoot`, `goMod`, `goSum`, `replaceDigest` (`gokotlin.driver.LocalReplaces.digest`, the function of P-04, compiled into the plugin from the one shared source directory `compiler/driver/src/shared/kotlin`, Q314), `toolchain` (`@Classpath`: jar contents, so the same toolchain in another directory is the same input), `goVersion` (`go env GOVERSION`), `goEnvironment` (`GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY`, `GOKT_BIND_TRANSITIVE`), `bindVersion` and `bindSources` (the `*.go` of `gokotlin { bindDir }`). `goktBuild` (`gen/`) and `goktStubs` (`build/gokt/bindings`) are `@CacheableTask` (owner decision 1 = a) and no longer `upToDateWhen { false }`; `goktRun`/`goktDebug` keep `upToDateWhen { false }` and `@DisableCachingByDefault`. A normal build writes relative `//line` paths (`LinePaths.RELATIVE`), a debug build is only `goktDebug`: never cached. A test checks that `gen/` holds neither the project path nor the temporary directory, and a second checkout in another directory gets `FROM-CACHE` with identical `gen/`.
- Deviations from ticket/spec (+ ADR link): `goktBuild` declares `gen/` only, not also `build/gokt/bindings` (two tasks, one output directory: overlapping outputs disable caching); the stubs are the output of `goktStubs` (Q313). ADR-0026 item 6 updated (the tasks never ran up to date; now they do). The per-project `gokt-bind` copy (Q226/Q227) does not break relocatability: the binary is not an input, its version and sources are.
- Findings / open questions added to docs/open-questions.md: Q313, Q314.
- Tests (`GokotlinPluginTest`, TestKit): second `goktBuild` UP-TO-DATE; a `.kt` edit, a new `.kt`, `go.mod`, `go.sum`, `GOFLAGS`, `GOTOOLCHAIN`, a file of a replaced local module (new and edited), another toolchain jar and the gokotlin version re-run it; `README.md`, a non-Kotlin file and the same toolchain in another directory do not; `goktStubs` UP-TO-DATE and re-run on a source edit; `goktRun` runs twice; `FROM-CACHE` for `goktBuild` and `goktStubs` after `gen/` and the stubs are deleted and in a second checkout; annotations (`goktBuild`, `goktStubs` cacheable; `goktRun`, `goktDebug`, `goktBind` not).
- Verification: `./gradlew :cli:installDist` + `./gradlew -p gradle-plugin check` BUILD SUCCESSFUL (10 tests, 2m 23s); `./gradlew check :stdlib:checkStdlib :cli:test e2eTest` and `./gradlew releaseDryRun` green (see P-04).
