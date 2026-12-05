# P-92 · 458 Kotlin compiler warnings in the JVM build

| Field | Value |
|---|---|
| Stage / WP | post-POC (developer experience) |
| Depends on | — |
| Route | drone |
| Spec | CLAUDE.md (conventions), ADR-0001 |

## Goal
`./gradlew build` and the JitPack build log show no compiler warnings, so a new one is noticed.

## Scope
- in: the v0.2.0-alpha.4 JitPack log has 458 `w:` lines: 417 "This declaration needs opt-in ... UnsafeDuringIrConstructionAPI" (module-wide `optIn` in `compiler/backend` and `frontend-bridge`, via `compilerOptions.optIn`), 15 "Cast is redundant", 4 redundant elvis, 6+ unnecessary `!!`, "Condition is always 'false'" (`goast/Qualifiers.kt:19`), unnecessary safe call (`frontend-bridge/Session.kt:131`). Fix them; then consider `allWarningsAsErrors` for the compiler modules.
- out: warnings of generated Go (`go vet` is already clean).

## Acceptance criteria
- [ ] `./gradlew build --rerun-tasks` prints no `w:` lines for the compiler, cli and gradle-plugin modules
- [ ] `./gradlew check` green
