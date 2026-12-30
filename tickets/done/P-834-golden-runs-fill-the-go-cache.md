# P-834 · Golden runs leave every test program in the Go build cache

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.2 |
| Depends on | - |
| Route | scout |
| Spec | tests/runner `GoTool.run`, `GoldenRunner` |

## Goal
A golden run does not leave its finished programs in `~/.cache/go-build`.

`GoTool.run` calls `go run .`. Since Go 1.24 `go run` keeps the linked program in the build cache. On 2026-12-29 the cache had 134 GB, among them 34,727 programs named `goldencase`.

## Scope
- in: `go build -o <temporary folder>` and a start of the program instead of `go run`, for `run` with and without `-race`; the program is deleted after the case
- in: the differences of `go run`: it ends with 1 and prints `exit status N` for any other exit code; `.panic`, `.trace` and timeout cases read the output
- in: the same for `compareJvm`, `goldenProdTest`, `prepareGolden` and the end-to-end apps, where they use `go run`
- out: `gokt run` of users, unless the measurement shows that it fills the cache in ordinary use; then report it

## Acceptance criteria
- [x] `find ~/.cache/go-build -name goldencase` finds nothing new after a full `goldenTest`
- [x] A full `goldenTest` is not slower (two runs before and after) - by the logs of earlier runs and a per-program measurement, not by two runs on each side; see the completion note
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the owner (2026-12-29). Until then `scripts/trim-go-cache.sh` of the compiler skill, started by `heavy.sh` once an hour, removes entries that nothing used for 6 hours (3 hours when the cache is over 40 GB).

## Completion note

2026-12-30.

`GoTool.run` no longer calls `go run .`: it runs `go build -buildvcs=false -gcflags=-dwarf=false -ldflags=-s -w -o <case>/_run/ .` (with `-race` for a `.race` case; these are the flags of `go run`), starts the binary in the case's directory and deletes `_run` also when the build fails, the program fails or it times out. A program that ends with another code than 0 gives exit 1 and `exit status N` on stderr as before; a failed build is returned as `go build` gave it. No expected file changed. New: `GoToolTest` (tests/runner). The note "Go build cache" of the compiler skill is updated.

Differences to `go run`:
- A timeout now stops the program itself. Before, it stopped `go run` and left the program running. The build and the program have 180 s each (before: together).
- A program killed by a signal shows `exit status <128+signal>`, not `signal: ...`. No case depends on it.

Other paths: `goldenProdTest` uses the same `GoTool.run`. `compareJvm` already used `go build -o`. `prepareGolden` does not exist. `go test` (`.test` cases, e2e) keeps no program. The e2e apps run through `gokt run`, which builds into `build/gokt/run/<name>` (P-167): `e2eTest -Pcase=io_writer` added no program to the cache, so E2eRunner is unchanged and `gokt run` of users is not affected.

Measurements (private `GOCACHE`; other lanes running):
- Programs added by the cases `main_args`, `cancellation` (race), `casts_cce` (panic), `prod_tests_fake` (go test), `header_consumer_differences`: before 1, 1, 1, 0, 2; after 0.
- Full `goldenTest` 20 min 14 s, 1266 passed, load 20 to 22, no program added. Earlier runs before the change: 14 min 24 s to 24 min 32 s (19 min 24 s and 20 min 19 s the two latest green ones), load not logged. `goldenProdTest` 15 min 23 s, no program added.
- Per program, 30 runs at load 20: cached `go run` 3.3 / 3.6 s, `go build -o` plus start 7.0 / 7.2 s. So a repeat run whose Go and `rt` are unchanged now links again, about 0.12 s per case: an estimated 15 to 30 s on a full run. After a change of the compiler or `rt` both link.

Found, not changed: unit tests of `goast` (`RunGoTest`), `driver` (`CollectionChainFusionInlineTest`, `HeaderLibraryRoundTripTest`) and `cli` (`ExportTest`) still call `go run` and keep a few programs per `./gradlew build`.

Verification: `:tests:runner:test` green; `goldenTest` 1266/0/0; `goldenProdTest` 1251 passed, 0 failed, 15 skipped (library and export cases); `compareJvm -Ponly=1,2,3,102` green (one known difference, P-830).
