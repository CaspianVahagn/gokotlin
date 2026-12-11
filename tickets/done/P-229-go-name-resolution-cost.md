# P-229 · About 7 s of every cold build in sequential `go list` name-resolution probes (found in the P-198 spike)

| Field | Value |
|---|---|
| Stage / WP | tooling performance, found in the P-198 spike (docs/research/2026-12-p198-header-spike.md, "Noticed") |
| Depends on | P-183 |
| Route | major |
| Spec | `compiler/driver/.../GoBindings.kt` (`requiredModule`, `modules`), ADR-0045 P-183 and P-198 amendments, ADR-0032 (warm compiler) |

## Goal
A cold `gokt build` of genki's `app/` resolves its `import go.*` names to Go packages without running `go` once per candidate name.

## Scope
- in: a `go` wrapper on PATH logged 107 sequential `go` invocations during one cold `app/` build, 7.0 s in total: about 50 `go list <candidate>` probes (5.4 s) from `GoBindings.requiredModule` trying function and type names as packages, and 40 `go list -e <module>/...` for only 5 modules (1.2 s, one per name instead of one per module). Batch the probes (one `go list` with all candidates, or resolve candidates against one `go list -e <module>/...` per module), cache the per-module listing for the build, and cache results across builds where the key is sound (module path + version, as the P-183 binding cache).
- out: the binding itself (P-183 cache).

## Acceptance criteria
- [x] a cold build of genki's `app/` (copy) runs `go list` at most once per module plus one batched call (count with a PATH wrapper), and the name-resolution time drops accordingly (before/after numbers in the completion note)
- [x] the resolved packages are the same as before for every golden / e2e / interop case (no `.go` change)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Deterministic order of candidates; a candidate that is a function or type name must not become a package by accident when a package of that name exists later in the module (check the current precedence and keep it).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: `compiler/driver/.../GoBindings.kt`: the name resolution of P-60 / P-200 is `resolveAll` over all `go.*` names of a request (or of `resolveNames`), memoised per
  name as before. Per name the same precedence as before: the longest prefix that is a standard package; else below the longest module of `go.mod` (`modulePlan`) the
  longest candidate that `go list` loads without an error; else the longest one whose Kotlin name is a package of `go list -e <module>/...` (`byKotlinName`); else the
  module. New: the candidates of all names are asked with **one** `go list -e -f '{{.ImportPath}}\t{{if .Error}}error{{else if .DepsErrors}}deps{{else}}ok{{end}}'`
  (`probe`; batches of at most 8000 characters of arguments for the Windows command line), and the listing of a module is made once per build and `go.mod` digest
  (`moduleListing`), not once per name. `probe` says what the exit code of `go list <candidate>` alone said: that fails exactly when a named package has an `Error` of its
  own (`cmd/go/internal/list`: `DepsErrors` do not fail it; the first draft used `Incomplete` and the equivalence test caught a package with a missing import that is one).
  Asked on its own, as before: a package with errors below it (an `import cycle` error sits on the package of the cycle loaded first, so it depends on the order of the
  named packages), a candidate that is not a plain import path (`plainImportPath`: a pattern, `@version`, a meta-pattern would change the whole command), one the output
  does not name, all candidates of a batch that fails as a whole. `cli/.../Main.kt`: `testsBindMore` and `gokt stubs` call `resolveNames(sources + tests)` first, so the
  two requests of P-173 (sources alone, sources and tests) need one batch, not two (a failure there changes nothing: the requests report as before).
- Measurement (genki copy in `/tmp/p229`, `app/` cold `gokt-jvm build` with `gen/`, `build/gokt/{last-build,bindings,compile-stubs,source-facts}` removed, binding cache
  kept, `go.mod`/`go.sum` restored per run, a `go` wrapper on `PATH` logging every call with its duration; 3 interleaved rounds, medians):

  | | name-resolution `go list` | time | all `go` calls | build wall |
  |---|---|---|---|---|
  | before | 88 (48 probes, 40 listings of 5 modules) | 6.59 s (4.85 to 7.80) | 107, 7.14 s | 26.0 s |
  | after | 6 (1 batch of 52 candidates, 5 listings) | 0.60 s (0.59 to 0.74) | 25, 1.18 s | 19.7 s |

  The batch is about 0.5 s because Go asks the module proxy for each candidate that is no package (`-mod=mod`, in parallel within the one command); the listings are
  0.02 s each. `gen/`, `build/gokt/bindings` and `build/gokt/compile-stubs` of a before and an after build are identical (`diff -r`).
- Deviations from ticket/spec: no cross-build cache of the resolution. Its answer is not a function of the module graph: a candidate that is no package makes Go ask the
  module proxy and, if a newer or another module provided that path, add or upgrade a requirement (Q580); a cache keyed by module path and version would skip that. The
  remaining 0.6 s is what such a cache could save. ADR-0045 has a P-229 line below the P-198 amendment.
- Findings / open questions added to docs/open-questions.md: Q580 (the probes query the module proxy under `-mod=mod`; `-mod=readonly` would make them offline and
  cacheable; owner decision).
- Verification: `./gradlew :compiler:driver:test` green, incl. the new `GoNameResolutionTest` (offline fixture of local replaces, `GOPROXY=off`: the
  resolution equals the pre-P-229 algorithm kept in the test as the oracle, for packages at several depths, a longer and a shorter package on one path, a directory
  without Go files, `foo-bar` found by its Kotlin name, a package with a syntax error, one with a missing import, an import cycle, tests only, a build tag with and
  without `-tags`, a nested required module, the main module, an unknown module, the standard library; a `go` wrapper on `PATH` counts one batch and one listing per
  module; `probe` equals the exit code of `go list` of each candidate alone, with and without tags, for those and for `@version`, `...`, `all`, `./own`; a second request
  asks only for new names); `./gradlew :cli:test --tests gokotlin.cli.CliTest` green (P-173 stubs and build); `./gradlew goldenTest -Pcase=` go_iface_packages,
  docs_interop_examples, http_dsl, import_alias_go, go_import_unbound, go_import_unbound_formatting, go_import_formatting, go_transitive, ctx_http, go_signal,
  concurrent_group, go_typed_consts, go_named_map_slice: all pass, no `.go` change; `./gradlew e2eTest -Pcase=` bubbletea_showcase, go_value_structs, third_party,
  go_package_names: pass; `gen/` and `build/gokt/bindings` of the e2e projects bubbletea_showcase, go_value_structs, third_party, go_package_names, gin_sqlite,
  go_fluent_builders, go_callback_structs, go_generic_structs, build_tags_binder, go_binder_gaps, http_dsl, go_time_channels and of genki's `app/` built with the CLI
  before and after: identical (`diff -r`); `./gradlew launcherSync`: `gokt/` unchanged. Full gate by the sentinel.
