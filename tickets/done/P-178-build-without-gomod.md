# P-178 · `gokt build` in a directory with `gokt.yaml` but no `go.mod` must not build the parent project (GK-040)

| Field | Value |
|---|---|
| Stage / WP | genki findings 2026-12-10 (second wave) |
| Depends on | — |
| Route | major (owner 2026-12-10: every agent is the major until revised) |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-040"; `cli/.../ProjectLayout.kt`, `launcher/src/main/kotlin/Project.kt` |

## Goal
The project root search stops at the first `gokt.yaml`; a missing `go.mod` there is a clear error.

## Scope
- in: CLI and native launcher identical (`launcherCheck`)
- in: print the resolved project root in `--verbose` and when it differs from the cwd

## Acceptance criteria
- [x] CLI + launcher test: `app/` with `gokt.yaml` and no `go.mod` gives `gokt: app/gokt.yaml found but no go.mod in app/ ...` and exit 1; the parent `gen/` is untouched
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Source: GK-040. Read the finding in full for the repro, the actual output and the suggested fix.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary:
  - The project search stops at the first directory with a `gokt.yaml` (`cli/.../ProjectLayout.kt` `findRoot`, `launcher/src/main/kotlin/Project.kt` `findProjectDir` / `findProjectRoot`): with a `go.mod` it is the project, without one it is `gokt: app/gokt.yaml found but no go.mod in app/: a gokotlin project is a Go module, run go mod init <module> in <abs dir> (gokt init or gokt add app|lib writes a new project)`, exit 1, for every command that works on a project (`build`, `run`, `test`, `bind`, `stubs`, `clean`, `export`, `api-dump`; native `clean`, `sync`, and `doctor` with a `FAIL project` line). A directory with neither file keeps searching upwards (a P-169 workspace root has neither, its projects have both). The native `gokt` reads the pinned version of the `gokt.yaml` directory, not of the parent (`versionFor`).
  - `gokt: project <root>` on stderr when the project directory is not the working directory, or with `--verbose` / `GOKT_VERBOSE=1` (`ProjectLayout.announceRoot` in `Gokt.build`, `Gokt.stubs`, `Export.run`, `Clean.run`; native `announceRoot` in `clean`).
  - Tests: `CliTest` "a gokt_yaml without go_mod stops the project search, the parent project is untouched, the root is named when it is not the cwd (P-178, GK-040)" (six commands from `app/` and `app/src/main/kotlin`, exact message, the parent's `gen/` and `build/` absent; the root line from a subdirectory, none at the root, one with `--verbose`); launcher `InitCleanTest` "a gokt_yaml without a go_mod stops the project search, the parent project is untouched (P-178)" (detection, message, `clean` exit 1, version not the parent's pin, the parent's `gen/` kept); `scripts/check-launcher.sh` step 4: `gokt build` in `app/` and `gokt clean` in `app/src/main/kotlin` through the JVM CLI and the native `gokt` give the same rc 1 and text, the parent's `gen/` and `build/gokt` stay byte-identical, `gokt build` in `src/` prints `gokt: project <root>` in both.
  - Docs: `docs/dialect.md` (`gokt build` bullet). The docs-site change is listed in the major report (not applied here).
- Deviations from ticket/spec: the root line when it differs from the cwd is printed in every mode (GK-040 suggested `--plain`), one line on stderr. The Gradle plugin is unchanged (it runs the CLI in the project directory, which has the `go.mod`).
- Findings / open questions added to docs/open-questions.md: none.
- Verification:
  - `mise exec -- ./gradlew :cli:test --tests '*CliTest*P-178*' --tests '*CliTest*clear error*' --tests '*CliTest*P-03)'`: 9 tests, 0 failures
  - `mise exec -- ./gradlew launcherSync`, launcher unit tests (`gokt-jvm test` in `launcher/`): ok
  - `mise exec -- ./gradlew build` (`:cli:test`, goldenTest 402 + 9 debug passed, launcherCheck incl. the new step 4 lines): BUILD SUCCESSFUL
  - manual (`/tmp/p178`): `gokt-jvm init gen --local-rt <repo>/rt`, then `gen/app/` with `gokt.yaml` and `src/main/kotlin/Main.kt`, no `go.mod`; in `gen/app`: `gokt-jvm build` and the native `GOKT_JVM_HOME=<repo>/cli/build/install/gokt /tmp/p178/gokt --plain build` (built with `go build -o /tmp/p178/gokt ./gokt`) both exit 1 with the message, `gen/gen` is not created; native `gokt clean` in `app/src/main/kotlin` exits 1, `gokt doctor` shows `FAIL project ...`; native `gokt --plain build` in `gen/src/main/kotlin` prints `gokt: project /tmp/p178/gen`, exit 0.
