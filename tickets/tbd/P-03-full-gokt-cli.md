# P-03 · Full gokt CLI and the configuration home

| Field | Value |
|---|---|
| Stage / WP | S8 (plan S8.1) |
| Depends on | R-01; **owner decision 1** (config home) for the knob work; none for `clean`, `--version`, help, exit codes |
| Route | scout (after owner decision 1) |
| Spec | gokotlin-implementation-plan.md S8.1; docs/spec/07-test-harness-and-cli.md; ADR-0022, ADR-0026; Q220, Q156 (`bind.transitive`, `bind.extra`, P-19 / P-26 out of scope lists) |

## Goal
`gokt` is a complete, consistent command set with one documented place for project settings, usable standalone and through the Gradle plugin.

## State today (read from the code, 2026-12-03)
- Commands in `cli/.../Main.kt`: `build [--debug]`, `run [-- args]`, `debug [--listen] [--break]`, `stubs [--sources --work]`, `init [dir] [--module --name --force --local-rt]`. Unknown command prints `USAGE` and exits 2. The usage line is one long string.
- Plan S8.1 lists `init build run test bind api-dump clean` and `gokt.yaml` (Kotlin source dirs, output package path). Missing: `test` (-> P-45), `bind` (today `stubs`, which writes the Go binding stubs without compiling; the plan's `bind` is that), `api-dump` (needs S6 export, P-01), `clean`, `--version`, `--help`.
- Project settings are hard-coded in `ProjectLayout.load`: sources `src/main/kotlin`, output `gen/`, work dir `build/gokt`, module path from `go.mod`. Knobs by environment variable: `GOKT_BIND_DIR`, `GOKT_BIND` (prebuilt `gokt-bind`), `GOKT_BIND_TRANSITIVE=0` (P-19, "until `bind.transitive`"). Gradle plugin extension `gokotlin {}` (ADR-0026): `version`, `goktHome`, `bindDir`, `sourceDir`, `stubsDir`, `stdlibDir`, `addStubs`, `addStdlib`, `runTasks`; the plugin runs the CLI by `javaexec`, so every Gradle task is a CLI call.
- **`gokt.yaml` was never decided.** S8-07 (`gokt init`) listed "decide in S8-05 whether it is still wanted"; S8-05 / ADR-0022 do not mention it. No file in the repository reads or writes it. ADR-0026 made the Gradle build the IDE analysis model and the way `gokt init` projects build, so the plan's premise (a CLI-only project has no other place for settings) is weaker than when it was written.

## Scope
- in (no decision needed): `gokt clean` (removes `gen/` and `build/gokt`, keeps the `gokt-bind` cache unless `--all`), `gokt --version` (gokt version + pinned Kotlin version, the T24 release metadata), `gokt --help` / `gokt <cmd> --help`, one usage table, exit codes documented (0 ok, 1 project or compile error, 2 usage or internal error, as `Gokt.build` returns today), `gokt bind` as the name of `stubs` (`stubs` stays an alias, the IntelliJ plugin and the Gradle task call it), `gokt build` flags for the knobs that exist as environment variables today (`--bind-transitive=<0|1>`; `GOKT_BIND_TRANSITIVE` stays as the default source)
- in (after owner decision 1): the config home for `bind.transitive`, `bind.extra: [pkg...]` (extra packages bound beyond depth 1, Q156/Q220), source dir, output package path; `gokt init` writes it if it is a file; the Gradle extension maps to it per the decision; `docs/dialect.md` (project layout chapter) and `docs/ide.md`
- in: unit tests in `cli` (`CliTest`: each command, each exit code, unknown flag, `clean` leaves sources and `go.mod` untouched)
- out: `gokt test` and Kotlin tests (P-45); `gokt api-dump` (P-43, depends on P-01 export); `gokt upgrade`; shell completion; native image; a native Go front end of `gokt` written in gokotlin (P-51, ADR-0033: it takes over this command table, so keep the table a plain list of commands, flags and exit codes)

## Deliverables
- `cli/src/main/kotlin/gokotlin/cli/` (`Main.kt` split into a command table), `Clean.kt`; config reader per decision 1; `ProjectLayout` reads settings; Gradle extension mapping; `docs/dialect.md`, `docs/ide.md`, `docs/dev-setup.md` (command list)

## Acceptance criteria
- [ ] every command of plan S8.1 that exists after P-45 / P-43 is listed by `gokt --help` with its flags; unknown input exits 2 with the usage
- [x] `gokt clean` then `gokt build` reproduces `gen/` byte-identically (DoD 6)
- [ ] `bind.transitive` and `bind.extra` work from the chosen config home, and the environment variable still works; a golden or CliTest case binds a package at depth 2 by `bind.extra` (Q156)
- [ ] the Gradle extension and the CLI agree on every setting (a test that sets it in `gokotlin {}` and sees the CLI receive it)
- [ ] Q220 note updated (`bind.transitive: 0` is the per-project escape hatch)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = (c) `gokt.yaml` is the single source of project settings: the CLI reads it, the Gradle plugin reads the same file (never the reverse), the `gokotlin {}` extension keeps only Gradle-specific values (version, task wiring); reason: `gokt build` from the shell and the P-51 launcher (which calls the JVM CLI directly) must produce the same `gen/` as `goktBuild`. #2 = (a) `gokt bind`, `stubs` stays an alias. #3 = P-45 #1 (c). #4 = (a) `clean` keeps the `gokt-bind` binary and binding cache, `clean --all` removes them.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Where do project settings live | (a) `gokt.yaml` only (the plan); (b) the Gradle `gokotlin {}` extension only (the CLI keeps flags and environment variables and the plugin passes them); (c) both, `gokt.yaml` is the source and the extension is a typed view that writes the same flags; (d) CLI flags + `GOKT_*` environment only, no file | (b) for projects that use Gradle (all `gokt init` projects) with the CLI flags as the single interface the plugin calls, and no `gokt.yaml` until a CLI-only user asks: two file formats for the same few knobs (`bind.transitive`, `bind.extra`, source dir) drift, `gokt.yaml` needs a YAML dependency in the CLI and a schema, and ADR-0026 already made Gradle the home of the IDE model. If the owner wants CLI-only projects to be first class, pick (c) and make the plugin read `gokt.yaml`, never the reverse |
| 2 | Name of the binding command | (a) `gokt bind` (plan), `stubs` kept as alias; (b) keep `stubs` only | (a): the plan and the Gradle task `goktStubs` can keep their names; a rename of the CLI word is cheap if the alias stays |
| 3 | `gokt test` meaning (decided in P-45, listed here because it shapes the CLI) | see P-45 | see P-45 |
| 4 | `gokt clean --all` deletes the shared `gokt-bind` binary and the binding cache | (a) `clean` keeps them, `--all` removes them; (b) always remove everything below `build/gokt` | (a): the bind binary build costs seconds and `go install` may be offline |

## Progress note (2026-12-03, scout)
The ticket stays open: owner decision 1 (config home) is not made. Done, with owner decisions 2 (`bind`, `stubs` stays an alias) and 4 (`clean` keeps the `gokt-bind` binary and the binding cache, `--all` removes them):
- `cli/.../CommandTable.kt`: one plain table of commands, flags and exit codes (data only, P-51 reuses it); `Cli.kt` parses against it and returns exit codes (`Cli.execute`, `main` only exits); `--help` / `-h` / `help`, `gokt <command> --help`, `--version` (`gokt vX.Y.Z (Kotlin 2.4.21)`, from `gokt-build.properties`, `BuildInfo.kt`); unknown command, unknown option, missing value, stray argument: exit 2 with the usage.
- `gokt clean [--all]` (`Clean.kt`), `gokt bind` with `stubs` as alias, `--bind-transitive=<0|1>` on `build`, `run`, `debug`, `bind` (`GOKT_BIND_TRANSITIVE` stays the default source), `--no-cache` (P-04).
- Exit codes documented in the table, `docs/dialect.md`, `docs/dev-setup.md` (command list) and `docs/ide.md`.
- `CliTest`: every command, exit codes 0/1/2, unknown flag, `clean` leaves sources and `go.mod` untouched, `clean` then `build` and `clean --all` then `build` reproduce `gen/` byte for byte.
- Acceptance: the first criterion (every command listed by `--help`) holds for the commands that exist today (`test` waits for P-45, `api-dump` for P-43) and stays unticked; the second is ticked; the bind.transitive / bind.extra, Gradle-extension agreement and Q220-note criteria wait on decision 1.
Waits on decision 1: `gokt.yaml` or the Gradle extension as the home of `bind.transitive`, `bind.extra`, the source dir and the output package path (and the Gradle test that the extension reaches the CLI), the Q220 note, `gokt init` writing a config file, the project-layout chapter of `docs/dialect.md`.
