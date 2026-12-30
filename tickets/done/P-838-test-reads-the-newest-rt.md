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
- [x] The driver tests pass with `GOPROXY=off` as far as the module cache has what they name
- [x] Definition of Done (CLAUDE.md) satisfied

- 0.22.2-alpha (2026-12-30) again: `rt` answered 404 at proxy.golang.org and sum.golang.org until some time between 10:09 and 10:49 UTC, `bind` and `gokt` were there at once, so something asks for `rt@<new version>` before the tag exists. In that time `go get rt` fails for every new user, although the tag is on GitHub. Find what asks (a test or build of the release run with the new version number) and keep it from asking the proxy.

## Completion note

- Date: 2026-12-30
- Summary: two tests asked the Go proxy for `rt`.
  - `LibraryBuildTest` "P-420 ..." overwrote the `go.mod` of its program with one without `rt`; it now keeps the one with the `replace` to the checkout, so Go looks up no newest version.
  - What asks for `rt@<new version>` before the tag exists: `RtVersionTest` of `:cli:test`, "the same version, a replace and no rt line say nothing" (P-493). Its `same` case is a project that requires `rt` at the compiler's own version without a `replace`; the build's `go mod download` asks the proxy, and the test asserts only that no version warning is printed, so it passed although the download failed. The test is part of `check`, so it ran in the rehearsal (`scripts/release-rehearsal.sh`) and in the stage `check` of the release pipeline, both with the new number and before the tags. Its builds now run with `GOPROXY=off`.
- Evidence for the cause: observed, with a stand-in proxy on localhost that logs every request (`GOPROXY=http://127.0.0.1:<port>,file://<module cache>`, `GOSUMDB=off`, an empty `GOMODCACHE`). Before the change `RtVersionTest` asked for `rt/@v/v0.22.3-alpha.info`, `.mod` and `.zip`; after it, `RtVersionTest` and the whole of `:cli:test` asked for no gokt module. Inferred: that the 404 the public proxy remembered in the releases 0.22.1 and 0.22.2 came from this request (the public proxy was not asked).
- Deviations: the cause was in `cli`, not only in the driver tests. No guard in the pipeline or the rehearsal against a later test of this kind. `:cli:test` was run whole.
- Not run with the stand-in proxy: `gradle-plugin check` (its builds set `GOPROXY=off`, not all read), the IntelliJ plugin tests, `goldenTest`, `e2eTest`, `interopTest`, `releaseDryRun`.
- Verification: `GOPROXY=off ./gradlew :compiler:driver:test --rerun` 360 tests, 0 failed, 2 skipped; `./gradlew :cli:test --rerun` behind the stand-in proxy 163 tests, 0 failed.

