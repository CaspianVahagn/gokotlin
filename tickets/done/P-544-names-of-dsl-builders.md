# P-544 · Names of builder functions: `scene { }` beside `class Scene`

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening) |
| Depends on | — |
| Route | scout |
| Spec | D22; `docs/spec/00-decisions.md` |

## Goal
The standard forms of a DSL do not produce `Scene_2` and a warning.

## Evidence (0.19.0-alpha, gokt-physics; programs and Go output: `~/development/gokotlin/gokt-physics/docs/gokotlin-findings.md`)
- **PH-012:** `fun scene(block: Scene.() -> Unit)` beside `class Scene` is `Scene_2` in Go with a warning, `fun cannon { }` beside `val cannon` is `Cannon_2`. Way round: `@GoName` or other names

## Decision (owner, 2026-12-25)
- `fun scene(block: Scene.() -> Unit)` whose Go name clashes with a class of the package is `BuildScene`; `fun cannon(..., block: ...)` beside a property `cannon` of the same class is `WithCannon`. No warning.
- `@GoName` keeps its precedence. **Breaking** for Go code that calls `Scene_2` / `Cannon_2`.

## Scope
- in: an ADR (0065) with the exact rule: only a function whose last parameter is a function type is a builder; every other clash keeps `_2` and its warning; top level against a type is `Build`, member against a property is `With`; unexported names `buildScene` / `withCannon`; extension functions; overloads of a builder; what happens when `BuildScene` is taken as well (then the old `_2` with the warning)
- in: the name does not depend on the order of declarations or files; the same in library headers, overrides and interface members (all of a hierarchy get one name)
- in: D22 in dialect.md, the DSL page of the docs site

## Acceptance criteria
- [x] Goldens for every case of the evidence, output equal to JVM Kotlin where it exists
- [x] The workaround in gokt-physics (marked `// PH-nnn`) can go
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note

2026-12-25. [ADR-0065](../../docs/adr/0065-names-of-builder-functions.md), `codegen/GoNames.kt` `builderNames`. Goldens `builder_function_names` (output of JVM Kotlin); `builder_dsl_names` updated (`Limits_2` is `WithLimits`). The PH-012 workaround of gokt-physics can go (tried on a copy). Breaking for Go callers of `Scene_2` / `Cannon_2`.

Verification: `./gradlew goldenTest` (875 pass, 4 header goldens then updated for `quiet=` and re-run); `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:checkStdlib launcherCheck` pass; `rt` gofmt, go vet, go test pass.
