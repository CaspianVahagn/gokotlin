# P-49 · Cold-start cost: warm JVM or pre-analysed stdlib (split from P-04)

| Field | Value |
|---|---|
| Stage / WP | S8 (plan S8.2) |
| Depends on | P-04 (measurement script, no-op skip); **owner decision 1** of P-04 |
| Route | research → scout; design in ADR-0032 (Proposed) |
| Spec | ADR-0032, ADR-0001, docs/research/2026-12-kotlin-compiler-embedding.md ("(a) klib" row), Q23 Q27 |

## Goal
A first build of a hello-world project costs well under 2 s instead of 4.5 s (CLI) and a Gradle edit-build loop does not pay a cold JVM per task.

## Scope
- step 1 (research, throwaway, first deliverable): measure warm in-process analysis in `compiler/driver` (a main that compiles the hello case 20 times in one JVM, per-iteration wall time and the stdlib's share), and the cost of the FIR checker pass on stdlib/stub files against user files; record numbers in ADR-0032
- in, route D (a warm JVM): `gokt serve` (unix-socket daemon, idle timeout, version handshake: a daemon of another compiler version exits and is replaced), `gokt build` talks to it if present and falls back to in-process; the Gradle plugin starts and reuses it (`javaexec` becomes a client call); Q27: requests are queued, the `FrontendBridge` stays one-at-a-time, the environment is created once; memory ceiling and a restart after N builds
- in, route C (pre-analysed stdlib): a klib-like artifact of the stdlib built at gokotlin build time and a user session that takes it as a dependency; per binding package klibs keyed like the binding cache (see ADR-0032)
- out: file-level incremental recompilation (P-04 option F)

## Acceptance criteria
- [ ] ADR-0032 accepted (owner decision 1 of P-04 made)
- [ ] hello build (cold CLI) and gin_sqlite build with a running daemon / klib are faster by the factor the ADR predicts; numbers in the completion note, same commands as P-04
- [ ] goldens byte-identical to today (DoD 6; the stdlib inlining output must not change)
- [ ] a stale daemon never serves a build for another compiler version or another project's `GOKT_BIND`
- [ ] Q23 and Q27 dispositioned; Definition of Done (CLAUDE.md) satisfied

## Open decisions (owner)

**Owner decisions 2026-12-03:** #1 = D (warm compiler JVM) first, C (pre-analysed stdlib) not now. #2 = (c) a persistent worker inside the Gradle plugin first; revisit (a) a per-user daemon together with P-51.
| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Route | D (daemon / persistent worker), C (klib), both | see P-04 decision 1: D first |
| 2 | Daemon scope | (a) per user (one socket in `$XDG_RUNTIME_DIR`); (b) per project; (c) only inside Gradle (persistent worker, no CLI daemon) | (c) first: the Gradle plugin owns the lifecycle (Gradle already manages daemons and their JDK, Q225), no socket protocol to secure; the CLI stays one-shot. (a) if `gokt run` from the shell must be fast |
