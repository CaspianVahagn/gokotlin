# P-435 · IDE stubs for the Go modules that go.mod requires, before any import

| Field | Value |
|---|---|
| Stage / WP | S8 tooling (owner request 2026-12-21, for 0.16.0-alpha) |
| Depends on | — |
| Route | scout |
| Spec | docs/ide.md (goktStubs), docs/dialect.md (bind.extra, P-19 transitive binding) |

## Goal
A Go module that `go.mod` requires directly has stubs in `build/gokt/bindings` without any `import go.…` line. This gives IntelliJ completion and auto-import for its first-level API as soon as the dependency is added.

## Problem (owner)
After `go get github.com/x/y` (or a hand-edited `require`), the IDE knows nothing about the module. `gokt bind` binds only the packages that the sources import (plus the transitive level, P-19). So `y.` has no completion, and Kotlin auto-import has nothing in its index to offer until one import is written by hand and `goktSync` runs. The workaround today is `bind.extra: [github.com/x/y]` in `gokt.yaml`.

## Scope
- in:
  - **What gets stubbed.** For every direct `require` of `go.mod` (not `// indirect`, not `rt`, not a gokotlin `dependencies:` module, which already has its Kotlin API), stub the module's root package and its first-level packages. Skip `internal/`, `testdata`, `example(s)`, `cmd/` and `main` packages.
  - **Where they go.** These packages go into the IDE stub set only (`goktStubs` / `gokt bind`). They do not join the build's bind set, so the compile and its cache key stay unchanged. A package that the sources import is bound as today.
  - **Size limit.** A per-module cap (e.g. 40 packages) keeps huge modules such as `golang.org/x/tools` from flooding the index. Above the cap only the root package is stubbed, with a note line.
  - **Opt-out.** `bind.ide: false` in `gokt.yaml` turns it off. `GOKT_IDE_STUBS=0` turns it off for one run.
  - **Up-to-date check.** `go.mod` is already an input of `goktStubs`. Check that adding a `require` makes the task run again.
  - **Cost.** Measure the cold and warm bind cost on gokt-realword and genki (the bind cache is per module version). Report the number of stub files added.
- out:
  - the IDE reacting to a go.mod change without a Gradle sync (P-436);
  - Go standard library packages that no source imports.

## Acceptance criteria
- [x] A scaffolded project plus a `require` line, then `gokt bind`: stubs for the root and first-level packages exist. `./gradlew -PideProbe compileKotlin` resolves a file that imports one of them.
- [x] The build output (`gen/`) and the build cache key are unchanged by the new stubs (test).
- [x] `bind.ide: false` and the cap are tested (launcher unit test + one CLI test).
- [x] The cost numbers are in the completion note.
- [x] docs/ide.md, docs/dialect.md (project layout `bind.ide`) updated; the docs site (`interop/`, `reference/agents.mdx`) is the sentinel's (text proposed in the scout report).

## Completion note
- Date: 2026-12-21
- Summary: `GoBinder.stubsFor(..., forIde = true)` (launcher/src/main/kotlin/Binding.kt) adds the IDE-only packages of the direct requirements of `go.mod` ([idePackagesOf]: `go list -m -e all` without the main module, `// indirect`, `rt` and the modules of `dependencies:`; a module without a directory in the Go module cache is a note; `go list -e module/...` filtered by [idePackageSelection]: root and first level, not `internal`, `testdata`, `vendor`, `example(s)`, `cmd`, `main`, `_x`, packages with a `go list` error; over 40 the root package alone with a note). The stub set that the compile is given is generated and written from the compile's own bind JSON as before; the IDE files are the files of the set of both that the compile set does not have ([writeStubs]), so the compile's files and the returned list are byte-identical with or without them, `gen/` and the build digest do not change. Only the callers that write `build/gokt/bindings` pass `forIde` (`gokt bind`, `compileStubs` when it writes `bindings`, `ideStubsAfterCompile`), never the `compile-stubs` directory. A package that cannot be bound is skipped with a note (all at once, else module by module); with no binder and no Go import of the sources the extras are skipped (verbose note) so a build that needs no binder still passes. Opt-outs: `bind.ide: false` (`GoktYaml.bindIde`, `ProjectConfig.bindIde`), `GOKT_IDE_STUBS=0` (`ideStubsOf`). The JVM CLI has no binder (since P-260 the native `gokt` binds): its mirror is the `bind.ide` key of `ProjectConfig` (cross-checked by the config tests). Gradle plugin: `go.mod` was already an input of `goktStubs`/`goktBuild` (a new `require` reruns them, tested); `GOKT_IDE_STUBS` is now part of `goEnvironment`.
- Where: the set that `build/gokt/bindings` gets (IDE and compile share the directory); the compile is given the file list returned by `stubsFor`, which excludes the IDE files.
- Deviations from ticket/spec (+ ADR link): none. The brief said `gokt-jvm bind` has a JVM path; there is none (only config parsing in `ProjectConfig`).
- Findings / open questions added to docs/open-questions.md: Q1122 (no transitive level for the IDE packages), Q1123 (the build writes them too, cold cost), Q1124 (listing not cached).
- Cost (tree `gokt-jvm`, copies of gokt-realword and genki in /tmp, bind cache removed for cold, `GOKT_IDE_STUBS=0` / `1`): gokt-realword cold 3.0 s / 6.1 s, warm 0.84 s / 0.94 s, stub files 61 / 67 (+6); genki cold 4.3 s / 8.2 s, warm 1.4-1.5 s / 1.6-1.7 s, stub files 112 / 161 (+49).
- Docs: docs/ide.md (goktStubs row, "A new dependency"), docs/dialect.md (`bind.ide` in the layout and the paragraph "Stubs of the required modules for the IDE"), CHANGELOG. Docs site (not edited here): see the scout report.
- Verification: `./gradlew launcherSync launcherCheck`; launcher tests BinderTest (4 new), GoktYamlTest; `:compiler:driver:test --tests ProjectConfigTest`; `:cli:test --tests IdeStubsTest --tests NativeDigestTest`; `-p gradle-plugin test --tests 'GokotlinPluginTest.a new require*'` (up to date check, stubs without import, `-PideProbe compileKotlin` resolves a file that imports them, `GOKT_IDE_STUBS=0`).
