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
- [x] Fresh-clone walk-through of README getting-started works (hello via `gokt run`)
- [x] `docs/dialect.md` has a section for every ticket marked done in tickets/README.md that has user-visible behaviour
- [x] Every Q in open-questions.md has a disposition; each post-POC item has a P-xx ticket file
- [x] All green: `./gradlew goldenTest`, `./gradlew e2eTest`, `cd bind && go test ./...`, `cd rt && go test ./...`, debug tests pass or SKIP with message
- [x] Tag command documented, tag not created (`git tag -l v0.1.0-poc` empty)
- [x] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Use the library-documentation conventions: terse, Mermaid for flows, runnable examples.
- Candidate P-xx: S6 export, S7 concurrency, full gokt CLI, gokt.yaml, incremental builds, CI (Q2), Sequences (Q6), `@GoImplements`, `goErrors {}`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: `README.md` (new: prerequisites, build, hello via `gokt run`, calling a Go library, tests, doc index, Release section with the `v0.1.0-poc` tag steps; no `docs/release.md`, that name is reserved for S8-10). `docs/dialect.md`: coverage checked ticket by ticket (all done tickets with user-visible behaviour already had a section); added "Tooling and test conventions" (S0-06/07, S5-10, S8-03) and more entries under "Unsupported in 0.1.0". `docs/open-questions.md`: new Disposition column on all 176 rows (36 resolved by the row itself, 22 drop, the rest grouped into post-POC P-01..P-13 or the existing S8-04/05/06/08/09). `tickets/tbd/P-01..P-13` (header table + Goal) and a "Post-POC" section in `tickets/README.md`.
- Fresh-clone walk-through: `git clone` to /tmp/r01-clone, `mise install`, `./gradlew build :cli:installDist` (143 golden cases pass), then a new project outside the repo with `go.mod` replace to the clone's `rt/` and `gokt run` printed `hello, go` / `hello, kotlin`; `tests/cli/hello` and `tests/e2e/io_writer` also ran. Finding fixed in the README: `gokt` needs `java` on PATH or `JAVA_HOME` (not set by mise outside the repo). The clone predates the uncommitted README, which was followed from the working tree.
- Dependency note: S8-04 (IDE goldens) and S8-08 (`gokt debug`) are still open only for the user's GUI check; R-01 treats "all above" as satisfied for them.
- Tag: not created (`git tag -l v0.1.0-poc` is empty).
- Deviations from ticket/spec (+ ADR link): none (route was scout instead of drone for the triage judgement).
- Findings / open questions added to docs/open-questions.md: none (Disposition column added to Q1..Q176).
- Verification: `mise exec -- ./gradlew check :stdlib:checkStdlib :cli:test e2eTest` pass (143 golden/debug passed, 0 skipped; e2e 4 passed); `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)` pass; `(cd bind && go vet ./... && go test ./...)` pass.
