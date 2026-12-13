# P-303 · Go package qualifiers generated on demand only (P-295 cost)

| Field | Value |
|---|---|
| Stage / WP | Genki findings (GK-028 follow-up) |
| Depends on | P-295 |
| Route | major (stub generation + bind request + caches, touches ADR-0051) |
| Spec | docs/spec/06-go-interop.md (P-295 qualifier section), docs/adr/0051-go-package-qualifier.md |

## Goal
A project pays for the `` `package` `` qualifier object of a Go package only when one of its sources imports that package as a qualifier (`import go.crypto.sha256`, `import go.encoding.json as js`).

## Background
P-295 generates the qualifier object and the `go/<path>@qualifier.kt` typealias for every bound package with functions, vars or consts. Measured on a project binding 36 packages (30 get a qualifier), `gokt-jvm build --no-cache`, warm daemon, median of 5: stubs 1.71 MB to 2.54 MB (+49 %), public declarations 7871 to 11782, build 11.47 s to 12.82 s (+1.35 s, about 12 %). Projects that never write a package import pay this too. Owner decision 2026-12-13: generate only on demand (Q750 of P-295, renumbered on merge).

## Scope
- in: detect qualifier imports (`import go.<path>` whose target is a bound package, with or without alias) from the source scan the launcher/driver already does for binding requests (tree-based per [[tree-not-text]]: the import list, not regex over bodies); pass the set of qualifier packages in the bind/stub request; generate the object + `@qualifier.kt` only for those packages.
- in: the stub cache key and the up-to-date checks (launcher `Readiness`, workspace bind cache, Gradle plugin inputs) include the qualifier set, so adding or removing `import go.crypto.sha256` regenerates exactly what is needed and an unchanged set stays a no-op build.
- in: IDE: after adding a qualifier import, the next `gokt build` / sync makes it resolve; document this in `docs/ide.md` (before that it is "Unresolved reference" in the IDE).
- in: the launcher's own sources (`launcher/`) keep building (`launcherSync`, `launcherCheck`).
- in: re-measure with the P-295 setup: a project without qualifier imports must be back at the pre-P-295 stub size and build time (within noise); one with a single qualifier import pays only for that package.
- out: types through a qualifier (`json.Decoder`, Q748); qualifier name for `v3`-style paths (Q749).

## Deliverables
- launcher `StubGen.kt` / bind request model: the qualifier package set
- source scan: qualifier import detection
- cache key / readiness / Gradle plugin input changes
- ADR-0051 amendment P-303 (on-demand generation; the rejected "uniform" alternative now records the measured cost)
- `docs/dialect.md`, `docs/ide.md`, docs site page for the qualifier import

## Acceptance criteria
- [x] goldens `go_package_qualifier`, `go_package_qualifier_unsupported`, `go_package_import_qualifier`, `go_package_import_formatting` pass unchanged in Go output
- [x] a stub test: a request without qualifier imports generates no `` `package` `` object and no `@qualifier.kt`; with `import go.crypto.sha256` only `crypto/sha256` gets them
- [x] a launcher/CLI test: adding the import to a built project regenerates the stub and the build succeeds; removing it again drops the qualifier; an unchanged project is a no-op build
- [x] measurement table (before P-295 / P-295 uniform / P-303) in the Completion note
- [x] `launcherCheck`, `:compiler:driver:test`, Gradle plugin check if its inputs changed
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Implement on top of the P-295 work (P-295 and P-303 merge into main together, so main never carries the uniform cost).
- Bootstrap trap from P-295: a launcherSync with broken stub output cannot rebuild the launcher; recover with `git checkout -- gokt/` and sync again.
- `Readiness.stubbedPackages` lists `go.x.y@qualifier` entries (harmless, noted in P-295); keep or filter consistently.

## Completion note
- Date: 2026-12-13
- Summary: [ADR-0051 amendment P-303](../../docs/adr/0051-go-package-qualifier.md). The native binder's request (`BindRequest.qualifiers`, `launcher/src/main/kotlin/Binding.kt`) carries the import paths of the Go packages that a source imports as a qualifier: an `import go.<names>` without `.*` (alias or not) from the binder's own lexer scan (`scanSource`; every form of the directive, never a comment or string), whose names are exactly the Kotlin package of the package the binder resolves it to (`stubKotlinNames`, StubTypes.kt); `import go.crypto.sha256.new` resolves to the same package and is no qualifier import. The imports of the extension sources a build uses count too. `generateStubs(packages, nonNull, qualifiers)` decides eligibility over all bound packages as P-295 did, then keeps the requested ones (StubGen.kt `qualifiedPackages`). The stub-set cache key has a `qualifiers=` line; `writeStubs` writes `<stubs>/qualifiers.txt` (removed when the set is empty). The no-op build digest and the Gradle task inputs hash the sources already, so no change there (plugin untouched). `gokt doctor` (Readiness.kt): `goImports` now reads the imports with `scanSource` (it was a line scan), `stubbedPackages` leaves `@qualifier.kt` out, and an `import go.crypto.sha256` of a stubbed package that `qualifiers.txt` does not list is stale (`no stub for go.crypto.sha256 (as a qualifier)`). Hidden `gokt stub-gen --qualifiers a,b` for the stub generator tests. `gokt/` regenerated with `launcherSync`.
- Step 0 (merge of P-295 onto P-291): `go_package_qualifier.go` regenerated once with `-PupdateGolden` before any P-303 change; the only difference was P-291's readable form (`string(rt.Must(json.Marshal(..)))` for `rt.DecodeToString(rt.Int8s(..))`, three lines). The other three goldens passed unchanged. After P-303 all four `.go` / `.err` files are byte-identical to that state.
- Measurement (setup: a project with 16 star-imported std packages, `bufio bytes crypto/sha256 encoding/hex encoding/json fmt io math net/url os path/filepath sort strconv strings time unicode`, 25 bound with the default transitive binding; the variant "one qualifier import" adds `import go.crypto.sha256` and calls `sha256.sum256(..)`. `gokt-jvm build --no-cache` of this tree's `:cli:installDist`, `GOKT_NATIVE` set to each native gokt: "before P-295" built from `gokt/` of commit ca6ad63, "P-295 uniform" this tree after Step 0, "P-303" this tree now. One warm-up build per binary and project (bind cache and stub set warm, compiler daemon warm), then 5 runs alternating binaries and projects, median; noise about 0.3 s. Stub size = bytes of the `.kt` files below `build/gokt/bindings/go`, declarations = lines starting with `public`.)

  | | before P-295 (ca6ad63) | P-295 uniform | P-303 |
  |---|---|---|---|
  | no qualifier import: stubs | 1 092 822 B, 5538 decl., 25 files | 1 789 448 B (+64 %), 9040 decl., 47 files (22 `@qualifier.kt`) | 1 094 872 B (+0.2 %, Q754), 5538 decl., 25 files |
  | no qualifier import: build | 6.22 s | 7.09 s (+0.87 s, +14 %) | 5.98 s (within noise) |
  | one qualifier import: stubs | does not compile (P-165 diagnostic) | 1 789 448 B, 9040 decl., 47 files | 1 097 625 B, 5547 decl., 26 files (1 `@qualifier.kt`) |
  | one qualifier import: build | (4.96 s to the error) | 6.99 s | 6.09 s |

  P-295's own measurement (Q750: 36 bound, 30 with a qualifier) was +49 % stubs and +1.35 s; this project binds 25 packages, 22 of which would get a qualifier.
- Deviations: Gradle plugin unchanged (its tasks have the sources and tests as inputs already), so `-p gradle-plugin check` was not run. `goImports` of `gokt doctor` switched from a line scan to `scanSource` (needed to tell a star import and every directive form apart, per tree-not-text); its result format is unchanged (`go.x.y`, `go.x.y.*`). Docs site (`../gokotlinDocs`) not updated, excluded by the brief (Q752).
- Findings / open questions added to docs/open-questions.md: Q752 (docs site), Q753 (a qualifier import only in an uncompiled test is not part of the no-op digest, as any `import go.*` of such a test), Q754 (the P-295 suppressions stay on every stub file, +0.2 %). Q750 closed (docs/close_questions.md).
- Tests added: `StubGeneratorTest` `P-303 without a qualifier import no package gets the qualifier object or file, with one only that package does` and `P-303 adding a qualifier writes its file and the object, removing it drops both, ...` (the P-295 cases now pass their qualifiers; the pre-P-295 file lists are back); launcher `BinderTest` `the request names the packages imported as a qualifier, in every form of the directive, and no member or star import (P-303)`; `ReadinessTest` `an import of a package as a qualifier is stale until the stubs were written for it (P-303)`; cli `QualifierStubsTest` (built project: add `import go.crypto.sha256`, the stubs get the qualifier for that package only, the Go is `sha256.Sum256(`, the program runs; remove it, the qualifier is gone while the package stays bound; a no-op build after each step).
- Verification (2026-12-13, tree copy gokotlin-P-303): `launcherSync` then `launcherCheck` PASS (`check-launcher: OK`; the new launcher tests run by name with `gokt-jvm test -- -v -run P_303`: both PASS); `goldenTest -Pcase=` go_package_qualifier, go_package_qualifier_unsupported, go_package_import_qualifier, go_package_import_formatting: PASS, Go output unchanged; `:compiler:driver:test --tests gokotlin.driver.stubgen.*` PASS (86 tests); `:compiler:frontend-bridge:test` PASS; `:cli:test --tests gokotlin.cli.QualifierStubsTest` PASS.
