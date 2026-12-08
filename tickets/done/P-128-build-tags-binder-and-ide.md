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
- [x] a Go package whose exported API differs per tag binds per `--tags`; the cache keys differ
- [x] `gokt run --tags x` runs with `-tags x`
- [x] the IDE finding is documented in `docs/ide.md`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
P-126 decided that `gen/` does not depend on tags, so these options only affect what the binder sees and the Go commands that gokt starts.

## Completion note
- Date: 2026-12-08
- Summary: `--tags a,b` on `gokt build|run|test|debug|bind`, `GOKT_TAGS` and `build.tags` of `gokt.yaml` (precedence: flag, env, yaml; `--tags ""` is none). `gokt-bind -tags` loads the packages with `-tags=` (`packages.Config.BuildFlags`), the `go list` existence checks of `GoBindings` get it too, the tags are a `tags=` line of the bind cache key and in the build digest (`flags`), and `gokt run` / `gokt test` / `gokt debug` pass `-tags=` to `go run` / `go test` / `go build`. `gokt export` reads the tags from env/yaml. The Gradle plugin needs no option (it runs `gokt`, which reads `gokt.yaml`); `GOKT_TAGS` is part of its `goEnvironment` input. The native launcher forwards options: its command table copy gets `--tags` (`launcher/testdata/command-table.txt`, `launcherSync`). IDE: the Kotlin frontend reports `CONFLICTING_OVERLOADS` on the declarations and `OVERLOAD_RESOLUTION_AMBIGUITY` at the callers of a name that excluding `@file:GoBuild` files both declare; documented with the recommended setup in `docs/ide.md` (the IntelliJ rendering is pending user verification), no plugin feature.
- Deviations from ticket/spec (+ ADR link): ADR-0042 amendment (P-128) replaces point 4 ("no `--tags`"). `gokt bind --sources` (loose golden sources) takes no tags.
- Findings / open questions added to docs/open-questions.md: Q483 row updated.
- Verification: `bind` `TestTagsSelectTheAPI`, `CliTest` (`--tags binds a package per tag ...`), `ProjectConfigTest` (`build.tags`), e2e `build_tags_binder`, `launcherCheck`; `./gradlew build`, `e2eTest`, `check`, `-p gradle-plugin check`.
