# P-128 · Build tags for the binder and the IDE (follow-up of P-126)

| Field | Value |
|---|---|
| Stage / WP | post-POC, follow-up of P-126 (ADR-0042) |
| Depends on | P-126 |
| Route | scout |
| Spec | docs/adr/0042-go-build-constraints.md |

## Goal
`gokt build --tags a,b` / `build.tags` in `gokt.yaml` reach the Go package binder (`go list -tags`), and the Kotlin IDE does not flag the repeated names of files with excluding `@file:GoBuild` constraints.

## Scope
- in: the `--tags` option (and `build.tags`) of `build`, `run`, `test`, `bind`: passed to `gokt-bind` / `go list`, part of the bind cache key and of the build digest, passed on to `go run` / `go test`; an IDE approach for the redeclaration of names across constrained files (stub, `@Suppress`, or documented)
- out: per-declaration constraints

## Acceptance criteria
- [ ] a Go package whose exported API differs per tag binds per `--tags`; the cache keys differ
- [ ] `gokt run --tags x` runs with `-tags x`
- [ ] the IDE finding is documented in `docs/ide.md`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
P-126 decided that `gen/` does not depend on tags, so these options only affect what the binder sees and the Go commands that gokt starts.
