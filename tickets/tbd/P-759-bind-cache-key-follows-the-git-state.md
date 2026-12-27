# P-759 · Every commit and every new file empties the binding cache of a development tree

| Field | Value |
|---|---|
| Stage / WP | S4 / tests, 0.21.0-alpha |
| Depends on | — |
| Route | drone |
| Spec | docs/spec (binding cache), P-87 |

## Goal
`gokt-bind` built twice from the same `bind/` sources is the same file, so the cache key (`binderIdentity`, its SHA-256) changes only with the sources or the Go version.

## Evidence
Gate run of 2026-12-27 on `2e25baf7`: `CliTest` "the bind cache lines are for GOKT_VERBOSE only, and an unchanged build hits every package once (P-87)" got `miss` instead of `hit`; alone it passes. `go build` in `bind/` stamps `vcs.revision` and `vcs.modified` into the binary: with one untracked file in the repository the SHA-256 is another one (shown with `go version -m`). Tests that run beside each other write files, so the binary was rebuilt with another stamp between two builds. An installed `gokt` is not affected (no `GOKT_BIND_DIR`).

## Scope
- in: `-buildvcs=false` wherever `gokt-bind` is built from a source directory (`bindBinary` in `launcher/src/main/kotlin/Binding.kt`, the golden runner, the Gradle tasks, scripts); `launcherSync`
- out: the binary of a release

## Acceptance criteria
- [ ] Test: two builds with a different git state give the same binder identity
- [ ] A second golden or CLI run after a commit hits the cache; the time of both runs is in the completion note
- [ ] Definition of Done (CLAUDE.md) satisfied
