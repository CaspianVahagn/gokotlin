# P-682 · `gokt bind --out <dir>`

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling), 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/adr/0067-ide-model-without-gradle.md (accepted), P-465, docs/ide.md |

## Goal
The stubs, `gokotlin-ext`, `dependencies.txt` and the stdlib sources of a project are written to a directory outside it, and nothing into the project.

## Scope
- in: the flag in the launcher (`gokt`) and in `gokt-jvm`, help text, `docs/dialect.md` or the CLI page; `source:` of the project stays the real path in what it writes, no link needed
- out: anything in the plugin

## Acceptance criteria
- [ ] Test: `gokt bind --out <dir>` leaves the project byte-identical (`go.sum` included; when `go.sum` lacks a line that the binding needs, a message says so)
- [ ] Without the flag nothing changes; an unchanged second run is as fast as today
- [ ] Definition of Done (CLAUDE.md) satisfied
