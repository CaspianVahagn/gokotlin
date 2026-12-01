# R-01 · 0.1.0 POC: docs, findings triage, tag

| Field | Value |
|---|---|
| Stage / WP | Release (plan §6) |
| Depends on | all above |
| Route | drone |
| Spec | docs/spec/00-decisions.md; docs/spec/07-test-harness-and-cli.md#constraints |

## Goal
Finalize documentation, triage open questions into post-POC tickets, and prepare the `v0.1.0-poc` tag.

## Scope
- in: `README.md` getting-started: prerequisites (JDK, Go version), build, `gokt run` hello, calling a Go library, test commands
- in: `docs/dialect.md` complete for all POC features (core language, types, exceptions, Go interop, intrinsics, tags), each with a short example and the Go it produces
- in: triage `docs/open-questions.md`: add a `Disposition` note per Q (resolved, post-POC ticket, drop); create titles-only tickets `tickets/tbd/P-xx-<slug>.md` (header table + Goal only, new IDs from P-01) for each post-POC item
- in: tag instructions in README release section: `git tag -a v0.1.0-poc -m "gokotlin 0.1.0 POC"` after all green; do NOT tag in this ticket
- in: final full verification run
- out: S6, S7, full CLI, gokt.yaml, incremental builds (these become P-xx titles)

## Deliverables
- `README.md` (new/updated), `docs/dialect.md` (updated)
- `docs/open-questions.md` (disposition column/notes)
- `tickets/tbd/P-*.md` (new, titles only)
- `docs/release.md` or README section with tagging steps

## Acceptance criteria
- [ ] Fresh-clone walk-through of README getting-started works (hello via `gokt run`)
- [ ] `docs/dialect.md` has a section for every ticket marked done in tickets/README.md that has user-visible behaviour
- [ ] Every Q in open-questions.md has a disposition; each post-POC item has a P-xx ticket file
- [ ] All green: `./gradlew goldenTest`, `./gradlew e2eTest`, `cd bind && go test ./...`, `cd rt && go test ./...`, debug tests pass or SKIP with message
- [ ] Tag command documented, tag not created (`git tag -l v0.1.0-poc` empty)
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Use the library-documentation conventions: terse, Mermaid for flows, runnable examples.
- Candidate P-xx: S6 export, S7 concurrency, full gokt CLI, gokt.yaml, incremental builds, CI (Q2), Sequences (Q6), `@GoImplements`, `goErrors {}`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
