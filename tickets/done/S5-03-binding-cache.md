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
- Date: 2026-12-01
- Summary: `BindRunner` (binary from constructor, `GOKT_BIND`, then `PATH`; runs `gokt-bind -dir <module> -out <tmp> <pkgs>` in the module dir, non-zero exit throws `BindException` carrying stderr) and `BindingCache` (per-package entries `cacheRoot/<sha256 key>/<pkg>.json`; key = schema version, Go version, import path, sha256 of go.mod and go.sum). Misses are bound in one invocation into a `tmp-` dir under the cache root, every expected file is checked, then each is moved with `ATOMIC_MOVE`; the temp dir is always removed. Returns paths sorted by file name; logs `bind cache hit|miss <pkg>`. In `compiler/driver/src/main/kotlin/gokotlin/driver/BindRunner.kt` and `BindingCache.kt`, tests in `compiler/driver/src/test/kotlin/gokotlin/driver/BindingCacheTest.kt` (6 tests with shell-script fake gokt-bind).
- Deviations from ticket/spec (+ ADR link): file names use the gokt-bind convention (`/` replaced by `_`, e.g. `net_http.json`) as spec 06 constraints say, not the raw import path. The schema version is a constructor parameter (default `SCHEMA_VERSION = 1`) so the schema-bump case can be tested. `BindingCache.goToolchainVersion()` runs `go env GOVERSION` for wiring; `Driver.kt`/`Main.kt` are untouched (wiring is S8-01).
- Findings / open questions added to docs/open-questions.md: Q36
- Verification: `mise exec -- ./gradlew :compiler:driver:test` -> pass (BindingCacheTest 6/6; DriverTest, IsolationTest, LineCoverageTest unchanged and green). goldenTest criterion: not affected, driver test only (goldenTest not run, owned by the concurrent agent). `gofmt`/`go vet` criteria: no Go files changed. No commit.
