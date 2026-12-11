# P-220 · IDE probe: `Modifier 'external' is not applicable to 'class'` in the `gokotlin.concurrent` ext stub

| Field | Value |
|---|---|
| Stage / WP | found while writing genki's 0.6.0-alpha notes (after the batch freeze) |
| Depends on | P-189 |
| Route | major |
| Spec | docs/ide.md, docs/adr/0038-stdlib-ext-sources.md |

## Goal
A project that uses `gokotlin.concurrent` analyses with zero errors in the IDE / `-PideProbe`.

## Scope
- in: `./gradlew -PideProbe --continue :compileKotlin` on any project whose sources use `gokotlin.concurrent` reports `build/gokt/bindings/gokotlin-ext/concurrent/Concurrent.kt:120:1 Modifier 'external' is not applicable to 'class'.` (`external class Group`, source `stdlib/ext/concurrent/Concurrent.kt`). Same text in 0.5.0 (pre-existing). Make the IDE-facing stub valid JVM Kotlin (e.g. emit it without `external` for the IDE root, or another declaration form), without changing what `gokt build` compiles.
- in: extend the P-189 TestKit fixture to use `gokotlin.concurrent`, so its "zero `e:` lines" check covers ext stubs.
- out: other ext packages unless they show the same error (check all of `stdlib/ext`).

## Acceptance criteria
- [ ] `-PideProbe` on genki (copy) and on the extended fixture: zero `e:` lines.
- [ ] `gokt build` output unchanged for a `gokotlin.concurrent` golden/e2e case.
- [ ] Definition of Done (CLAUDE.md).
