# P-747 · Messages of `gokt` that mislead: `gokt.yaml`, `path:` of a library, `api-check`

| Field | Value |
|---|---|
| Stage / WP | S4, 0.21.0-alpha |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md |

## Goal
The tool says what is wrong and names a way that works.

## Evidence
Found by the docs check of 2026-12-27.

1. `gokt doctor` prints `ok gokt.yaml present` and exits 0 for a `gokt.yaml` with an unknown key (`bogus: 1`), with which `gokt build` fails.
2. A library that imports a package of another library without listing it: the message recommends `add "path: ../core" to the dependencies of ../lib/gokt.yaml`, which the compiler then refuses (`'path: ../core' is not allowed in a dependency`). A library can only use `module:`.
3. The help of `gokt api-check` says it fails when the surface differs; additions fail only with `--strict`.

## Scope
- in: the three messages
- out: new features of dependencies

## Acceptance criteria
- [ ] A test per message; the way out named in 2 works in a small project
- [ ] Definition of Done (CLAUDE.md) satisfied
