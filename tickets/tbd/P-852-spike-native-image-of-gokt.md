# P-852 · Spike: GraalVM native image of compiler and backend

| Field | Value |
|---|---|
| Stage / WP | S9, after the 0.22.x releases |
| Depends on | - |
| Route | major |
| Spec | docs/research/2026-12-30-kotlin-compiler-go.md, ADR-0032, ADR-0033 |

## Goal
Know with numbers whether gokt can run without a JDK as a native image of the JVM compiler and the gokt backend.

## Scope
- in: start time and memory of JetBrains' own native image of kotlinc 2.5.0 as a first look; then `gokt-jvm` as a native image that builds hello and gokt-realworld with the same Go output; size, build time and memory of the image; cold and repeated compile time against the JVM with AOT cache and with the daemon
- out: shipping it, other platforms than Linux x86_64

## Acceptance criteria
- [ ] numbers for the points above, or the exact point at which it fails
- [ ] licence and cost of Oracle GraalVM against the community edition stated (G1, profile-guided optimisation)
- [ ] recommendation as an ADR draft; ADR-0033 and Q27 corrected where they say that the compiler does not support it
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
All builds in a throwaway container with a memory limit. The owner looked at this earlier and chose to wait; this ticket starts only on the owner's word.
