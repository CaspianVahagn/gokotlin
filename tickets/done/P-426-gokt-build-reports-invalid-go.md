# P-426 · `gokt build` reports generated Go that does not compile instead of exiting 0 (EV-011 follow-up)

| Field | Value |
|---|---|
| Stage / WP | post-0.15, findings of the eva-ui-task-manager demo (gogpu/ui) |
| Depends on | P-425 |
| Route | scout |
| Spec | docs/dialect.md; eva-ui-task-manager `docs/gokotlin-findings.md` |

## Goal
A compiler bug that emits invalid Go is reported by `gokt build` as an internal error (with the Go diagnostic and `.go:line`), not later by `go build`.

## Scope
- in: the construct below, its neighbours named in the acceptance criteria
- out: other findings of the same app (their own tickets P-425..P-434)

## Repro / context
EV-011 shows `gokt build` exiting 0 on Go that does not type-check. The goldens catch this for known shapes only. Options to weigh, with cost on goktmark and genki: `go/types` check of the generated packages inside `gokt` (the native launcher is Go, so it can type-check without a `go build`), `go vet` as now in the gate, or `go build -o /dev/null` of the generated packages. The check must not double a warm build's time.

Source: eva-ui-task-manager `docs/gokotlin-findings.md` (full text, diagnostic, workaround site `// EV-NNN`). Q rows: —.

## Acceptance criteria
- [x] decision with measured cost (warm `gokt build` of goktmark and genki, before and after) in the completion note; an ADR if it changes the build contract
- [x] a forced invalid output (test hook) is reported with exit 1 and names the compiler as the culprit (an internal error message that asks for a bug report)
- [x] the eva workaround can be removed (say which `// EV-NNN` site; the sentinel updates the app)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-21
- Summary: `gokt-bind -check [-test] [-tags] [-limit n] ./gen/...` (new mode, `bind/internal/check`: `go/packages` from source with types for the packages of `gen/`, imports from export data of the build cache, //line directives switched off while parsing so the Go position stays generated, mapped back to `(Kotlin: path.kt:line)`). The native `gokt` calls it in `buildThroughRequest` after the compile and the `go.mod` completion (`typeCheckGenerated`, `GoBinder.typeCheck`): exit 3 is `gokt: internal error: the compiler generated Go that does not type-check ...`, at most 10 lines, a bug-report request, build 1, and the build is not recorded (the next build checks again). Every command (build/run/test/debug/export, the JVM CLI and the Gradle plugin) reaches the native `gokt`, so one call site serves all. `GOKT_TYPECHECK=0` turns it off; an uncompletable `go.mod`, a broken go.mod or a gokt-bind that cannot run is a warning and skips the check. Library packages are generated into `gen/` and checked with the program (all of `gen/`, not an incremental subset: unchanged packages are build-cache hits). Test hook `GOKT_TEST_INVALID_GO=1` in the driver. Measured cost (copies in /tmp, idle machine, Go 1.26): `gokt-bind -check ./gen/...` warm 0.16 s goktmark (75 files), 0.23 s genki (84 files); cold build cache 5.4 s / 19.6 s, the same compile `go build` needs next (it reuses the exported packages); `go build` warm 0.23 s / 0.09 s, `go vet` goktmark 0.08 s. Whole `gokt-jvm build --no-cache` goktmark 14.8 to 15.3 s without the check, 15.3 to 15.6 s with it (5 paired rounds); genki 17.4 to 18.0 s vs 17.6 to 20.1 s (the compile in a cold JVM dominates, noise larger than the check).
- EV workaround: P-426 itself has no app workaround to remove. The miscompile that EV-011 hit (`for` over a `listOf(...)` literal, `eva-ui-task-manager/src/test/kotlin/eva/AppTest.kt:134`, `// EV-011`) is P-425's; with P-426 such a bug exits 1 with the message above.
- Deviations from ticket/spec (+ ADR link): the decision is in [ADR-0058](../../docs/adr/0058-typecheck-generated-go.md) (the check changes the build contract). The check is in the native `gokt`, not the driver: the driver has no completed `go.mod` and no Go tool in the compile-request path.
- Findings / open questions added to docs/open-questions.md: none
- Verification: `(cd bind && go vet ./... && go test ./...)` pass (check_test.go, app/check_test.go); `./gradlew :cli:test --tests '*CliTest*P-426*'` pass (forced invalid Go: exit 1, message, Go position, Kotlin origin relative to the project, not recorded, `GOKT_TYPECHECK=0` exit 0); `./gradlew launcherSync launcherCheck` pass; `./gradlew e2eTest` 38 passed, 0 failed, 0 skipped (every project builds through the check); `./gradlew goldenTest` see sentinel gate (the golden runner calls the driver and `go vet` directly, not `gokt build`, so it does not pass through the check).
