# P-252d · The JVM's `init`, `add`, `move-root`, `clean` forward to the native `gokt` (or are removed)

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12), split of P-252 |
| Depends on | — |
| Route | major |
| Spec | docs/adr/0033-native-gokt-launcher.md, amendment "P-252" (accepted 2026-12-12: option A, request format, what moves); docs/research/2026-12-compiler-cost-and-bootstrap.md |

## Goal
The project-editing commands exist once, in the native `gokt` (which already implements them, ADR-0033); `gokt-jvm init/add/move-root/clean` forward to it or are removed, so the JVM no longer reads or writes `gokt.yaml` for them.

## Scope
- in: decide per command (forward vs remove; `gokt-jvm` stays a user command, so forwarding is the default), implement it, move or drop the JVM code and its tests; `launcherCheck` today compares the launcher's `init` with the JVM's: replace that comparison by a fixture check.
- out: the build path (P-252a..c).

## Acceptance criteria
- [ ] `gokt-jvm init/add/move-root/clean` behave as `gokt init/add/move-root/clean` (same files, same messages) or print one line saying to use `gokt`
- [ ] no copy of their logic left in `cli/`; `launcherCheck`, `:cli:test`, `InitTest` green
- [ ] docs updated where `gokt-jvm` usage is shown
- [ ] Definition of Done (CLAUDE.md) satisfied
