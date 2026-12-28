# P-805 · Messages that recommend an `-X` flag which gokt does not have

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-514 |
| Route | drone |
| Spec | — |

## Goal
A message of the Kotlin frontend about a feature that is switched off says what a user of gokt can do.

## Scope
- in: collection literals, companion blocks and explicit context arguments name an `-X...` flag, but gokt has no way to pass one
- in: find all such messages of the frontend that can reach a user, not only these three

## Deliverables
- the message in `compiler/frontend-bridge`, diagnostic golden

## Acceptance criteria
- [ ] No message of a gokt build names a flag that gokt does not accept
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Source: the Kotlin 2.5 spike of P-514 (2026-12-28).

## Completion note
