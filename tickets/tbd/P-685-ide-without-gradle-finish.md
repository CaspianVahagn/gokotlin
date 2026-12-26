# P-685 · IntelliJ plugin without Gradle: icons, documentation, owner check

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | P-684 |
| Route | scout |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
Run / Debug icons are off in a project without run support, the feature is documented and measured.

## Scope
- in: gutter icons, `docs/ide.md` section "A gokotlin project without Gradle", text for the docs site and the genki guide, time and memory of the first run and of an unchanged reopen, the list of checks for the owner (ADR-0067, "Only checkable in the IDE")
- out: other editors

## Acceptance criteria
- [ ] No Run / Debug icon in `.genki/`; the icons of a Gradle project are as before (test)
- [ ] Owner: checked in the IDE with `.genki/` of this repository
- [ ] P-465 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
