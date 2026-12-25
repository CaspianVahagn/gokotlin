# P-514 · Kotlin 2.5: move the pinned compiler

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | the text ADR (0061) |
| Route | major |
| Spec | ADR-0001, `docs/research/2026-12-kotlin-compiler-embedding.md`, `docs/spec/00-decisions.md` |

## Goal
The pinned Kotlin goes from 2.4.21 to 2.5.x. Kotlin 2.5.0 is released (Maven Central, seen on 2026-12-25). Compiler internals change with every release, so this is a migration, not a version bump (owner, 2026-12-25: a later task).

## Scope
- in: first a spike with a time limit: does `frontend-bridge` compile, how many goldens change, what do the reused IR lowerings do; report before the migration
- in: `gradle/libs.versions.toml`, the Gradle plugin, the provisioned compiler jars of `gokt`, the IntelliJ stubs, the docs that name 2.4.21
- in: compare names and meaning of our `kotlin.text.unicode` (ADR-0061) with the real one. Our stdlib is our own source: the new compiler neither brings that package nor collides with ours
- in: compile time and memory of the compiler before and after (`leakTest`, the benches of the cost plan)
- out: new language features of 2.5 beyond what must not be silently wrong; each gets a ticket

## Acceptance criteria
- [ ] Spike report with a go or no-go of the owner
- [ ] Full gate green on 2.5.x, no golden output changed without a reason in the note
- [ ] ADR-0001 and the research notes name the changed internals
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
