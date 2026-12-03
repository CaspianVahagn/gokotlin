# 0032 · Cold-start cost: a warm compiler JVM, or a pre-analysed stdlib

## Status

Accepted (owner 2026-12-03: D first, as a persistent Gradle worker; C not now)

## Date

2026-12-03

## Context

Measured on 2026-12-03 (commands and table in `tickets/done/P-04-incremental-builds.md`): a hello-world `gokt build` is 4.5 s to 5.0 s, `tests/e2e/gin_sqlite` 8.3 s with a warm binding cache and nothing changed. About 80 % of a build is the Kotlin frontend (FIR resolve 39 %, checkers 25 %, Fir2Ir 14 %) over the stdlib (53 files, 5.7 k lines) and the Go binding stubs (gin_sqlite: 31 files, 35 k lines); the backend is 4 %. The golden runner compiles 249 cases serially in one JVM in 1 min 43 s total, every case re-analysing the stdlib, so a **warm** JVM analyses the stdlib in well under 0.4 s: most of the cost is the cold JVM (class loading, JIT), not the stdlib size.

ADR-0001 decided to compile the stdlib from source into the same FIR module (`-Xstdlib-compilation`) and keep a klib for later; Q23 and Q27 record the cost and the process-global environment.

## Options

| | Removes | Kotlin internals | Risk |
|---|---|---|---|
| D. Warm compiler JVM: a persistent Gradle worker, or `gokt serve` | JVM start and JIT warm-up for every build after the first | none new | lifecycle (idle exit, version handshake), memory across builds (Q27: the IntelliJ application environment is created once and never disposed) |
| C. Pre-analysed stdlib (and per-package binding stubs) as a klib-like dependency | the analysis work itself, also on a cold JVM | klib metadata serializer, `FirKLibDeserializedSymbolProvider`, IR linker, builtins from the klib, `-Xklib-ir-inliner`; all inside `frontend-bridge`, but a new IR shape for the backend (stdlib bodies arrive deserialized and pre-inlined) | L; every Kotlin release can change these APIs; `FrontendResult.stdlibFiles` and the stdlib-specific lowerings change |
| Skip checkers for stdlib/stub files | up to about a fifth of a build | per-file checker filtering, no public API for it | M, uncertain; needs the step-1 spike |

## Decision

Decided (owner 2026-12-03): D first, scoped to the Gradle plugin (persistent worker); C only when a cold CLI start still hurts afterwards. Reasoning and the decision table are in P-04 (owner decision 1) and P-49 (owner decisions 1 and 2).

## Consequences (if D)

- `FrontendBridge` stays one-at-a-time (Q27): the worker queues requests.
- No change to generated output; the goldens stay the check.

## Alternatives rejected so far

- File-level incremental compilation: FIR and Fir2Ir are whole-module, inlining crosses files and Go packages are per Kotlin package; the deterministic-output rule (DoD 6) makes partial output unattractive.
- Kotlin's Build Tools API incremental compilation: serves the JVM backend, not a custom FIR-to-Go pipeline.
