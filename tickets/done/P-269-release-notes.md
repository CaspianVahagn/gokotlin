# P-269 · Release notes per release: a "fixed / new / changed" list (GK-106)

| Field | Value |
|---|---|
| Stage / WP | release process (genki finding 2026-12-13) |
| Depends on | — |
| Route | drone |
| Spec | docs/release.md; `scripts/` (GitHub release); genki `docs/gokotlin-findings.md` GK-106 |

## Goal
Every release has notes a consumer can read instead of re-probing every open finding: fixed, new, changed (breaking first), with ticket IDs and the genki finding IDs they close.

## Scope
- in: `CHANGELOG.md` at the repo root exists since 2026-12-13 with the **Won't fix** list (owner rule: every won't-fix decision goes there; keep that section and its rule); add the release sections (newest first), generated or written from the tickets moved to `tickets/done/` since the last tag (their titles, GK-/Q- references); docs/release.md step that writes it and passes the section as the GitHub release body (the release script); backfill 0.7.0-alpha (and 0.6.x if cheap) from git history and `tickets/done/`; a docs-site page or link.
- out: automating ticket-to-note wording beyond a draft the release manager edits.

## Acceptance criteria
- [ ] `CHANGELOG.md` with the 0.7.0-alpha section (fixed / new / changed, ticket and GK IDs)
- [ ] docs/release.md and the release script use it as the release body (dry run shows it; publishing stays manual / owner-triggered)
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note

- **Date:** 2026-12-13
- **Summary:**
  - `CHANGELOG.md`: `## Unreleased` (P-257, P-258, P-263, P-264, P-266), then `## v0.7.0-alpha (2026-12-12)`, `## v0.6.2-alpha`, `## v0.6.1-alpha`, `## v0.6.0-alpha`, each with `### Changed (breaking first)`, `### New`, `### Fixed`, one line per ticket (ID first, GK-/Q- IDs when the title names them). Sources: `git log --name-status <prev>..<tag> -- tickets/done/` and the title line of each file. The intro and the `## Won't fix` section and its rule are unchanged.
  - `scripts/github-release.sh`: the release body is the `CHANGELOG.md` section of the tag (from `## vX.Y.Z` to the next `## `), passed with `gh release create --notes-file` instead of `--generate-notes`. A missing or empty section fails with a message. New mode `--print-notes` prints the section only.
  - `scripts/github-release-docker.sh`: the container also gets `CHANGELOG.md` read-only, since its upload mode reads the notes there.
  - `docs/release.md`: step 3a (write the release section before any tag; the section is the GitHub release body); step 7 names the notes source.
- **Deviations:** the step is numbered `3a`, not between Go tags and the release tag, so the existing step numbers (`7` and others, referenced by scripts) stay. The 0.6.0 section is written as asked (tickets `v0.5.0-alpha..v0.6.0-alpha`), older releases not written. The `Changed` section of each release also lists non-breaking changes after the breaking ones (generated-code and performance changes). No ADR.
- **Findings:** none new. The notes are drafts from ticket titles; the release manager edits them.
- **Docs:** none under `../gokotlinDocs` (release process is repository docs only). `docs/dialect.md` unchanged (no user-visible language change).
- **Verification:**
  - `bash -n scripts/github-release.sh` -> pass
  - `scripts/github-release.sh v0.7.0-alpha --print-notes` -> pass (prints the section, exit 0)
  - `scripts/github-release.sh v0.9.9-alpha --print-notes` -> refused with the message, exit 2
  - `CHANGELOG.md` `## Won't fix` section and the rule lines 1-4 identical to the previous file -> pass
  - markdown parser not available offline; the file uses headings, bullets and the unchanged table only -> checked by eye
  - `--dry-run` (Gradle build) not run: it needs the full distribution build; the print mode is the check asked for
