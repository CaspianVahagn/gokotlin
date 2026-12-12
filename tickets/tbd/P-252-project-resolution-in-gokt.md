# P-252 · Project resolution in the native `gokt`; the compiler JVM gets a resolved request

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12) |
| Depends on | P-251 |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md section 3 and plan step 2; ADR-0033; ADR-0045 (dependencies, go.mod); `cli/` (`ProjectLayout`, `Dependencies`, `GoTestArgs`, `Export`, `BuildFiles`, `Main`) |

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
