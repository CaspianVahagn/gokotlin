# 0036 · The bind cache key does not contain go.sum

## Status

Accepted (P-87, 2026-12-05)

## Date

2026-12-05

## Context

The per-package bind cache (spec 06, `BindingCache`) keys its entries on sha256 of `go.mod` and `go.sum`, among other inputs. `gokt-bind` runs `go list` with `-mod=mod` in the project module, and that go command adds the checksums of the packages it loads to `go.sum`. A fresh `gokt init` project has no `go.sum` at the first build, so the keys of the first build are computed from a missing file, the build writes the file, and the keys of the next build differ: every package misses on the second build (`io`, `iter`, `unicode`, and `strings` in one build twice, once per binding pass). The third build hits, because the file no longer changes. The alpha.3 smoke test showed exactly this.

Making the key follow the file during a build does not converge: a build has several binding passes (the packages, the packages that interfaces implement, the transitive packages), and a later pass can write more checksums, so the entries of the first pass are keyed on a state that is no longer the one the next build starts from.

## Decision

1. The key is sha256 over the schema version, the data revision, the Go version, the import path, sha256 of `go.mod`, the digest of the local `replace` targets (P-04) and the `go` environment (`GOFLAGS`, `GOTOOLCHAIN`, `GOPROXY`, Q36). `go.sum` is not part of it.
2. Why this is safe: with the `go.mod` fixed, the module versions and therefore the package set that `go list` resolves are fixed. `go.sum` only holds checksums; the go command verifies a module against them and fails on a mismatch, so a `go.sum` line cannot change the API that `gokt-bind` writes. Its changes during a bind are the go command's own bookkeeping.
3. `go.mod` stays in the key: it is the user's input and decides the versions. The build digest (P-04, `BuildDigest`) still includes `go.sum`, so an edit of `go.sum` rebuilds `gen/`; it only no longer invalidates the bind cache.

## Consequences

- The cache entries of earlier versions are not read (the keys differ); nothing is wrong, they are only unused.
- `BindingCacheTest` asserts that a `go.sum` edit is a hit and a `go.mod` edit is a miss; a regression test covers a bind that writes `go.sum`.
- The bind cache lines (`gokt: bind cache hit|miss <package>`) are printed only with `GOKT_VERBOSE=1` (P-87), one per package and build.

- P-132 amendment (Q204, Q422): the key also holds the identity of the `gokt-bind` binary (`BindRunner.identity`, the SHA-256 of the file `GOKT_BIND` / `PATH` / the checkout build names), so an upgrade of the binder invalidates the entries and `DATA_REVISION` is no longer the only guard. If the bind rewrites `go.mod` itself (`go list -mod=mod`), the build logs `go.mod was rewritten by the Go tool while binding` and stores the entries under the key of the new `go.mod` as well, so the next build hits instead of missing once.
- P-253 amendment (2026-12-12): the native `gokt` binds for compile requests with the same keys (a port of `BindingCache`: plain and closure keys, the binder's SHA-256, the `go.mod`-rewrite case), so an entry written by one side is a hit for the other (`NativeBindingTest` checked it until P-260 removed the JVM side: `BindingCache` is gone, its cases are `launcher/src/test/kotlin/BinderTest.kt`). Next to the entries the cache holds **stub sets**, `<cache>/stubs/<key>/`: the Kotlin stubs of one set of entries, keyed on the entries' paths (content keys themselves), `bind.nonNull` and the generator (version and SHA-256 of the `gokt` binary). Like the entries, sets are never evicted (Q632); `gokt clean` keeps the cache, `gokt clean --all` removes it.

## Alternatives considered

- Key on `go.sum` read after each bind pass: the second pass can change `go.sum` again, so the next build still misses.
- Settle `go.sum` before the first bind (a warm-up `go list` over all packages): fragile, and the transitive set is only known after the first pass.
- Keep `go.sum` and re-run the passes when it changed: a second bind of every package on the first build, with the misses logged twice.
