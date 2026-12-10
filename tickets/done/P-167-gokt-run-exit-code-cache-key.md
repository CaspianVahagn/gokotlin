# P-167 · `gokt run` exits with the program's code; compiler version in the build cache key (GK-032)

| Field | Value |
|---|---|
| Stage / WP | CLI tooling, genki findings 2026-12-10 |
| Depends on | — |
| Route | drone |
| Spec | `/home/caspian/development/gokotlin/genki/docs/gokotlin-findings.md` "GK-032" and "Migration notes" |

## Goal
`gokt run -- args` exits with the child's status (as `go run` does), without printing `exit status N`; 1/2 stay for gokt's own failures before the program starts. And a new compiler version invalidates the `gen/` build cache (today `gen/ is up to date` after a version bump until `--no-cache`).

## Scope
- in: JVM CLI (`cli/`) and the native launcher (`launcher/`, then `./gradlew launcherSync`) behave the same; Gradle plugin run task if it has one.
- in: cache key includes the compiler / gokotlin version.

## Acceptance criteria
- [ ] CLI test: a program calling `exitProcess(3)` -> `gokt run` exit code 3, no `exit status 3` line
- [ ] cache test: changed compiler version -> rebuild
- [ ] `./gradlew build launcherCheck` green; docs (`start/` CLI page) mention the exit code; Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `cli/.../Main.kt` `run`: `go build -o build/gokt/run/<main>` with the project's tags, then the binary is started with inherited stdio and its exit code returned (no `exit status N` line); 1 = build failed, 127 = `go` / binary cannot be started. The native launcher delegates `run` to the JVM CLI, so only `scripts/check-launcher.sh` changed (expects rc 3, no `exit status`). Cache key: already contained the toolchain fingerprint (gokt version + jars); a `toolchain` seam on `build` and a CliTest pin that a new version rebuilds. Docs: `docs/dialect.md`, docs site `start/commands.md`, `reference/agents.md`.
- Deviations from ticket/spec (+ ADR link): no new cache-key part (it was there); genki's "up to date after a version bump" could not be reproduced from the code, genki should re-check with a real bump. Test program uses `go.os.exit(3)` (no `exitProcess` in gokotlin).
- Findings / open questions added to docs/open-questions.md: none
- Verification (2026-12-10, stable tree): `goldenTest` 387/388 before the last `.err` was written, then the case PASS; `:cli:test` (CliTest 36/36, InitTest 5/5) PASS; `launcherSync` + `launcherCheck` PASS; `e2eTest` 23/23 PASS; `./gradlew build` PASS.
