# P-252c · Gradle plugin, `gokt-jvm`, e2e runner and cli tests on compile requests; the JVM stops resolving

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12), split of P-252 |
| Depends on | P-252a, P-252b |
| Route | major |
| Spec | docs/adr/0033-native-gokt-launcher.md, amendment "P-252" (accepted 2026-12-12: option A, request format, what moves); docs/research/2026-12-compiler-cost-and-bootstrap.md |

## Goal
Every JVM-side caller gets its compile through the native `gokt` (resolve) and the request entry point, so the JVM has no project resolution left (the "one implementation" criterion of P-252).

## Scope
- in: the Gradle plugin provisions the native `gokt` (`goktNative` task: `go build` from a checkout's `gokt/`, else `go install github.com/CaspianVahagn/gokotlin/gokt@<version>`; the `gokt/vX.Y.Z` tag is pushed before `vX.Y.Z`) and its tasks resolve through it while keeping the warm worker (request kind `compile-request`); `gokt-jvm` stays a user command and resolves through its native `gokt` (the `BindSetup` route); the e2e runner and the ~90 in-process cli test builds use requests (one Gradle task builds the native binary once); the JVM's `ProjectLayout` / `Dependencies` / digest / test-args copies are removed. The plugin's divergent `GoktTestTask.afterCommand` (`go test` without the build's `-tags` and the P-239 package rule) goes through the launcher.
- in (from P-252b, its second criterion): the JVM's copies of the orchestration that the native `gokt` now runs are removed with their last callers: `Export.run` (with `parseGoMod`, `goMod`, `readme`, `pruneEmptyDirectories`), `ApiDump.run` / `dumpTo` / `find`, `Debugger` / `DelveClient` / `DelveReply` and the `debug` branch of `Cli.buildCommand` (callers today: plugin worker `export`, `api-dump`, `api-check`, `javaexec` `debug`; `gokt-jvm`; the e2e runner's `exportStep` / `apiStep`; `ExportTest`, `ApiDumpTest`, `DebugTest`); `Export.compile` stays (the request's export compile); `NativeCommandsTest` goes with the copies (Q624).
- out: the plugin's configuration-time `ProjectConfig` read for IDE source roots (separate ticket if needed); `gokt serve` (P-254).

## Acceptance criteria
- [ ] grep-level: no `gokt.yaml` read or project tree walk left in `cli/` and `compiler/driver` outside `CompileMain`'s request (completion note lists the check)
- [ ] `check`, `e2eTest`, `interopTest`, `-p gradle-plugin check`, `launcherCheck`, `releaseDryRun` green; genki `gen/` byte-identical
- [ ] a release-like setup (no checkout) provisions the native `gokt` for the plugin offline from a warm module cache (TestKit or dry run)
- [ ] docs (`start/commands`, `start/ide`, `docs/release.md`) updated
- [ ] Definition of Done (CLAUDE.md) satisfied
