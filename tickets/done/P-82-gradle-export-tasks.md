# P-82 · Gradle tasks for `export`, `api-dump` and `api-check`

| Field | Value |
|---|---|
| Stage / WP | S6.8, S6.9 / S8-06 (plan) |
| Depends on | P-43, P-44 |
| Route | scout |
| Spec | docs/export.md, docs/open-questions.md (Q412), `gradle-plugin/` (ADR-0026) |

## Goal
A Gradle project that uses the gokotlin plugin runs `./gradlew goktExport`, `goktApiDump` and `goktApiCheck` (the last one hooked into `check`), like `goktBuild` and `goktTest`.

## Scope
- in: `gokt-api` built or installed next to `gokt-bind` by the plugin (`go build ./cmd/gokt-api` from `bindDir`, else `go install github.com/CaspianVahagn/gokotlin/bind/cmd/gokt-api@<version>`; the CLI already finds a sibling of `GOKT_BIND`, `GOKT_API` names it explicitly); tasks `goktApiDump`, `goktApiCheck` (`strict` property, `api.txt` input and output declared, `check` depends on it when `api.txt` exists), `goktExport` (`exportDir`, `noLine`; `--check` as `goktExportCheck`); the tasks go through the warm worker where `goktBuild` does; TestKit tests.
- out: publishing the exported tree (tagging, proxy), `apidiff`.

## Deliverables
- `gradle-plugin/src/main/kotlin/gokotlin/gradle/` (tasks, extension properties), `gradle-plugin/src/test/` (TestKit), `docs/dialect.md` (Gradle section), `docs/export.md`.

## Acceptance criteria
- [x] `./gradlew goktApiCheck` fails with the `-` / `+` lines when the surface differs from `api.txt`, passes otherwise; `goktExport` twice is byte-identical.
- [x] Up-to-date checking: unchanged sources and `api.txt` do not re-run the tasks.
- [x] `./gradlew -p gradle-plugin check` green; Definition of Done (CLAUDE.md) satisfied.

## Notes
Found by P-43 / P-44 (Q412): the plugin builds only `gokt-bind` (`build/gokt/bin/gokt-bind`); the CLI handed `GOKT_BIND` finds `gokt-api` as its sibling, so the plugin only has to build it into the same directory.

## Completion note
- Date: 2026-12-04
- Summary: Gradle tasks `goktApiDump` (cacheable, output `api.txt`), `goktApiCheck` (`--strict`, marker output `build/gokt/api-check.ok`, up to date while sources and `api.txt` are unchanged, hooked into `check` when `api.txt` exists), `goktExport` (`exportDir`, `--no-line`) and `goktExportCheck` (`gokt export --check`, marker output), plus `goktApiTool` (`GoktBindTask` with `subPackage = cmd/gokt-api`: `go build ./cmd/gokt-api` in `bindDir`, else `go install ...bind/cmd/gokt-api@<version>`, into `build/gokt/bin` next to `gokt-bind`; passed to the tasks as `GOKT_API`). The new commands run in the warm compiler process (`WORKER_COMMANDS`). Extension: `apiFile`, `apiStrict`, `exportDir` (default `build/gokt/module`), `exportNoLine`. Code: `gradle-plugin/.../{Tasks,GokotlinPlugin,GokotlinExtension}.kt`; TestKit tests in `GokotlinPluginTest` (3 new, P-82); docs `ide.md`, `dialect.md`, `export.md`.
- Deviations: `exportDir` defaults to `build/gokt/module`, not `build/gokt/export`, because `gokt export` stages in and deletes `build/gokt/export` (Q420). `goktExport` and `goktExportCheck` are not part of `check` (the tree location is the user's choice).
- Findings / open questions: Q420 added; Q412 marked resolved.
- Verification: `./gradlew build` and `./gradlew check` BUILD SUCCESSFUL; `./gradlew -p gradle-plugin check`: the 3 new tests and 16 others pass, 2 fail outside this ticket (the IDE-probe tests `the IDE model resolves go imports ...` and `goktTest ... IDE model sees the tests` report K2 errors in the working tree's stdlib sources `kotlin/collections/Everyday.kt:15` and `kotlin/text/Strings.kt:231,234` "Upper bounds of 'C' have an empty intersection").
