# P-251 · No JVM for a build with nothing to do: the build digest in the native `gokt`

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12) |
| Depends on | — |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md section 3; ADR-0033 (native launcher); `cli/.../BuildDigest.kt`, `build/gokt/last-build` |

## Goal
`gokt build` / `run` / `test` with no changed input decide that in the native `gokt` and start no JVM (0.20 s and 81 MB today -> milliseconds).

## Scope
- in: the digest computation (sources, resources, `gokt.yaml`, dependencies, toolchain version, flags that are part of it, binding inputs) implemented in `launcher/` with the same definition as `BuildDigest`; the native `gokt` checks `build/gokt/last-build` before delegating; one definition of what is in the digest, written down, and a cross-check test that the JVM and the native side compute the same digest for the e2e apps, a multi-project workspace and a project with a path dependency.
- in: the Gradle plugin keeps Gradle's own up-to-date checks; nothing changes there.
- out: moving the rest of the build orchestration (P-252, P-253).

## Acceptance criteria
- [ ] a no-op `gokt build` starts no `java` process (test: `PATH` / `JAVA_HOME` pointing at a fake java that fails) and takes < 50 ms on hello and genki
- [ ] every input that changes the JVM digest also changes the native one (table-driven cross-check test; a changed source, resource, `gokt.yaml` key, dependency source, toolchain version, `--tags`, `--debug` each force a build)
- [ ] `launcherCheck` green; ADR-0033 amended (the launcher owns the no-op decision)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Once P-252 lands, the digest moves with the rest of the project resolution and the JVM no longer computes it (one implementation). Until then both exist, held together by the cross-check test.
