# P-252a · Compile request: the native `gokt` resolves, the JVM compiles (build, run, test)

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12) |
| Depends on | P-251 |
| Split | P-252 was split by the owner (2026-12-12) into P-252a (this), P-252b, P-252c, P-252d; design and decisions in the ADR-0033 amendment "P-252" |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md section 3 and plan step 2; ADR-0033; ADR-0045 (dependencies, go.mod); `cli/` (`ProjectLayout`, `Dependencies`, `GoTestArgs`, `Export`, `BuildFiles`, `Main`) |

> **Scope after the split:** the versioned request and response (format in the ADR amendment), `gokotlin.cli.CompileMain <request.json>` and the worker request kind `compile-request`, the native `gokt build` / `run` / `test` building the request (root, sources, tests, `path:` and `module:` libraries, `gokt.yaml`, tags, transitive, go.mod sync / `completeSums` / `completeGoMod`, `GoVersionCheck`, go.work hint) and doing the tail itself (go.mod completion, digest record, `go build`/run, `go test` with `GoTestArgs`), the launcher storing the response (Go package targets stay in the JVM: ADR finding 5). `NoopBuild.kt` becomes the only digest. Old toolchains (no request format) get argv as today. Export / api-* / debug: P-252b. Plugin, `gokt-jvm`, e2e runner, cli tests: P-252c. JVM `init`/`add`/`move-root`/`clean`: P-252d. Until P-252c the JVM keeps its argv path for those callers (the one-implementation criterion is met when P-252c lands).

## Goal
Everything a build decides before compiling (project layout, `gokt.yaml`, dependencies, `go.mod` sync, Go package targets, test arguments, export packaging) is done once, in the native `gokt`; the JVM receives a resolved compile request and only compiles.

## Scope
- in: a versioned compile request (JSON or the `WorkerProtocol` framing): sources, test sources, stub directories, package map, output directory, flags, environment; a JVM entry point that executes exactly that request (`gokotlin.cli.CompileMain` or a `WorkerMain` request kind) and nothing else; the native `gokt` building the request from `gokt.yaml` and the layout (`launcher/` already has `Config`, `Project`, `Settings`: reuse, remove duplication); `go.mod` sync (`syncGoMod`, `completeSums`), go test arguments, export packaging in the launcher.
- in: the JVM CLI commands that only orchestrate (`gokt-jvm build/run/test/export` front ends) delegate to the request path; their own copies of the logic are removed (one implementation). The Gradle plugin keeps calling the JVM until P-254, through the same request entry point.
- out: binding and stub generation (P-253); the shared daemon (P-254).

## Acceptance criteria
- [ ] `gen/` byte-identical before and after for every golden, e2e app, the interop fixture, the launcher (`launcherCheck`) and genki
- [ ] the JVM side no longer reads `gokt.yaml` or walks the project tree (grep-level check in the completion note); one implementation of each moved rule
- [ ] the request format is versioned; an old toolchain with a new launcher (and the reverse) fails with one clear line
- [ ] `check`, `e2eTest`, `interopTest`, `-p gradle-plugin check`, `launcherCheck` green; ADR-0033 amended; docs (`reference/commands`, `start/project-layout`) unchanged or updated
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
The launcher is gokotlin compiled to Go, so this is dogfooding (ADR-0033: the launcher showcases interop): gaps in the dialect found here become tickets, not workarounds. Keep the JVM entry point small: it is the unit a later native image would build (postponed 2026-12-12).

## Completion note
- Date: 2026-12-12
- Summary: `gokt build`, `gokt run` and `gokt test` go through a versioned compile request when the toolchain reads one.
  - **Launcher** (`launcher/src/main/kotlin`):
    - `Resolve.kt` handles the project root and its sources, tests and uncompiled tests, `gokt.yaml`, the `path:` and `module:` dependencies (MVS, `go mod download` with "(required by gokt.yaml:N)"), the `go.mod` / `go.sum` sync and completion, `build/gokt/dependencies.txt` and the binding cache directory.
    - `CompileRequest.kt` covers format detection from the cli jar's resource `gokotlin/cli/compile-request-format`, the request JSON (one member per line), the response reader and the JVM start (start-up cache options of P-250).
    - `NativeBuild.kt` is the command line (a port of `Cli.parse`), tags, the Go version check, the go.work hint, the digest and no-op decision, the record with `program`, `go build` plus the program for `run`, and `go mod download` plus `go test` for `test`.
    - `GoTestArgs.kt` moved here from `cli/`. `Json.kt` is a small JSON reader.
    - `NoopBuild.kt` holds the one digest (`projectDigest`, format 5, P-251 parts).
    - `Launcher.kt` picks the request path, the legacy command line, or a one-line refusal (exit 2). The hidden `gokt build-request` prints the request.
  - **JVM** (`cli/`):
    - `CompileMain.kt` has `gokotlin.cli.CompileMain <request.json>` and the worker request `["compile-request", path]` (`WorkerEntry`). It parses and validates the request (format, command `compile`, absolute paths), then runs `ProjectLayout.of`, the binding, `Gokt.compile` and the response.
    - `Gokt.build`'s compile step was extracted as `Gokt.compile`, so the argv path and the request run the same code.
    - `ProjectLayout.load` now ends in `ProjectLayout.of` (the parse-based part).
    - `Library` takes an explicit resources directory.
    - `stubgen.Json` is public.
- Deviations (ADR-0033, section "Implemented: P-252a"):
  - No `bind.dir` in the request. The binder comes from the environment, as on the command line.
  - Libraries are listed in resolution order.
  - The toolchain's format is detected through a jar resource.
  - `last-build` gains a `program` line. A record without it is not trusted on the request path.
  - The parse-based layout checks now come after the project, Go version and go.work lines and the go.mod preparation.
  - `build --debug`, `debug`, `export`, `api-*`, `bind` and `sync` stay on the command line (P-252b/c).
  - The JVM keeps its resolver for the plugin, `gokt-jvm`, the e2e runner and the cli tests until P-252c. So "one implementation" and "an old launcher with a new toolchain fails in one line" are reached with P-252c, as the split scoped it. `NativeRequestTest` holds the two resolvers together until then.
  - The launcher's stand-ins for missing stdlib calls (`startsAt`, index loops) are tracked as P-257, not hidden.
- Grep-level check (the JVM's request path reads no `gokt.yaml` and walks no tree):
  - `grep -n "ProjectConfig\.\(load\|parse\)\|Files\.\(walk\|list\|newDirectoryStream\)\|ProjectLayout\.load\|Dependencies\.resolve\|findRoot" cli/src/main/kotlin/gokotlin/cli/CompileMain.kt` prints nothing.
  - `ProjectLayout.of` has no `Files.*` call.
  - Its one walk (`uncompiledTestFiles`) runs only when the request gives no list, i.e. on the command line.
  - `CompileMainTest` puts a broken `gokt.yaml` next to the request and gets the same `gen/` as `Gokt.build`.
- Findings: Q620 (stdlib gaps, ticket P-257 created), Q621 (two resolvers until P-252c), Q622 (signal exit code 130, empty `GOWORK`/`GOFLAGS`, order of the layout checks), Q623 (`gokt sync` / `bind` still argv; their records are not trusted by the native build).
- Docs: `docs/dialect.md` covers the request build and the `build/gokt` files. The texts for the docs site (`start/commands.md` "gokt build", `start/project-layout.mdx`, `decisions/tooling.md`) are in the major report to the sentinel; this run did not edit `../gokotlinDocs`.
- Verification (targeted; the full gate is the sentinel's, `-p gradle-plugin check` not run here because the plugin is untouched until P-252c):
  - `./gradlew launcherSync`: `gokt/` regenerated, 69 files.
  - `./gradlew launcherCheck`: OK. Step 4 now also checks that the launcher sent a request, that the record names the program, and that `gokt run` with nothing to compile starts no JVM. `gokt clean` names the request files.
  - `./gradlew :cli:test goldenTest`: green. The cli tests ran 163, 0 failed, including `CompileMainTest` (5), `NativeDigestTest` (4) and `NativeRequestTest` (2).
  - `./gradlew e2eTest interopTest`: green.
  - `gen/` byte-identical (with `//line` paths normalized to the copy directory) for every e2e app, with and without `--tests` (48 builds): master's `gokt-jvm build --no-cache` against the new native `gokt build --no-cache` through a request. Exit code, stdout and stderr were the same too.
  - Genki (`~/.cache/gokt-bench/genki`): the root, `app` and `examples/custom-sentinel` were built by master's `gokt` + JVM and by the new `gokt` + JVM in the same directory. `gen/`, `go.mod` and `go.sum` are byte-identical. `demo/shop-pipeline` exits 1 on both: it has no `src/main/kotlin`. A rebuild with nothing to do takes 13 ms, without a JVM.
