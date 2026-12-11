# P-183 · Do not recompile a dependency for every consumer (GK-042)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | P-175 |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-042"; ADR-0045 |

## Goal
A dependency's compiled Go and its bindings are cached (keyed by its sources and the compiler version) and reused by every consumer.

## Scope
- in: measure first (genki library 35 s, app first build 75 s); share the bind cache across projects of one workspace (P-169)
- out: anything that changes the gen/ layout without an ADR

## Acceptance criteria
- [x] benchmark numbers before/after in the completion note (`scripts/bench-build.sh`)
- [ ] the second consumer's first build skips recompiling the unchanged dependency (partly: its Go packages are not bound again; its Kotlin compile stays per program, ADR-0045 rule 4, follow-up P-198)
- [x] Definition of Done (CLAUDE.md) satisfied (docs site edits listed for the sentinel)

## Notes
Source: GK-042 (info). Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-11
- Summary: measured first, then shared what can be shared without changing ADR-0045 rule 4.
  - **Measurement** (cold `gokt-jvm` per build, JDK 25, warm Go module cache; the owner's machine had another agent's Gradle running, noise about 1 to 2 s). genki copy in `/tmp`: library cold 21.8 s, `app/` cold 21.5 s (so `app/` = the library's build plus 3 files), `app/` with a warm binding cache 20.8 s. A project with genki's `import go.*` lines and no code: 12.8 s (JVM, stdlib, 87 k lines of stubs), so the library's own code is about 8 s of a program's build. JFR of `app/` (987 samples): `FrontendBridge.analyze` 559 (FIR resolve + checkers 424, Fir2Ir 121), `GoBindings` 71 (stub generation 51), `Phases.run` 42, `IrToGo.generate` 28, printer + gofmt 3. GK-042's 75 s included module downloads, which the Go module cache keeps.
  - **Why the Kotlin compile of the library stays per program**: the library and the program are one Kotlin module (one FIR session, one IR module lowered as a whole by `Phases.run`, which inlines the library's `inline` bodies into the program); the program's analysis needs the library's declarations and bodies, and the library's Go differs per program (`<program module>/gen/...` import paths, `//line` paths). Caching the library's generated Go alone would save the ~1 s backend share of ~20 s and keep the whole frontend. Skipping the library's analysis is ADR-0045 B or a header form: new ticket **P-198** (placeholder ID).
  - **What was built**: the binding cache is keyed by the **import closure** of each package, not by the project's `go.mod` (`compiler/driver/.../BindingCache.kt` `closureKeys` parameter, `GoBindings.closureKeys`: one `go list -e -mod=mod -modfile=<copy> -deps` per new package set, module path@version per package of the closure, a local replace by the content of its directory without nested modules, symlinks followed; fallback to the old key for main-module packages, errors, a listing that adds a requirement, a `vendor` directory, other `GOFLAGS`); entries are published atomically (temp file + rename) and, after a bind that rewrites `go.mod` (P-132), stored only under the closure they were bound with. The projects of one workspace **share one cache directory**: `build/gokt/cache` below the nearest `go.work` that lists the project (`Gokt.bindCacheDir`, `cli/.../Main.kt`), else the project's own. `scripts/bench-build.sh` has three workspace scenarios (library alone, app1 full build, app2's first build after app1).
  - **Benchmark** (`RUNS=3 scripts/bench-build.sh`, median; before = the base of this ticket, after = this change):

    | Scenario | Before | After |
    |---|---|---|
    | workspace: library alone, full build (--no-cache) | 9.17 s | 8.42 s |
    | workspace: app1 (uses the library), full build (--no-cache) | 9.42 s | 9.38 s |
    | **workspace: app2's first build, app1 built before** | **12.25 s** | **9.60 s** |
    | gin_sqlite, empty build/ (cold binding cache) | 12.29 s | 12.66 s |
    | gin_sqlite, warm binding cache, full build | 9.20 s | 9.73 s |
    | gin_sqlite, gokt bind (bind cache hit) | 1.14 s | 1.04 s |
    | hello world, full build | 6.18 s | 5.28 s |

    (the gin_sqlite and hello rows move within the noise; the closure listing is one `go list` of about 50 ms for genki's 70 packages). genki `app/` first build after the library, interleaved 3 runs each: 20.0 s with its own empty cache (= before) -> 18.3 s with the workspace cache; 64 of 70 packages hit, 6 are bound again because `app/` selects other versions of three indirect modules than the library (Q545).
- Deviations from ticket/spec (+ ADR link): the acceptance criterion "the second consumer's first build skips recompiling the unchanged dependency" is met for the **binding** of the dependency's Go packages (no `gokt-bind` run, `WorkspaceBindCacheTest`), not for its Kotlin compile, which ADR-0045 rule 4 keeps per program (reasons and numbers above; [ADR-0045 amendment P-183](../../docs/adr/0045-gokotlin-library-dependency.md)); follow-up ticket P-198. The ticket's "compiled Go ... cached" part is not built: it would be a ~5 % gain for a new wrong-hit risk. No `gen/` layout change. Spec 06 (flow diagram and key note) updated for the new key and place.
- Findings / open questions added to docs/open-questions.md: Q545 (a program selects other indirect module versions than its library), Q546 (no `GOOS` / `GOARCH` / `CGO_ENABLED` in the bind key; the shared cache widens the pre-existing gap). New ticket: `tickets/tbd/P-198-library-analysed-once.md`.
- Verification:
  - `./gradlew :compiler:driver:test --tests '*BindingCacheTest*' --tests '*BindClosureKeysTest*' --tests '*LocalReplaces*'` -> pass (13 + 6 + 4)
  - `./gradlew :cli:test --tests '*WorkspaceBindCacheTest*' --tests '*DependenciesTest*' --tests '*CliTest*' --tests '*Export*'` -> pass (3 + 32 + 40 + 8)
  - `./gradlew e2eTest -Pcase=library_dependency` / `library_dependency_tests` / `library_embed` -> pass; `./gradlew goldenTest -Pcase=go_transitive` -> pass (no golden output changes: the golden runner has no project module and keeps the old key)
  - `RUNS=3 scripts/bench-build.sh` before and after (table above); genki measured in a `/tmp` copy (read only for the original)
  - Negative cases covered: another version or replacement of a module of the closure, an edit of a replaced module (also through a symlink), a new file in it, a package of the main module, a package with an error, a `vendor` directory, other `GOFLAGS`, a project the `go.work` does not list, a `go.mod` rewrite during the bind that moves the closure; a changed library source / resource / compiler does not touch the bind key (a library source change that imports a new Go package binds only that package; a compiler change is the `gokt-bind` identity, P-132 test); cached and uncached `gen/` and stubs are byte-identical (`WorkspaceBindCacheTest`).
