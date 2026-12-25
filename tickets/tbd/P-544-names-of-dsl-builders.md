# P-544 · Names of builder functions: `scene { }` beside `class Scene`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | research |
| Spec | D22; `docs/spec/00-decisions.md` |

## Goal
The standard forms of a DSL do not produce `Scene_2` and a warning.

## Evidence (0.19.0-alpha, gokt-physics; programs and Go output: `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- **PH-012:** `fun scene(block: Scene.() -> Unit)` beside `class Scene` is `Scene_2` in Go with a warning, `fun cannon { }` beside `val cannon` is `Cannon_2`. Way round: `@GoName` or other names

## Scope
- in: a proposal for a fixed name (`BuildScene`, `WithCannon`), its effect on exported Go APIs (stable names, D22) and on overloads; an owner decision before any code

## Acceptance criteria
- [ ] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [ ] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
