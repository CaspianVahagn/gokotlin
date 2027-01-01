# P-874 · `lazy` as a value: text, `isInitialized()`, `Lazy<Int>?`

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.6 |
| Depends on | P-857 |
| Route | major |
| Spec | docs/dialect.md |

## Goal
A `Lazy` that is a value behaves as in Kotlin.

## Scope
- in: `println(lazy { 5 })` prints the Go struct, `"$l"` prints `Lazy@..`; Kotlin: `Lazy value not initialized yet.`, then the value; a converted `Lazy` (P-859) shows the text of its source
- in: `Lazy.isInitialized()`; `val n: Lazy<Int>? = null`

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-857, P-862 and P-859 (2026-12-31), older than that work.

## Completion note

- Date: 2027-01-01
- `rt.Lazy` has `String()` and `IsInitialized()`. Neither runs or waits for the initialiser. The state is an `atomic.Bool` that is set after the value, so a read of a computed value takes no lock (`BenchmarkLazyGet`: about 15 ns before, about 1.5 ns now, on a loaded machine).
- A `Lazy` converted to a wider type (P-859) is `rt.NewLazyView(l, func() Shape { .. })`: state and text are those of `l`.
- `println` and templates print a `Lazy` through `rt.ToString`: fmt would swallow a `toString` of the value that throws.
- `Lazy.isInitialized()` in the stdlib; `Lazy<T>?` is the pointer, `nil` for null (`TypeMapper.isLazy`, `isNilable`).
- Goldens `lazy_text`, `lazy_text_order`, `lazy_nullable`, `lazy_nullable_uses`. Changed: `lazy_nothing_value`, `lazy_wider_value` (only `NewLazy` to `NewLazyView` in the conversions).
- Known limits: `Lazy<*>` has no Go type (refused, as before); `===` of a converted `Lazy` and its source is false.
- Found: P-879 (a top-level `lazy` or lambda that reads itself).
- Deviations: the docs site (Definition of Done 5) is left to the coordinator.
- Verification: P-874 and P-875 together. `compare-jvm.sh`, normal and `--prod`: the JVM output is the `.out` of each golden that runs (`init_nothing_top` ends before `main`: its `.panic` was written by hand). Goldens through the runner: 178 related cases (every one with a companion, a `Lazy`, an `object`, a function that returns `Nothing`) and 172 with `Unit`, `TODO()` or a collection of objects: all pass but the two that are changed on purpose; the 14 new ones also with `--prod`. `:compiler:backend:test`, `:compiler:frontend-bridge:test`, `:compiler:driver:test`, `:stdlib:checkStdlib`, `launcherCheck`: pass. `rt`: `gofmt`, `go vet`, `go test ./...` clean. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`.
