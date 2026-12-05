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

## Completion note
- Date: 2026-12-05
- Summary: `docs/dialect.md` "Unsupported in 0.1.0" is now "Not supported": each item has its reason, ADR or golden case (`tests/golden/...`). Removed as working: coroutine builders, channels and `Flow` (`launch_async`, `chan_basic`, `chan_select`, `flow`), exporting Kotlin as Go packages (`export_goname`, `export_types`, `export_suspend`), generic Go calls (`go_generics`, `go_generics_slices`, `go_generics_struct`). Kept as limits, checked against the goldens: JVM APIs, reflection beyond `::class.simpleName`, `kotlinx.*` other than `kotlinx.coroutines`, generic members and type-parameter keys, `@Throws` on interface or open members, supertype Go-method clashes, `select` and `defer` / `ptr` forms. "Project requirements": the JDK bullet covers the native `gokt` download (`install.sh`, `GOKT_JAVA_HOME`, `--no-download`). The `gokt init` bullet lists the new scaffold files and the `gokt run` hint (P-90, P-91). The anchor `#unsupported-in-010` was linked nowhere (README and docs grep).
- Deviations: the heading is `Not supported` (the anchor is `#not-supported`).
- Findings: none.
- Verification: every golden name in the section exists under `tests/golden`; ADR links resolve (`docs/adr/0003-generics.md`, `0024-map-keys-data-classes.md`, `0029-coroutines-on-goroutines.md`, `0030-export-to-go.md`); `grep -rn unsupported-in-010` over the repository outside tickets: no match.
