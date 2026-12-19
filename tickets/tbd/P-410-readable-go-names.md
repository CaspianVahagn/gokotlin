# P-410 · Readable Go names: field `_`, false renames, receiver vs parameter, zero values, all-caps (Q599, Q607, Q705, Q710, Q867)

| Field | Value |
|---|---|
| Stage / WP | pre-beta (open-questions decisions, owner 2026-12-19) |
| Depends on | — |
| Route | major |
| Spec | plan §3.2 (naming), D22; docs/dialect.md (Go names); CLAUDE.md DoD 3 |

## Goal
The generated Go keeps Kotlin names where Go allows them, so the Go shape settles once before beta (owner: one ticket before beta; output-only, no exported name changes).

## Scope
- in: Q599: the field behind a property with accessors drops the `_` when no method or field of the struct (and its embedded structs) has that Go name. Q607: a composite-literal key (`tasks:`) is not a use of a package name, so `tasks` is not renamed. Q705: the receiver avoids the parameter names of its class's methods (initials first, as P-284 does for `testing.T`), so parameters keep their Kotlin names. Q710: `zeroValue<T>()` with a known `T` is the Go literal (`""`, `0`, `false`, `int64(0)`, typed `nil`); empty arrays / maps allowed where a value can be made. Q867: an unexported all-caps word of 2+ letters (`URL`) is lower case (`url`), with a clash check.
- out: exported names (unchanged by every rule here); the marker-method collision Q861 (closed as accepted).

## Solution (decided with the owner 2026-12-19)
One naming pass in the existing `GoNameRules` / IrToGo renaming, each rule with its own golden; update the goldens in one go and check each diff is a rename only (python check as in P-403: every changed line differs only by the renamed identifiers).

## Acceptance criteria
- [ ] one golden per rule (`readable_field_no_underscore`, `readable_literal_key_not_package`, `readable_receiver_avoids_params`, `readable_zero_value_literal`, `readable_all_caps_unexported`)
- [ ] all other golden updates are rename-only (scripted check in the completion note)
- [ ] goktmark parity 0 differences; `gokt/` regenerated (launcherSync) and `launcherCheck` green
- [ ] Q599, Q607, Q705, Q710, Q867 closed
- [ ] Definition of Done (CLAUDE.md) satisfied
