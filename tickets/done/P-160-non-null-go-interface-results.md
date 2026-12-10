# P-160 · Non-null Go interface results: `(T, error)` and a `bind.nonNull` list (GK-025)

| Field | Value |
|---|---|
| Stage / WP | binder stubs, genki findings 2026-12-10 |
| Depends on | P-154 (same `TypeMapper` code) |
| Route | scout |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-025"; `docs/dialect.md` "Nullability of a Go result (P-124, Q481)"; ADR-0009; owner decision 2026-12-10 |

## Goal
Fewer `!!` at Go calls: (1) the `T` of a Go `(T, error)` result (throwing form) is non-null, as the error is already thrown; (2) a `gokt.yaml` `bind.nonNull:` list of Go symbols (`context.Background`, `charm.land/lipgloss/v2.Color`, `encoding/base64.StdEncoding`) makes those results / variables non-null.

## Scope
- in: stub generation for both rules; the `Result` twin and function values keep their current nullability; a nil that Go returns anyway in a non-null position is checked at the call (a Kotlin NPE-equivalent, not a later nil dereference) — decide and document where the check goes.
- in: config parsing + validation of `bind.nonNull` (unknown symbol: warning), included in the bind cache key; `gokt init` template mentions it commented out.
- in: write an ADR (or ADR-0009 amendment) for the rule; `docs/dialect.md` rule 1; docs site `interop/` + `reference/agents.md`.
- in: consider shipping a small built-in default list for the Go stdlib (`context.Background`, `context.TODO`) — decide in the ADR.
- in: P-154 made defined func types nilable in results, which added `!!` at functional-option constructors (`withWidth(30)!!`, `lightDark(dk)!!` in `launcher/src/main/kotlin/tui/Tui.kt`, `Theme.kt`) and at `context.WithCancel`'s `CancelFunc` (`cancel!!()` in `tests/golden/go_err_discarded`, e2e `go_binder_gaps`). The rule chosen here must remove those `!!` too: e.g. the built-in default list covers `context.WithCancel` / `WithTimeout` / `WithDeadline` results, and the ADR decides whether a defined func type returned by a function of its own package (the functional-option shape) counts as non-null. Remove the then-redundant `!!` in repo sources.
- out: binder heuristics from Go source.

## Acceptance criteria
- [x] StubGeneratorTest / binding golden pins: `(T, error)` result -> `T`; nonNull-listed function result and package var -> non-null
- [x] e2e projects and launcher still build (`!!` that became redundant only warns; remove it in repo sources)
- [x] `./gradlew goldenTest e2eTest launcherCheck` green; Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-10
- Summary: ADR-0048. The stub generator (`compiler/driver/.../stubgen/PackageStub.kt` `signature()` / `variable()`, `TypeMapper.nonNullResult`, new `NonNullSymbols.kt`) makes a Go result non-null in three cases. (1) The value of a `(T, error)` result, unless the Go doc says the result may be nil (`http.ProxyFromEnvironment`); interface methods and their overrides always follow the rule. (2) A symbol of `bind.nonNull` in `gokt.yaml` (`Func`, `Var`, `Type.Method` of a struct, `<import path>.<Name>`), plus a built-in default list: the `context` constructors (`Background`, `TODO`, `WithCancel*`, `WithDeadline*`, `WithTimeout*`, `WithValue`, `WithoutCancel`), `net/http.Request.Context`, `os/signal.NotifyContext`. (3) A functional option: a function of a package whose single result is a defined func type of that package that no parameter takes and whose doc does not mention nil (`progress.WithWidth`, `lipgloss.LightDark`, `tea.Tick`). Each such value is checked at the call: `@GoName(nonNull = "0")` makes the codegen (`GoCalls.nonNull` / `checkNonNull`) emit `rt.NonNil(x, "url.Parse")` or `rt.NonNilResults("context.WithCancel", ctx, cancel)` (new in `rt/null.go`), which panics with a `NullPointerException` that names the Go symbol. A statement call drops the check. The `fResult` twin keeps `T?`, function values and fields are unchanged. `bind.nonNull` is parsed and validated in `ProjectConfig` (bad syntax: error; unknown / not nil-able / interface method / constant: a warning from the stub generator), merged from the libraries (`ProjectLayout.bindNonNull`) and passed to `GoBindings`. The `gokt init` templates mention it commented out. Removed the now-redundant `!!` in 14 golden cases, 9 e2e sources, the launcher (Archive, Fs, Http, Init, tui) and the docs examples. `launcher/gokt.yaml` lists `charm.land/lipgloss/v2.Color`, e2e `go_binder_gaps/gokt.yaml` lists `encoding/base64.StdEncoding`. New golden `go_nonnull_results`. Docs: `docs/dialect.md` (nullability rule 0, table, YAML key), docs site `interop/bindings`, `interop/calling-go`, `start/project-layout`, `reference/agents`, `decisions/go-interop`, `guide/null-safety`.
- Deviations from ticket/spec (+ ADR link): "included in the bind cache key": the binding cache holds only the gokt-bind JSON, and the stubs are generated from it on every build, so `bind.nonNull` does not need to be in that key. Changing it rebuilds anyway, because `gokt.yaml` is hashed by the build digest (P-04) and is a Gradle input ([ADR-0048](../../docs/adr/0048-non-null-go-results.md), "Cache"). The trusted non-null forms of P-111 / P-127 / P-140 stay unchecked. A component of a multi-value result with `error` stays nullable unless the symbol is listed.
- Findings / open questions added to docs/open-questions.md: Q506
- Verification: `./gradlew check` green (build, unit tests, goldenTest 391 passed, interopTest 9 passed, launcherCheck); `./gradlew e2eTest` 23 passed; `./gradlew -p gradle-plugin check` green; `(cd rt && go vet ./... && go test ./...)` green; `launcherSync` regenerated `gokt/`. Genki (read-only copy in /tmp) builds, and 19 of its `!!` are now reported as unnecessary.
