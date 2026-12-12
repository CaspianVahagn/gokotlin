# P-252b · `export`, `api-dump`, `api-check` and `debug` orchestrated by the native `gokt`

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12), split of P-252 |
| Depends on | P-252a |
| Route | major |
| Spec | docs/adr/0033-native-gokt-launcher.md, amendment "P-252" (accepted 2026-12-12: option A, request format, what moves); docs/research/2026-12-compiler-cost-and-bootstrap.md |

## Goal
The commands that call `Gokt.build` and then do more (export packaging, the API dump and check, the debugger start) run their orchestration in the native `gokt` over the P-252a request; the JVM only compiles.

## Scope
- in: `Export` packaging (staging dir, `.gokt-marks`, module files), `ApiDump` orchestration (`gokt-api` is Go already), `Debug` (Delve start, absolute `//line` paths via `linePaths` in the request); their flags and messages unchanged.
- out: plugin / `gokt-jvm` / tests switching to requests (P-252c).

## Acceptance criteria
- [ ] `gokt export`, `gokt api-dump`, `gokt api-check`, `gokt debug` give the same files and output as before (interop fixture byte-identical, `interopTest`, the export goldens, the debug tests)
- [ ] the JVM side has no copy of the moved orchestration once P-252c lands (note what remains until then)
- [ ] `launcherCheck`, `interopTest`, `goldenTest` (debug cases) green; docs updated where behaviour or messages change
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-12
- Summary: with a toolchain that reads compile requests, the native `gokt` runs `export`, `api-dump`, `api-check`, `build --debug` and `debug` itself; the JVM compiles a request.
  - **Launcher** (`launcher/src/main/kotlin`):
    - `NativeExport.kt`: the staging directory `build/gokt/export` and the `--out` check against it, the `go.mod` preparation of the libraries, the request with `"targets": {"export": <stage>}` and `"linePaths": "relative"|"none"`, the program's package removed, the package list, the tree's `go.mod` (`rt` at the toolchain's version from the response), `go.sum`, `api.txt` through `gokt-api` (with the project's `rt` replace while it runs), the README, and the comparison with `--out` (`--check`; or written, stale files removed, empty directories pruned; a repository's README, licence and `.git` left alone; a foreign `go.mod` refused).
    - `NativeApi.kt`: `api-dump` / `api-check`; without `--dir` a build through the request with `--export-check`, then `gokt-api` on `gen/`; with `--dir` only `gokt-api`, no JVM. `gokt-api` is found as on the JVM (`GOKT_API`, next to `GOKT_BIND`, else built from `GOKT_BIND_DIR`).
    - `NativeDebug.kt`: `build --debug` and `debug`: the build with `"linePaths": "absolute"` (the digest's debug part), `go build -gcflags=all=-N -l`, and for `debug` the headless Delve, the `--break` breakpoints through its JSON-RPC API, the attach lines, the wait.
    - `NativeBuild.kt`: `ParsedCommand.all` (repeated `--break`), `buildThroughRequest(debug)`, the dispatch; `CompileRequest.kt`: `CompileOptions.linePaths` / `exportStage`, the response's `toolchain` / `kotlin`; `Launcher.kt`: `REQUEST_COMMANDS`.
  - **JVM** (`cli/`): `CompileRequest` reads `"targets": {"export": <dir>}` and `"linePaths": "none"`; `CompileMain` compiles an export request with `Export.compile` (the compile step of `Export.run`, extracted and shared) and answers with the export targets and the toolchain's versions; `Gokt.bindStubs` became `Gokt.stubsFor` (no unused parameters).
- Deviations (ADR-0033, section "Implemented: P-252b"):
  - Request format 1 is extended (export targets, `linePaths: none`, `toolchain` / `kotlin` in the response), not bumped: no release reads format 1 yet; a P-252a toolchain refuses an export request in one line.
  - `gokt debug` forwards an interrupt or termination request to Delve and returns Delve's exit code (Delve ends the program); without `--break` it opens no connection to Delve (Q625).
  - Delve's reply is read with the launcher's JSON reader, not with the JVM's regexes; the text of a refused breakpoint is the unescaped `error`.
- What remains on the JVM until P-252c (the second criterion): `Export.run` with `parseGoMod` / `goMod` / `readme` / `pruneEmptyDirectories`, `ApiDump.run` / `dumpTo` / `find`, `Debugger` / `DelveClient` / `DelveReply`, and `Cli.buildCommand`'s `debug` branch, for the Gradle plugin (worker `export`, `api-dump`, `api-check`; `javaexec` `debug`), `gokt-jvm`, the e2e runner (`interopTest` exports through `Cli.execute`) and the cli tests (`ExportTest`, `ApiDumpTest`, `DebugTest`). P-252c moves those callers and deletes them; `cli/.../NativeCommandsTest.kt` holds the two copies together until then (Q624).
- Findings: Q624 (two orchestrations until P-252c), Q625 (debug signals and exit code), Q626 (`api-dump --out` into a missing directory, `gokt-api.exe` lookup; same on both sides, not changed).
- Docs: `docs/dialect.md` (the request build covers debug, export, api-*; Ctrl+C in `gokt debug`), `docs/debugging.md`. The texts for the docs site (`start/commands.md`, `start/debugging.md`, `decisions/tooling.md`) are in the major report to the sentinel; this run did not edit `../gokotlinDocs`.
- Verification (targeted; the full gate is the sentinel's):
  - `./gradlew :cli:installDist launcherSync`: `gokt/` regenerated (72 files: `NativeApi.go`, `NativeDebug.go`, `NativeExport.go` new), gofmt-clean, `go vet` clean.
  - `./gradlew launcherCheck`: OK. Step 4 now also compares `export --out out` (tree byte-identical), `export --check`, `api-dump` (`api.txt` identical), `api-check --strict` and `build --debug` (debug binary, `gen/` identical with the absolute paths normalised) between the native `gokt` and `gokt-jvm`. The launcher unit tests include `launcher/src/test/kotlin/NativeCommandsTest.kt` (8 tests: go.mod parse and text, README, the `--out` comparison, `.git` and pruning, breakpoints, Delve replies, repeated flags, the export request).
  - `./gradlew :cli:test`: 163 tests; the two `NativeDigestTest` cases that expected `build --debug` on the command line were updated and pass (`NativeDigestTest` 4, `NativeRequestTest` 2, `NativeCommandsTest` 5 with Delve, `CompileMainTest` 6, `ExportTest` 8, `ApiDumpTest` 3, `DebugTest` 2: green).
  - `./gradlew interopTest`: 9 passed (`consumer_lib export` included). The committed tree `tests/interop/consumer/lib` is what the native export writes (`gokt export --out ../consumer/lib --check` through a request: up to date; `NativeCommandsTest`).
  - `./gradlew goldenTest`: 482 passed, 0 failed (the `tests/debug` cases `debugger_tour` and `fib` with the Delve stage).
  - By hand, 26 command lines on copies of the same projects (export with and without `--no-line`, without `--out`, into the stage, stale / changed / pruned trees, a repository README and `.git`, a foreign `go.mod`, a library, a program-only project; `api-dump`, `--out`, `api-check` loose and `--strict`, `--dir` inside and outside a project, a missing `--dir`; `build --debug` of a program, a library, with `--tests`; `debug` without `fun main`, with a bad `--break`): exit code, stdout, stderr and files equal between `gokt-jvm` and the native `gokt`. `gokt debug` with a scripted Delve client on both sides: the same breakpoints, the stop at `Main.kt:7`, the same attach lines; SIGINT and SIGTERM to the native `gokt debug` end Delve and the program, exit 0.
