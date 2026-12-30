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

- 0.22.2-alpha (2026-12-30) again: `rt` answered 404 at proxy.golang.org and sum.golang.org until some time between 10:09 and 10:49 UTC, `bind` and `gokt` were there at once, so something asks for `rt@<new version>` before the tag exists. In that time `go get rt` fails for every new user, although the tag is on GitHub. Find what asks (a test or build of the release run with the new version number) and keep it from asking the proxy.

## Completion note
