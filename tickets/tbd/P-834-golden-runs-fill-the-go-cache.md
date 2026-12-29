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
- [ ] `find ~/.cache/go-build -name goldencase` finds nothing new after a full `goldenTest`
- [ ] A full `goldenTest` is not slower (two runs before and after)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by the owner (2026-12-29). Until then `scripts/trim-go-cache.sh` of the compiler skill, started by `heavy.sh` once an hour, removes entries that nothing used for 6 hours (3 hours when the cache is over 40 GB).

## Completion note
