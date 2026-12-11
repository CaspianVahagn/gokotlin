# P-229 · About 7 s of every cold build in sequential `go list` name-resolution probes (found in the P-198 spike)

| Field | Value |
|---|---|
| Stage / WP | tooling performance, found in the P-198 spike (docs/research/2026-12-p198-header-spike.md, "Noticed") |
| Depends on | P-183 |
| Route | major |
| Spec | `compiler/driver/.../GoBindings.kt` (`requiredModule`, `modules`), ADR-0045 P-183 and P-198 amendments, ADR-0032 (warm compiler) |

## Goal
A cold `gokt build` of genki's `app/` resolves its `import go.*` names to Go packages without running `go` once per candidate name.

## Scope
- in: a `go` wrapper on PATH logged 107 sequential `go` invocations during one cold `app/` build, 7.0 s in total: about 50 `go list <candidate>` probes (5.4 s) from `GoBindings.requiredModule` trying function and type names as packages, and 40 `go list -e <module>/...` for only 5 modules (1.2 s, one per name instead of one per module). Batch the probes (one `go list` with all candidates, or resolve candidates against one `go list -e <module>/...` per module), cache the per-module listing for the build, and cache results across builds where the key is sound (module path + version, as the P-183 binding cache).
- out: the binding itself (P-183 cache).

## Acceptance criteria
- [ ] a cold build of genki's `app/` (copy) runs `go list` at most once per module plus one batched call (count with a PATH wrapper), and the name-resolution time drops accordingly (before/after numbers in the completion note)
- [ ] the resolved packages are the same as before for every golden / e2e / interop case (no `.go` change)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Deterministic order of candidates; a candidate that is a function or type name must not become a package by accident when a package of that name exists later in the module (check the current precedence and keep it).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
