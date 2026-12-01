# S5-03 · Binding cache

| Field | Value |
|---|---|
| Stage / WP | S5.2 (plan) |
| Depends on | S5-01 |
| Route | drone |
| Spec | docs/spec/06-go-interop.md#flow (cache key, hit/miss), #constraints |

## Goal
The Kotlin driver caches gokt-bind output so unchanged modules are not re-bound.

## Scope
- in: Kotlin class in the driver; key = module@version + go version + bind schema version; stored in `build/gokt/bind/`
- in: invalidate on `go.mod`/`go.sum` content hash change; schema version bump invalidates all
- in: on miss, exec the `gokt-bind` binary (path from config/env `GOKT_BIND` or built by Gradle); on failure surface stderr and exit 1, never write a partial cache entry
- in: report hit/miss in a log line
- out: building gokt-bind itself (S5-01 / S0-00 wiring); stub generation (S5-04); incremental builds, remote cache

## Deliverables
- `driver/.../BindingCache.kt` (new) – key computation, lookup, store, invalidate
- `driver/.../BindRunner.kt` (new) – process exec of gokt-bind
- unit tests with a fake gokt-bind script

## Acceptance criteria
- [ ] Test: second run with identical go.mod/go.sum is a hit (fake binary not invoked)
- [ ] Test: editing go.sum, changing go version string, or schema version -> miss
- [ ] Test: failing bind leaves no cache entry; error includes go/packages stderr
- [ ] Test: cache dir contents deterministic (sorted file names)
- [ ] `./gradlew test` and `./gradlew goldenTest` pass
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Hash file bytes (sha256), not mtimes. Stdlib packages have no module version: use go version as the version component.
- Cache granularity per package JSON; key must include the requested package set or per-package keys.
- Go version from `go env GOVERSION`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
