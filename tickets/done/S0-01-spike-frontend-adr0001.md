# S0-01 · Spike: frontend configuration + custom stdlib, ADR-0001

| Field | Value |
|---|---|
| Stage / WP | S0.1 + S0.2 decision (plan) |
| Depends on | S0-00 |
| Route | research |
| Spec | docs/spec/01-pipeline.md#flow, docs/research/2026-12-kotlin-compiler-embedding.md |

## Goal
Decide how gokotlin drives K2 (klib vs in-process) with a stdlib that contains no JVM/JS code, proven by a throwaway prototype.

## Scope
- in: prototype under `spikes/s0-01/` (deleted or kept as reference, state which), ADR, list of minimum builtins
- out: production-quality bridge (S0-02), real stdlib content (S0-03)

## Deliverables
- `docs/adr/0001-frontend-configuration.md` (new): options (a) klib then deserialize, (b) direct in-process FIR→IR; decision; consequences for S0-02, S0-03, S2-01 (inliner needs function bodies of stdlib inline funs!)
- `docs/research/s0-01-builtins.md` (new): exact minimal set of `kotlin.*` declarations the frontend + fir2ir require (start from research doc list)
- prototype: `fun main() { println("hi") }` → IR dump text, using a 10-file stub stdlib

## Acceptance criteria
- [ ] prototype prints IR for hello with **no** JVM/JS stdlib on the classpath (`-no-stdlib`-equivalent proven, e.g. by grepping the dumped IR and classpath)
- [ ] ADR states: platform/session type used (JS-like, Wasm-like, or common), compiler flags (`-Xstdlib-compilation`, `-Xallow-kotlin-package`, …), how inline-function bodies from the stdlib reach the inliner across modules
- [ ] ADR names the internal APIs used (class + package) so S9.2 upgrades know where to look
- [ ] Definition of Done (CLAUDE.md) satisfied (golden part n/a)

## Notes
- start with Wasm pipeline phases (`compiler/cli/cli-js/.../pipeline/web/`); Wasm stdlib has no JS dependency
- risk: platform checkers (JS/Wasm) may reject Go-specific constructs later; note how to disable or replace them
- check whether `Int` folding is platform-configurable here (feeds S0-09)
- record time-box overrun as a finding rather than gold-plating; target ≤ 2 days

<!-- On completion: append below, then `git mv` this file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-01
- Summary: Prototype `spikes/s0-01` runs K2 in-process with the Wasm-style session factory, an empty library list and a 16-file stub `kotlin.*` stdlib compiled as sources in the same module as the user code (`-Xstdlib-compilation` / `-Xallow-kotlin-package` as analysis flags), converts FIR to IR via `convertToIrAndActualize` and prints the IR of `fun main() { println("hi") }`. The IR references no external package fragment, so no JVM/JS stdlib symbol is involved. A second run proves a stdlib `inline fun` body reaches `FunctionInlining` without klibs. ADR-0001 chooses option (b), lists the internal APIs, and records where Int constant folding happens (FIR, 32-bit, `const` initializers only). Builtin list in `docs/research/s0-01-builtins.md`.
- Deviations from ticket/spec (+ ADR link): stub stdlib has 16 files, not 10 (many are a few lines; `stdlib-min/` is the greedy-minimised copy). Option (a) klib was not prototyped (time-box), only assessed in the ADR. `docs/spec/01-pipeline.md` flow still draws the stdlib as "klib/IR"; ADR-0001 says to update it with S0-02 (not edited here). Spike module is included in `settings.gradle.kts` and compiled by `./gradlew build`; README says delete after S0-02.
- Findings / open questions added to docs/open-questions.md: Q20 (`DefaultBuiltIns.Instance` host classpath), Q21 (frontend const folding 32-bit, S0-09), Q22 (platform checkers skipped), Q23 (stdlib re-analysis cost), Q24 (error suppression for bodyless stubs, Enum ctor defaults), Q25 (internal inliner classes, own symbols).
- Verification: `mise exec -- ./gradlew :spikes:s0-01:run` (exit 0, IR dump ends with `FUN name:main ... CALL println ... CONST String "hi"`, `session libraries: []`, external package fragments list empty); `:spikes:s0-01:runMin`, `runInline`, `runFold`, `runExternalNoPlatformCheckers` as documented in `spikes/s0-01/README.md`; `mise exec -- ./gradlew build` -> BUILD SUCCESSFUL.
