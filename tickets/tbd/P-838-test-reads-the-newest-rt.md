# P-838 · A driver test looks up the newest `rt` on the network

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.3 |
| Depends on | - |
| Route | scout |
| Spec | compiler/driver `LibraryBuildTest` |

## Goal
`LibraryBuildTest`, "P-420 the cache root is a Go module of its own", passes without the network and in the hour after a release.

## Scope
- in: the test writes a `go.mod` without `rt`, so `go list ./...` asks the proxy for the newest version. On 2026-12-29 the tag of 0.22.1-alpha was public and its checksum was not: "verifying module ... 404 Not Found". Use the `rt` of the checkout (`replace`)
- in: other tests that let Go find a module by itself (`finding module for package`)

## Acceptance criteria
- [ ] The driver tests pass with `GOPROXY=off` as far as the module cache has what they name
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
