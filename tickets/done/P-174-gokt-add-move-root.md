# P-174 · `gokt add --move-root`: turn a single project into a workspace

| Field | Value |
|---|---|
| Stage / WP | tooling (CLI, native launcher), deferred from P-170 (Q515) |
| Depends on | P-170 |
| Route | major |
| Spec | `docs/dialect.md` `gokt add`; P-170 |

## Goal
`gokt add app|lib <name> --move-root <dir>` moves the root project into `<dir>/` so the root becomes a workspace (P-169 layout) before the new project is added.

## Scope
- in: moving `src/`, `go.mod`, `go.sum`, `gokt.yaml`, `.run/` (task paths `:<dir>:goktRun`), relative `replace` targets of `go.mod` and `path:` entries of `gokt.yaml` (one `../` more), the root `build.gradle.kts` split into a root (`apply false`) and the project's; `go.work`; refusal with nothing changed when a file cannot be rewritten safely (as P-170).
- out: IDE state (`.idea/`), VCS history (the user runs `git mv` or accepts the move).

## Deliverables
- `cli/src/main/kotlin/gokotlin/cli/Add.kt`, `launcher/src/main/kotlin/Add.kt` – the move
- tests (CLI, launcher, TestKit)

## Acceptance criteria
- [ ] `gokt init app0` + `gokt add app app1 --move-root app0`: `./gradlew :app0:goktRun :app1:goktRun goktTest` and `gokt run` in both work; the root has no `go.mod`
- [ ] JVM CLI and native launcher write the same files (launcherCheck); Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-11
- Summary: `gokt add app|lib <name> --move-root <dir>` in the JVM CLI (`cli/.../MoveRoot.kt`, `Add.kt`) and the native launcher (`launcher/src/main/kotlin/MoveRoot.kt`, `Add.kt`, a line-by-line port). `MoveRoot.plan` computes everything before a write: moves `go.mod`, `go.sum`, `gokt.yaml`, `api.txt`, the top directories of `source:` / `test:`, `src/`, `gen/`, `build/` into `<dir>/` (file system rename; `git add -A` records renames); splits the root `build.gradle.kts` (root: the plugin with `apply false`, literal version or catalog alias; `<dir>/build.gradle.kts`: the old script applying the plugin without a version, relative `file("...")` paths rewritten); rewrites relative `replace` targets of the moved `go.mod` and `path:` of the moved `gokt.yaml`, and the `path:` / `replace` of every other Go module below the root that pointed at the root (found by walking the tree, so nested projects placed with `projectDir` are covered); `.run/` gokt tasks become `:<dir>:goktRun` (`goktRun.run.xml` -> `<dir>-goktRun.run.xml`, name `<dir> goktRun`); anchored `.gitignore` patterns of moved entries get a `/<dir>/` copy; `gradle.properties` gets `gokt.modulePrefix=<old module>`; `go.work` `use .` -> `use ./<dir>`; `settings.gradle.kts` includes `<dir>`. `--uses <dir>` names the moved root. Refusals write nothing: no `go.mod` in the root, `<dir>` exists, an unsplittable build script, `source: .`, Go code of the root module outside the moved entries, broken markers (exit 1); a bad `<dir>` or `<dir>` = the new name (exit 2).
- Deviations from ticket/spec (+ ADR link): the WIP's command synopsis `app|lib <name> [--move-root <dir>]` was reverted to the old one (it widened the whole usage table); the flag is listed under the options of `gokt add --help`. The launcher builds its refusal `Pair` with explicit type arguments because of a runtime bug found here (P-190).
- Findings / open questions added to docs/open-questions.md: Q515 resolved; Q534 (other path forms of the build script), Q535 (the move is not transactional on an I/O error). New tickets: P-190 (`Pair(null, "x")` as `Pair<T?, String?>` panics in `rt.WidenPair`).
- Verification: `./gradlew :cli:test --tests '*MoveRootTest*' --tests '*AddTest*' --tests '*BuildFilesTest*' --tests '*InitTest*' --tests '*LauncherTableTest*'` green (MoveRootTest: the acceptance flow `gokt init app0` + `gokt add app app1 --move-root app0`, then `gokt build` up to date, `gokt run` in `app0/` and `app1/`, `gokt test`; path rewrites incl. a nested project; refusals byte-for-byte unchanged; text rewrite table); launcher `MoveRootTest` green; `./gradlew -p gradle-plugin test --tests '*P-174*'` green (`./gradlew :app0:goktRun :app1:goktRun goktTest`, `goktRun` by name, no `go.mod` in the root); launcherCheck step 3 compares the JVM CLI and the native launcher on refusals and a move with a nested project and a relative `replace` (identical; run with the unrelated `bind` golden test skipped).
