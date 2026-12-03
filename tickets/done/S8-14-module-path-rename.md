# S8-14 · Rename the Go module path to `github.com/caspian/gokotlin`

| Field | Value |
|---|---|
| Stage / WP | S8 (plan), v0.2 tooling; from S8-05 (ADR-0022) |
| Depends on | S8-05 |
| Route | drone |
| Spec | docs/adr/0022-v02-tooling-scope-and-identifiers.md; docs/spec/00-decisions.md T8 |

## Goal
The placeholder `github.com/caspian/gokotlin` is gone everywhere. The modules are `github.com/caspian/gokotlin/rt` and `github.com/caspian/gokotlin/bind`.

## Scope
- in: `rt/go.mod`, `bind/go.mod`, `go.work`; Go imports inside `rt` and `bind`; the rt import path the compiler emits (stdlib `@GoIntrinsic` templates, the backend constant, `gokt build`'s `go.mod` writing); e2e `go.mod` files; unit tests; all golden `.go` files (`-PupdateGolden`, then check that only the import path changed); docs (README, docs/*.md)
- in: the Gradle/IntelliJ plugin IDs and the Maven group where they already exist in build files (`io.github.caspian.gokotlin`, group `io.github.caspian`)
- out: publishing (S8-10), the Woodpecker pipeline (P-05)

## Acceptance criteria
- [x] `grep -rn "gokotlin/gokotlin" --exclude-dir=build --exclude-dir=.git .` finds only history (ticket completion notes, ADR-0022)
- [x] the full gate is green; the changes in the golden `.go` files are import lines only
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-03
- Summary: `github.com/gokotlin/gokotlin` replaced by `github.com/caspian/gokotlin` in about 228 files: `rt/go.mod`, `bind/go.mod`, Go sources in `rt` and `bind`, `stdlib/src/**` templates, compiler backend (`Templates.kt`), driver and CLI tests, e2e and cli `go.mod` files, docs, and all golden and debug `.go` files (regenerated with `-PupdateGolden`; the golden diff is import lines only). IntelliJ plugin `<id>` is now `io.github.caspian.gokotlin` (`intellij-plugin/src/main/resources/META-INF/plugin.xml`), and the plugin build `group` is `io.github.caspian` (`intellij-plugin/build.gradle.kts`). `go.work` needed no change. `go.sum` files hold no entry for the module.
- Deviations from ticket/spec (+ ADR link): none in the path. The plugin `<id>` change was not tested under `intellij-plugin/` (separate Gradle build, needs a local IDE). The configurable id `gokotlin.settings` and the Kotlin packages were left as they are.
- Findings / open questions added to docs/open-questions.md: none
- Verification: `mise exec -- ./gradlew check :cli:test e2eTest` green (207 goldenTest cases, 5 e2e); `rt` and `bind` `gofmt -l`, `go vet`, `go test` clean; `grep -rn "gokotlin/gokotlin"` lists only this ticket's own text.
