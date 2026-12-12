# P-254 · `gokt serve`: one warm compiler per user and toolchain, shared by the CLI, Gradle and the IDE

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory (owner 2026-12-12) |
| Depends on | P-249, P-250, P-252a, P-252c |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md plan step 3; ADR-0032 ("Follow-up for P-51": `gokt serve`), P-188 (machine-wide budget); ADR-0033 |

## Goal
The machine runs at most one compiler JVM per toolchain version: a daemon started and owned by the native `gokt`, used by `gokt build/run/test`, by the Gradle tasks (which call `gokt`) and by the IDE sync; the per-Gradle-daemon warm workers go away.

## Scope
- in: `gokt` starts the daemon on demand (with the AOT cache of P-250) and talks to it over a unix socket in `~/.gokt` (permissions 0600 as authentication; Windows: named pipe or loopback with a token file, decide); version handshake; requests queued (FrontendBridge is one at a time, Q27); idle exit; a memory ceiling with replacement (rules from P-249); a crashed or busy daemon falls back to a one-shot JVM and never fails a build; `gokt serve --stop` / `--status`.
- in: the Gradle plugin's `goktBuild` / `goktStubs` / sync call `gokt` instead of `javaexec` / `WarmCompilers`; `WarmCompilers` and the slot files are removed; `goktRun` / `goktDebug` keep running the program on the terminal.
- out: native image of the compiler (postponed 2026-12-12).

## Acceptance criteria
- [ ] with two Gradle daemons, a shell and the IDE sync building three projects, one compiler JVM runs (test with process count); warm hello <= 1.0 s, warm genki <= the P-249 number
- [ ] memory bound documented and tested: RSS of the daemon after 50 mixed builds below the stated ceiling
- [ ] daemon killed mid-build, stale socket, toolchain upgrade while running, two users on one machine: tests
- [ ] `check`, `e2eTest`, `-p gradle-plugin check`, `launcherCheck` green; ADR-0032 amended (supersedes the per-daemon worker), docs (`start/commands`, `start/ide`) updated
- [ ] Definition of Done (CLAUDE.md) satisfied
