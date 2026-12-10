# P-149 · Program directory name: `program` key in `gokt.yaml` (GK-007)

| Field | Value |
|---|---|
| Stage / WP | tooling, genki findings review 2026-12-10 |
| Depends on | — |
| Route | drone |
| Spec | `docs/dialect.md` project layout (S8-02), `cli/src/main/kotlin/gokotlin/cli/ProjectLayout.kt`, `docs/research/2026-12-genki-findings-review.md#gk-007` |

## Goal
A project whose `fun main` is in `package genki.cli` can still produce `gen/cmd/genki`, so a plain `go build ./gen/cmd/genki` yields a binary named `genki`.

## Scope
- in: optional `program: <name>` in `gokt.yaml` (a Go identifier / directory name); default unchanged (last segment of the main package, or the module name); `gokt build/run/test/debug`, export mode's program dir, the Gradle plugin and the native launcher if they compute the path themselves.
- out: several programs per project (GK-002, open question only).

## Deliverables
- `compiler/driver/src/shared/kotlin/gokotlin/driver/ProjectConfig.kt`: key `program`, validation, entry in `KEYS`; `ProjectConfigTest`
- `cli/.../ProjectLayout.kt`: use it for `gen/cmd/<name>`
- e2e or CLI test: `program: genki` with `package genki.cli` builds `gen/cmd/genki`

## Acceptance criteria
- [ ] without the key, every existing layout is byte-identical
- [ ] with `program: genki`, `gen/cmd/genki` is written, `gokt run` uses it, an invalid name is a `gokt.yaml:<line>` error
- [ ] `docs/dialect.md` and the docs site `gokt.yaml` / project-layout page document the key
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Workaround until then: `go build -o genki ./gen/cmd/cli`, or put `fun main` into `package genki`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-10
- Summary: `ProjectConfig.program` (`compiler/driver/src/shared/.../ProjectConfig.kt`): the `program` key in `KEYS`, a validator `checkProgram` (an ASCII Go identifier, error `gokt.yaml:<line>: 'program' needs a Go identifier ...`). `ProjectLayout.load` (`cli/.../ProjectLayout.kt`) uses it for `gen/cmd/<program>` (so `goTarget` and `outDir` follow, `gokt run` included); the default is unchanged. Tests: `ProjectConfigTest` (valid, invalid, the known-keys message), new `cli/src/test/.../ProgramNameTest.kt` (`program: genki` with `package genki.cli` gives `gen/cmd/genki`; without the key `gen/cmd/cli`; an invalid name is a `gokt.yaml:2` error). Docs: `docs/dialect.md` (gokt.yaml block and the project package paragraph), `../gokotlinDocs/.../start/project-layout.md` (yaml block, paragraph), `reference/agents.md` (key list).
- Deviations from ticket/spec (+ ADR link): a library (no `fun main`) ignores the key (there is no program directory to name). Only letters, digits and `_` are accepted (no `-`), matching `goIdent`. No build-level test: the layout test checks the directory the build writes to. The gradle plugin reads the same `ProjectConfig` (shared source), so it needs no change; the native launcher has no key list (it runs the JVM CLI).
- Findings / open questions added to docs/open-questions.md: none.
- Verification: `:compiler:driver:test` (`ProjectConfigTest` 3 of 3) PASS; `:cli:test` (`ProgramNameTest` 3 of 3) PASS; full `goldenTest` 373 passed; `./gradlew launcherCheck` FAILS at its step 1 (`scripts/launcher-sync.sh --check`: `gokt/CommandTable.go` and `gokt/GradleTasks.go` are stale), caused by the uncommitted `MutableLists.kt` change of the parallel scout (the `*result` boxing in the diff), not by this ticket; `gokt/` was not regenerated here.
