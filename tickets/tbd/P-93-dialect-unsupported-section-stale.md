# P-93 · `docs/dialect.md` "Unsupported in 0.1.0" lists features that work now

| Field | Value |
|---|---|
| Stage / WP | post-POC (docs) |
| Depends on | — |
| Route | drone |
| Spec | docs/dialect.md#unsupported-in-010 |

## Goal
The dialect reference states the current limits.

## Scope
- in: the section still lists coroutine builders, channels and `Flow` (done: P-28 to P-35), exporting Kotlin as Go packages (done: P-37 to P-44, P-82) and generic Go functions (P-11 and later interop tickets) as unsupported, and calls the release "the 0.1.0 POC". Rewrite as "Not supported" for the current release, each item with its reason or ticket; check the "Project requirements" section (the native `gokt` fetches the JDK, `install.sh`).
- out: the README (rewritten 2026-12-05).

## Acceptance criteria
- [ ] every item in the section is verified against a golden case or ticket; nothing that works is listed
- [ ] links from README.md and docs still resolve
