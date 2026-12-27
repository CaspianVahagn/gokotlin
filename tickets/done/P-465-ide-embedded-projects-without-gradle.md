# P-465 · IntelliJ plugin: analyse a gokotlin project that has no Gradle build, with nothing written into it

| Field | Value |
|---|---|
| Stage / WP | S8 (tooling) |
| Depends on | P-464 (one queue, memory limit), P-435, P-223 |
| Route | research first (the spike below, ends in an ADR), then scout |
| Spec | docs/ide.md; amends ADR-0010 (the model comes from Gradle only) |

## Goal
Opening any project that contains a small gokotlin project (a genki pipeline in `.genki/`, a tool in `tools/x/`) gives highlighting, completion, navigation and errors in its `.kt` files, with no Gradle file, `build/`, `gen/` or `.idea` entry in the repository.

## Why
Such a project is `gokt.yaml`, `go.mod`, `go.sum` and `src/main/kotlin`. The IDE model of ADR-0010 comes from a Gradle import, so today its files are plain text unless `settings.gradle.kts`, `build.gradle.kts` and a wrapper are added and `build/gokt` is filled. The surrounding project is often not Gradle at all.

## Evidence (2026-12-24, gokt 0.17.0-alpha, `.genki/` of this repository with genki-gokt v0.2.0)
A work directory in `~/.cache` with copies of `gokt.yaml`, `go.mod`, `go.sum` and a link `src` to the real sources:
- `gokt bind` there: 25 s the first time, wrote the stubs, `gokotlin-ext` and `dependencies.txt`; `.genki/` did not change (checksums).
- `-PideProbe compileKotlin` over four roots: the real `.genki/src/main/kotlin`, the library sources in the Go module cache, the stubs and the stdlib in the work directory: **0 errors in the pipeline and in the library**.
- 329 errors, all in generated stubs: `go/modernc.org/sqlite/{lib,vec}.kt`, `go/modernc.org/sqlite.kt`, `go/golang.org/x/crypto/cryptobyte.kt` (types of packages that are not bound). `go.mod` names them as direct requirements because the library needs them. They are not in the user's files, but they cost indexing.
- `source:` must be below the project, so the link is needed. The IDE must get the real path: a file opened through its real path belongs to no module that knows only the link (ADR-0010, S8-04 amendment).

Not verified: anything in the IDE itself.

## Scope
- in:
  - **Detection:** a directory with `gokt.yaml` that no imported Gradle module covers, also a hidden one such as `.genki/`, at project open and when a `gokt.yaml` appears. Excluded and ignored directories (`build`, `node_modules`, worktrees) are not searched.
  - **Work directory:** stubs, stdlib sources and `dependencies.txt` in the IDE's or the user's cache, keyed by the project's path. Removed when the project directory is gone. Preferred: `gokt bind --out <dir>` (new) that also writes the stdlib sources, instead of the link.
  - **Module:** the plugin adds a module with the real source, test and fixture directories, the sources of the `dependencies:`, the stubs and the stdlib, the `gokotlin` SDK (P-223) and the compiler arguments of ADR-0010 (Kotlin facet). It is not stored in the repository, `.idea/` and `*.iml` included.
  - **Refresh:** after a change of `gokt.yaml`, `go.mod` or an `import go.*`, in the queue and under the memory limit of P-464. No Gradle process at all.
  - **Trust:** `gokt bind` runs `go`, which can download modules: only in a trusted project, once asked for ("Set up gokotlin in .genki?"), remembered per project.
  - Run / Debug icons on `fun main` stay off for a project without `program:` run support; for `.genki/` a run writes `gen/` and `build/` into it, so it is offered only when that is wanted.
  - When a Gradle import covers the directory later, the plugin's module goes away.
- out:
  - Other editors (a language server for VS Code or Fleet): a separate ticket when wanted.
  - Unresolved types in the stubs of indirect packages: a ticket of its own if the errors matter beyond indexing time.

## Spike (research, first)
1. A module made by the plugin (workspace model, not saved to disk) with a Kotlin facet: does K2 take `-Xstdlib-compilation -Xallow-kotlin-package -XXLanguage:+FullValueClasses` from it, as from the Gradle model? If not: which of the arguments matter in the editor.
2. A source directory inside the content of another module (`.genki/` in a Go, Java or Gradle project): who owns the file, and does it survive a Gradle re-import of the outer project.
3. Two such projects in one window: the stdlib as a source root of two modules (P-189 had the same question) or one shared module.

Fallback when 1 or 2 fails: the plugin writes the Gradle build of the evidence into the work directory and links it as a second Gradle project. It works without new IDE model code, but costs a Gradle daemon.

## Deliverables
- `docs/adr/00NN-ide-model-without-gradle.md` (new): the result of the spike
- `intellij-plugin/src/main/kotlin/gokotlin/intellij/` : detection, module, refresh; tests next to the existing ones
- `launcher/`: `gokt bind --out`, with its tests
- `docs/ide.md`: section "A gokotlin project without Gradle"

## Acceptance criteria
- [x] Headless plugin tests: a project with only `.genki/{gokt.yaml,go.mod,go.sum,src}` gets one module; `docker`, `stage`, `println` and a `go.*` import resolve to the library, the stdlib and the stubs; a type error is reported; no JDK class resolves
- [x] `git status` of the outer project is empty after setup, refresh, reopen and Gradle sync (test: checksums of the tree)
- [x] The outer project as plain directory, Gradle and Go module; a sync of the outer build keeps the module
- [x] A new `import go.*` resolves after saving, without a manual step; no Gradle process is started (test)
- [x] An untrusted project, a refusal, and no `gokt` or `go` on the PATH: no process runs, one message, no repeated prompts
- [x] `gokt bind --out <dir>` writes nothing into the project (test); without the flag nothing changes
- [x] Setup of `.genki/`: time and memory of the first run and of an unchanged reopen are in the Completion note
- [x] Owner: checked in the IDE with `.genki/` of this repository
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Reuse: `GoktModuleSdk` / `GoktSdk` (SDK), `GoktAutoSync` and `GoktSyncRunner` (triggers, queue), `GoktSyncMemory`, `GoktTools` (finds `gokt`), the stdlib extraction of `goktStdlib`.
- `GoktModules.projectDir` already accepts `go.mod` next to `src/main/kotlin`, so breakpoints and icons see such a project today.
- Every genki user has this problem: the genki guide should name the plugin once this is released.

## Spike result (2026-12-26, [ADR-0067](../../docs/adr/0067-ide-model-without-gradle.md), proposed)

1. The facet's compiler arguments are honoured in a module that the plugin adds through the workspace model: the pipeline of `.genki/` has no error, a probe file has exactly its three, `println`, stdlib-only functions, `go.*` stubs and the library resolve, no JDK class. **Works.**
2. Inside another module's content the plugin's module owns the files, also below an outer source root or an excluded `.genki/`; a real headless Gradle sync and re-import of the outer build keep it; nothing about it is saved to `.idea/` or `.iml`. **Works.** After a reopen it is gone and has to be added again.
3. **A stdlib copy per module.** A shared root works too but belongs to one module; a shared stdlib module gives 24 `INVISIBLE_REFERENCE` in the stubs.

The fallback (a second Gradle project) is not needed. Tests: `GoktWorkspaceModuleTest`, module code in `WorkspaceModuleFixture.kt` (to move into the plugin). Owner decisions and what only the IDE can show: ADR-0067.

Scope notes for the build: detection skips excluded directories itself (an exclusion does not stop the module); "trust" and the refusal are stored outside the project (not in `.idea/`); P-653 (today the plugin would start Gradle in `.genki/`); the gutter icons of `.genki/` are on today.

### Split (accepted 2026-12-26: a = P-682, b = P-683, c = P-684, d = P-685)

| Part | What | Route | Size |
|---|---|---|---|
| a | `gokt bind --out <dir>`, also writing the stdlib sources; nothing in the project (the link `src` then goes) | scout | S |
| b | plugin: detection, trust and prompt, work directory, the module (from the spike), at every open and removed when a Gradle import covers the directory or it is gone | major | M to L |
| c | plugin: refresh after `gokt.yaml`, `go.mod`, `import go.*` in the queue and memory limit of P-464, without Gradle (with P-653) | scout | M |
| d | gutter icons off, docs/ide.md section, genki guide, measurements and the owner's IDE check | scout | S |


## State (2026-12-27)

Parts P-682, P-683 and P-684 are done; P-685 is done but for the owner's check. Open here: only "Owner: checked in the IDE" (the list is in P-685). "The outer project as plain directory, Gradle and Go module": the tests use a plain directory and a real Gradle build; a Go module differs by the Go plugin's modules, which are not in the test IDE (owner's check).

**Owner check, 2026-12-27:** the owner tried the preview (plugin with P-683, `gokt` with `--out`) in their IDE and reported "it works now". The results of the single steps were not recorded.
