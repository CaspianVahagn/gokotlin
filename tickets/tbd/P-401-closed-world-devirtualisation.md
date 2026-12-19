# P-401 · Closed world under `--prod`: single-implementation calls as direct calls (ADR-0057 kind (b), later (c))

| Field | Value |
|---|---|
| Stage / WP | performance; reopened by the owner 2026-12-19, starts after the release being prepared (first ticket of the next alpha) |
| Depends on | P-379 (phase 2: `--prod` shape) |
| Route | major |
| Spec | docs/adr/0057-closed-world-prod-build.md (Decision: what is closed, what prod changes, libraries, gate, risk); docs/research/2026-12-closed-world-prod-build.md |

## Goal
Under `gokt build --prod`, a call on a receiver whose static class has exactly one implementation `K` in the build is a direct call on `K` (goktmark: -1.4 to -2.2 % alone, -6.4 to -10.2 % together with PGO).

## Owner decisions (2026-12-19)
1. **Timing:** after the release being prepared; not part of it.
2. **Libraries never closed in v1:** a type declared in a library compile (`path:` / `module:`, P-198 cache) keeps every interface call and assertion
   (one more "never closed" rule, 6). No extra input to library compiles, no change to the cache path. The closed set comes from the program's
   lowered IR only (plus tests and fixtures in a `--prod` test build). goktmark's gain is entirely in the program.
3. **On by default:** `--prod` devirtualises; `gokt.yaml` `prod: devirtualize: false` turns it off (same digest / up-to-date rules as `prod.pgo`).
4. **Gate:** a separate Gradle task `goldenProdTest` builds every golden case with `--prod` and compares its run output with the dev run; part of
   `check` and the batch gate, not of `goldenTest`. Agents run it for their own cases only. goktmark parity in both modes in the batch gate.

## Scope
- in: closed set from the lowered IR of the program (decision 2); the "never closed" list of ADR-0057 plus rule 6 (library types); `prod: devirtualize`; import-graph check; helper for an unexported `K`; nil-receiver semantics equal to the interface call (Q991); Q990 (exported marker methods); `goldenProdTest` (decision 4); goktmark parity in both modes. Kind (c) decided tests as a follow-up.
- out: kind (a) (no site in the sample projects); closed library hierarchies (later ticket if a CPU-bound library needs it); kind (c) (follow-up).

## Acceptance criteria
- [ ] per ADR-0057 "Gate"
- [ ] Definition of Done (CLAUDE.md) satisfied
