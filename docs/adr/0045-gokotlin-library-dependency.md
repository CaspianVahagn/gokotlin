# 0045 · gokt library dependency: source dependency now, header linking later

## Status

Accepted (owner 2026-12-10)

## Date

2026-12-10

## Context

A gokt project cannot depend on another gokt project and keep its Kotlin API (genki finding GK-001, ticket P-145, review `docs/research/2026-12-genki-findings-review.md`).

- `gokt export` (ADR-0030) gives a consumer the **Go** API. A gokt consumer reads it through `gokt-bind`, so default arguments, receiver lambdas, exhaustive `when` over a sealed type and `inline` functions are lost (`inline` functions emit no Go at all).
- `source` in `gokt.yaml` is one directory below the project, so a shared directory cannot be named.
- Inside one project, several Kotlin packages already work: calls between packages, sealed `when`, extending an open class of another package, objects in `when` (S8-02, P-41).
- Precedent: stdlib ext sources (ADR-0038) are Kotlin sources analysed with the program. The pre-analysed stdlib (ADR-0032) is the only serialised form, and it is the compiler's own.

Three mechanisms were weighed:

| | A · source dependency | B · header linking | C · metadata (klib-like) |
|---|---|---|---|
| What the app gets | library `.kt`, compiled with the app | library `.kt`, analysed only | serialised metadata + inline bodies |
| Library's Go | generated into the app's `gen/` | the library's own Go module, built once | the library's own Go module |
| New compiler work | dependency sources, `internal` check, collisions | A + calls into another Go module, export-mode names as a contract | A + B + serialisation of FIR/IR |
| Kotlin internals | none new | none new | many (against ADR-0001) |
| Cost | library recompiled per app, one Go copy per app | needs stable names across compiler versions | follows every Kotlin release |

## Decision

**A now. The user-facing rules are chosen so that B can replace the code generation step later without changing projects.**

```mermaid
flowchart LR
  Y["gokt.yaml dependencies"] --> R{"entry"}
  R -- "path: ../lib" --> P["sources of ../lib (its gokt.yaml 'source')"]
  R -- "module: m@v" --> D["go mod download m@v<br/>(module zip carries the .kt)"] --> P
  P --> T["transitive deps of the library<br/>(module entries only, MVS)"]
  P --> F["frontend: app sources + dependency sources"]
  T --> F
  F --> C{"checks"}
  C -- "app uses an internal of a dependency" --> E1["error .kt:line:col"]
  C -- "Kotlin package in two of app / libraries" --> E2["error"]
  C -- ok --> G["gen/<kotlin package> for app and library packages<br/>one Go module: the app's"]
```

1. **Key.** `gokt.yaml` gets a list `dependencies:`. An entry is either `path: <dir>` (a gokt project on disk, relative to the project, may be outside it) or `module: <go module path>@<version>` (a gokt project published as a Go module):
   ```yaml
   dependencies:
     - path: ../genki-dsl
     - module: github.com/example/genki-sentinel@v0.2.0
   ```
2. **What a library is.** A gokt project without `fun main`. Its sources are the `source` directory of its own `gokt.yaml`; its tests are not compiled or run by the app. A dependency with `fun main` is an error.
3. **Fetching.** `module:` entries are fetched with `go mod download -json <m>@<v>`: a gokt project has its `go.mod` at the root, so the module zip contains the Kotlin sources, and Go's proxy and checksum database verify them. Versions are resolved across the whole dependency graph with Go's minimal version selection (highest required version wins). `path:` entries are only honoured in the root project, like a Go `replace`; a `path:` entry inside a fetched library is an error.
4. **Compilation.** Dependency sources are analysed with the app's sources and generated like more packages of the app: Kotlin package `genki.dsl` is `gen/genki/dsl`, import path `<app module>/gen/genki/dsl`. Everything multi-package projects can do works across the dependency boundary.
5. **Rules at the boundary.**
   - Kotlin `internal` is module-scoped: an app source that uses an `internal` declaration of a dependency is an error at the use. A `@PublishedApi internal` declaration reached through an inlined body is allowed, as in Kotlin.
   - A Kotlin package declared in two of {app, each library} is an error that names both places.
   - A Go package that a library imports is bound for the app like one of the app's own imports; its module must be in the app's `go.mod` (gokt adds the library's `require` lines when it fetches the library).
   - `import go.<library module>...` of a module that is also a gokt dependency is an error with the hint to use its Kotlin API (two copies of the same types otherwise). P-205: read from the parsed files (an import directive at the directive, a qualified `go.<module>...` name at its `go`; a comment or string does not count), like `fun main` and the Kotlin package of a file.
6. **Builds.** The build digest includes the dependency sources (`path:`) and the resolved versions (`module:`); a change in either rebuilds. The IDE model (`docs/ide.md`) gets the dependency sources as read-only source roots.
7. **Header linking later (B).** A later ADR may switch step 4 to "analyse only, call the library's own Go module". That needs export-mode names (ADR-0030: `@GoName` for suffixed names, `api.txt`), the library built with a compatible gokt version, and `@PublishedApi` / class-model helpers as exported Go. Rules 1-3, 5 and 6 stay as they are, so projects do not change.

To settle in P-145, not here: the exact `go.mod` handling of library requirements (`go get` vs. writing `require` lines), and whether a resolved version list is written to a lock file or is recomputed from `go.mod` / `go.sum`.

### Amendment: settled in P-145 (2026-12-10)

- **Go requirements of a library (`go get` vs. `require` lines).** gokt writes `require` lines, with `go mod edit -require=<module>@<version>` run in the project directory before the Go packages are bound (`Dependencies.syncGoMod`, called by `gokt build`, `bind` / `stubs` and `export`). A library's *direct* requirements are taken (not `// indirect` ones, not `rt`, whose version the project decides, and not another gokt library); for a module that two libraries or the project require, the highest version wins, and a module that the project already requires at that version or higher, or `replace`s, is left alone, so a second run changes nothing. `go get` was rejected: it resolves against the network and may upgrade modules the project pinned, while the library's own `go.mod` already names the version it was built with. `go.sum` is completed by the `go list -mod=mod` of the binder as for any other import, and the indirect requirements by the go command (`-mod=mod`, as for `gokt run`).
- **Lock file.** None. The versions come from `gokt.yaml` (the project's and the libraries') and MVS, recomputed on each build; the integrity of a `module:` library is the Go module cache's (`go.sum` and the checksum database through `go mod download`), and the resolved versions are part of the build digest. A `gokt.lock` can be added later without changing `gokt.yaml`.
- **`path:` inside a path library.** Rule 3 says `path:` entries are only honoured in the root project; they are an error inside a `path:` library too, not only inside a fetched one (a library under development lists its siblings in the application's `gokt.yaml`). A `path:` entry stands in for a module of the same Go module path in the graph, like a Go `replace`.
- **`@PublishedApi`.** `kotlin.PublishedApi` did not exist in the gokt stdlib, so the frontend rejected an `internal` function used by a public `inline` function ("Public-API inline function cannot access non-public-API function"); P-145 adds the annotation to `stdlib/src/kotlin/Annotation.kt`. The `internal` check runs on the IR of the project's own files before any lowering (`LibraryBoundary`), where the body of a library's `inline` function has not been copied into the project yet; that is why a `@PublishedApi` use through such a body is not reported. `internal` declarations are exported Go names, so the inlined body compiles in the project's package.
- **Not covered yet** (listed in `docs/dialect.md`): `bind.extra` and `build.tags` of a library are not merged into the project (its `src/main/resources` is, since P-175, see the amendment below); `//line` paths of a `module:` library are absolute (a `path:` library below the project root is relative).

## Consequences

- genki can split `genki.dsl` / `genki.sentinel` into a library project and keep receiver lambdas, default arguments, sealed types and `inline` functions.
- Every app compiles its libraries again. Acceptable at POC sizes; the warm compiler (ADR-0032) keeps it cheap in Gradle. B is the remedy if it becomes a problem. (P-183: the libraries' Go bindings are shared by the projects of a workspace; the compile stays per app, see the amendment below.)
- An app's `gen/` contains the library's packages. When the app itself is exported (ADR-0030), the library packages are part of its Go surface; that is noted in `docs/export.md`.
- `docs/dialect.md` (project layout) and the docs site project-layout / `gokt.yaml` pages describe the key and the boundary rules. The interim workaround (symlink or vendor) is mentioned until P-145 is done.
- New diagnostics: `internal` across a dependency, package collision, Go import of a gokt dependency, `fun main` in a library, `path:` inside a fetched library.

## Alternatives rejected

- **B (header linking) now.** One Go copy and faster app builds, but it turns export-mode naming, `@PublishedApi` declarations and the class-model helpers into a cross-module Go contract and needs a version check between the library's compiler and the app's. More work and more risk than genki needs; kept as the planned next step.
- **C (metadata, klib-like).** Serialised FIR/IR plus inline bodies is exactly the kind of Kotlin-internals use ADR-0001 keeps small, and it would break with each Kotlin release.
- **`gokt export` + `gokt-bind` (status quo).** Loses the Kotlin surface (see Context).
- **Several `source` directories, or allowing `..` in `source`.** Shares code but has no versioning, no `internal` boundary and no collision rule; it is the workaround, not the feature.
- **Library Go under `gen/_deps/<module>/...`.** Avoids package collisions, but adds a second layout rule and longer import paths; a collision is rare and is reported clearly instead.

## Amended in P-175 (2026-12-10): a library's resources go with its code (GK-039)

A `@GoEmbed` in a library's source resolves against the `src/main/resources` of that library (the directory of its `go.mod`; for a `module:` library the module in the Go module cache, whose zip holds the whole project tree), not against the consumer's. The matched files are copied below the library package's directory in the consumer's `gen/` (`gen/store/migrations/...`), as ADR-0041 #6 does for the project's own packages, because Go embeds only files in or below the package directory; `gokt export` follows the same rule. One Kotlin package belongs to one project (rule 5), so one Go package directory takes files from one resources directory. The resources of a `path:` library are part of the build digest of `gokt build` and of the `dependencySources` inputs of the Gradle tasks; a `module:` library is its resolved version, as for its sources. A pattern that matches nothing names the library (`the dependency path: .. has no src/main/resources directory`).

## Amended in P-179 (2026-12-10): `go.mod` and `go.sum` complete for a plain `go build` (GK-041)

The P-145 amendment left the indirect requirements to the go command (`-mod=mod`, as for `gokt run`). A plain `go build ./gen/cmd/<program>` runs with Go's default `-mod=readonly`, and with a pruned module graph (Go 1.17+) it needs every module that provides a package of the build in `go.mod` and its checksum in `go.sum`; the binder's `go list` completes only the packages it loads (the bound API), so the build stopped with `go: updates to go.mod needed` (reproduced with a library that imports `charm.land/lipgloss/v2`, 15 indirect modules, 11 of them missing).

After a successful `gokt build` of a project with dependencies, gokt runs `go list -mod=mod -deps ./gen/...` in the project (`-test` for a test build, the build's tags): the go command's own completion for the generated packages, which writes the missing `// indirect` requirements and `go.sum` lines and nothing when both files are complete. Rejected: `go mod tidy` (removes requirements the project keeps, e.g. modules only `import go.*` lines name before `gen/` exists, Q523, and looks at every platform and test of the graph, so it needs more of the network); `go get <module>@<version>` before the build (resolves only the root package of a module, a library that imports a subpackage still lacks its requirements). A failure (offline, a module not in the Go module cache) is a warning, not an error, and the build digest is not stored, so the next build tries again. The step lives in `gokt build`, so the CLI, the Gradle plugin (the same command, in the warm compiler or a JVM) and the native `gokt` (delegates `build` to the JVM) behave the same.

**Extended in P-264 (2026-12-13, GK-099): also without libraries.** The step ran only for projects with `dependencies:`, so a plain project whose `go.sum` was regenerated (`rm go.sum`, a fresh checkout without it) kept only the `rt` `/go.mod` line and `go build ./gen/cmd/<program>` failed with `missing go.sum entry`. The step now also runs when `go.sum` lacks the module hash (`<module> <version> h1:`, not the `/go.mod` line) of a direct requirement of `go.mod` that no `replace` names (two small files read, no process). Rejected: running it always. Measured on the hello scaffold (warm Go cache) one `go list -mod=mod -deps ./gen/...` is about 0.02 s, which is cheap, but a complete project then starts a process for nothing on every compile; a build with nothing to do ends before this step either way, and starts no `go` process. The trigger is checked after the compile and before the build digest is recorded, as before; the same for `gokt test`. The note says `go.mod now lists the indirect requirements ...` only when `go.mod` changed, and `go.sum now lists the checksums of the Go modules of the generated packages` when only `go.sum` did.

## Amended in P-189 (2026-12-11): a `path:` library inside the same Gradle build is a module dependency in the IDE

Rule 6 gave every consumer the library sources as read-only source roots. When the library is itself a project of the same Gradle build (genki: the root project is the library, `app/` lists `path: ..`; the workspaces of P-169 / P-170), its source directory was then a Kotlin source root of two modules, and IntelliJ showed every declaration of the library as clashing with itself ("Conflicting overloads", "Redeclaration"; Q511).

- **IDE model.** When a `path:` library's directory is the project directory of another project of the build that applies the gokt plugin, and that project's source directory is the library's `source`, the consumer gets `implementation(project(<library>))` instead of the source root: an IntelliJ module dependency. The library's directory is a source root of its own module only. The library project is evaluated first (`evaluationDependsOn`), so a root program with a library below it (P-170) decides the same way. The matching entry of `build/gokt/dependencies.txt` is dropped as well. A library outside the build (a directory beside it, the Go module cache) stays a source root of the consumer, as before, and so does a library with `path:` entries of its own (an error of gokt, ADR-0045 #3; a project dependency could form a cycle). The dependency changes no Gradle build: the JVM compile, jar and process tasks stay disabled, and the gokt tasks do not read the class path.
- **Why a module dependency resolves.** The consumer's module sees the library module's source roots, which include the library's own copy of the gokt stdlib and its `go.*` stubs next to the consumer's copies. Classes are found by name in the consumer's module first; equal top-level functions of two modules are one candidate for the K2 frontend (`ConeEquivalentCallConflictResolver` drops a declaration that is equivalent to one of another module; only declarations of one module are a redeclaration). `internal` declarations of the library are invisible in the consumer's module, which is the rule gokt enforces (rule 5).
- **Probe.** `-PideProbe` keeps the library sources as a source root of the consumer and adds no project dependency. The probe runs `compileKotlin` per project, and a project dependency would put the library's JVM classes on the consumer's class path, which the gokt analysis never produces (and the classes would be a second, compiled stdlib). The probe therefore checks the consumer as gokt compiles it (one analysis of project and library sources). Since P-265 the probe ends after the frontend: `compileKotlin` of a probe depends on `goktProbe`, Kotlin's metadata compiler over the same roots, because the JVM pipeline would crash in the backend on the stdlib's missing JVM symbols and Kotlin 2.5.0 has no frontend-only option for it; a clean project ends `BUILD SUCCESSFUL`. The module dependency itself is checked in TestKit through the source sets and the resolved `compileClasspath` (`GokotlinPluginTest`, P-189).
- **Not covered.** One directory outside the build used by two projects of the build (two apps with the same `path: ../../outside`, or the same `module:` library in the Go module cache) is still a source root of both modules; and the consumer's module also sees the library's `src/test/kotlin` (analysed with the library's sources, P-45), which gokt does not compile for the consumer (Q529).

## Amended in P-183 (2026-12-11): the bindings of a library are shared, its Kotlin is still compiled per program (GK-042)

**Measured** (genki copy and `scripts/bench-build.sh`, cold `gokt-jvm` per build, JDK 25, warm Go module cache, numbers in `tickets/done/P-183-dependency-compile-cache.md`): a program's build is its library's build plus its own few files. genki's library alone is 21.8 s, `app/` 21.5 s; of that about 12.8 s are the JVM, the stdlib and the 87 k lines of Go binding stubs (a project with the same `import go.*` lines and no code), which the program needs for its own analysis anyway; about 8 s are the library's own code, of which the backend (lowerings, IR to Go, gofmt) is about 1 s (JFR: `Phases.run` 4 %, `IrToGo.generate` 3 % of the samples) and the rest the frontend. The 75 s of GK-042 included downloading Go modules once, which the Go module cache keeps. The duplicated work that gokt can drop without changing rule 4 is the **binding** of the library's Go packages (gokt-bind and `go list` per package: 2.7 s of the workspace benchmark, 1.7 s in genki).

**Decision.**

- **The binding cache is keyed by the import closure of a package** (`BindingCache`, `GoBindings.closureKeys`): the module path and version of every package that the bound package imports, directly or not (`go list -mod=mod -deps` on a copy of `go.mod` and `go.sum`, `-modfile`, so the listing can add the `go.sum` lines a first build lacks and never writes the project's files), a replacement by path and version, a local replacement by the content of its directory (nested modules skipped), plus what the key had: Go version, `gokt-bind` identity, data revision, tags, `GOFLAGS` / `GOTOOLCHAIN` / `GOPROXY`. The project's `go.mod` bytes are not part of it: the bind JSON of a package depends on its closure only (`gokt-bind` records nothing of the requesting module, `implementedBy` looks at the package's direct imports, spec 06). Kept on the key over `go.mod` (never shared): a package of the main module or importing one, a closure with a `go list` error, a listing that would add a requirement, a module with a `vendor` directory, a `GOFLAGS` with more than `-mod=mod` / `-mod=readonly`. When the bind's own `go list -mod=mod` rewrites `go.mod` (P-132), an entry is stored only under the closure it was bound with.
- **The projects of a workspace share one cache directory**: `build/gokt/cache` below the nearest `go.work` (at the project or above) that lists the project in a `use` line, which `gokt add` writes (P-169, P-170); else the project's own `build/gokt/cache`. A root project listed in its own `go.work` (`use .`, genki) keeps its directory, which the others then use. Entries are written with a rename, so builds of two projects at the same time (Gradle `--parallel`, two warm processes) may share it.
- **Rule 4 stays**: the library's Kotlin sources are analysed, lowered and generated with every program. Its generated Go differs per program (import paths `<program module>/gen/...`, `//line` paths relative to the program) and the analysis cannot be reused while the library and the program are one Kotlin module (one FIR session, one IR module that `Phases.run` lowers as a whole and inlines the library's `inline` bodies from); caching only the library's Go would save about 1 s of 20 s. Skipping the library's analysis needs B (rule 7) or a header form of the library: ticket P-198.

**Effect** (`scripts/bench-build.sh`, workspace of a gin + sqlite library and two programs): the second program's first build 12.25 s -> 9.60 s, the same as a full build with a warm binding cache (9.38 s); genki's `app/` first build after the library's 20.0 s -> 18.3 s (6 of its 70 packages are still bound again: the program selects other versions of three indirect modules than the library, Q545).

## Amended after the P-198 spike (2026-12-11): stay on A, B' when libraries grow

**Measured** (`docs/research/2026-12-p198-header-spike.md`, genki's `app/`, a header `.kt` generated from the library's FIR: 9 150 -> 3 948 lines, cold `gokt-jvm`, 5 interleaved rounds, paired medians): the program's frontend phase is 14.6 s with the library's sources (A), 13.2 s with the header (-2.5 s, -17 %), 12.9 s with the header and only the Go packages the program needs bound (-3.4 s, -23 %); the floor (an empty program with the same bindings) is 11.5 s. With the library's backend share (about 1.3 s) a header build of `app/` would be about 4 s faster of a 26.5 s cold build (13-17 %), about 1 s of a 5 s compile in the warm compiler. P-183's estimate (8 s for the library's own code) was high. B and B' save the same; B saves only the copy of the library's Go (0.1-0.3 s) on top.

**Decision (owner, 2026-12-11).** Rule 4 stays: A. P-198 stays open as "B' when libraries grow", not scheduled. If it is built, B' (a header analysed by the program, the library's Go generated once and copied into the program's `gen/`) rather than B (the library's own Go module): B turns export-mode names, overload mangling, default arguments and the class-model helpers into a cross-module Go contract with a compiler version check (size XL); B' keeps `gen/` and needs no such contract (size L). Open for B': whether the library's Go always carries what a program might need (key structs, erased interfaces, a Go function for every public `inline` function) or a use only the program makes is a diagnostic; and whether a copy rewrites the import prefix and `//line` paths or the cache keeps one entry per program module (losing the workspace sharing of P-183).

**Found by the spike, fixed first** because they cost more than a header saves or give wrong Go under A: about 7 s of every cold build in sequential `go list` name-resolution probes before the compile (P-229), and a default argument that names a private declaration of another Kotlin package, which `DefaultArgsLowering` copies to the call site as an unexported Go name (P-230).

**P-229 (2026-12-11):** the `go.*` names of the sources and the tests are resolved with one batched `go list -e` for all candidates and one `go list -e <module>/...` per module that needs it (memoised per build and `go.mod` state), with the precedence as before. genki's `app/` (copy): 88 `go list` calls, 6.6 s -> 6 calls, 0.6 s (medians of 3 interleaved cold builds; numbers in `tickets/done/P-229-go-name-resolution-cost.md`). Not cached across builds: a candidate that is no package asks the module proxy (`-mod=mod`), so its answer is not a function of the module graph (Q580).

## Amended in P-238 (2026-12-11): the libraries' whole `require` list, and `go.sum` before binding (GK-059, GK-080)

**Problem.** A fresh consumer (`go.mod` with only `rt`, no `go.sum`) of genki failed its first `gokt build`, and in a container every build after it. Three causes, all reproduced (fixtures in `DependenciesTest`, a copy of genki with a fresh consumer): (1) the P-145 rule took only a library's direct requirements, so the project selected the versions that the library's imports ask for, not the ones the library was built with (its `// indirect` pins: genki's `go get` upgrades), and bound other APIs (`Unresolved reference 'bold'` / `'newStyle'`, `Return type mismatch ... Cmd?`); a gokt library's `// indirect` marks say little anyway, as Go does not see its `import go.*` lines. (2) `gokt build` resolved the `go.*` names of the sources and tests (P-173 `testsBindMore`, memoised per build) before `syncGoMod` wrote `go.mod`, so on the first build the library's names were resolved against the old module list and its packages not bound (`Unresolved reference 'github'`). (3) The binder runs `go list` with `GOFLAGS=-mod=mod` only when `GOFLAGS` is unset; with `GOFLAGS=-buildvcs=false` (genki's builder image) it is `-mod=readonly` and stops at `missing go.sum entry`, and offline every build ended in binder and Kotlin errors.

**Decision.** Before any `go.*` name is resolved or package bound (`Gokt.prepareGoMod`, called by `gokt build` before `testsBindMore`, by `bind` / `stubs` and `export`):

- **Every `require` line of a library** is a lower bound for the project, `// indirect` ones included: what Go does with the `require` list of a module that a project requires. A module new to the project that every library marks `// indirect` is appended as an `// indirect` line (`go mod edit` cannot mark one); new direct ones and raised versions go through one `go mod edit -require=... -require=...` (it keeps the comment of an existing line; P-145 ran one per module). Exceptions as before: `rt`, another gokt library, a module the project `replace`s.
- **`go.sum`**: when `go.mod` was just written, or `go.sum` lacks the `go.mod` checksum of one of those modules at the version the project requires or a code checksum at that version or higher, `go mod download <module>...` (module paths: the versions of the build list) fetches them and, with explicit arguments, writes their checksums and those of the module graph's `go.mod` files. Otherwise no go command runs (the files are read), so a warm build runs the same go commands as before (genki consumer: 19 and 19).
- **Failure** is one line and exit 1, nothing bound or compiled: `gokt: go.mod and go.sum are incomplete for the dependencies: go mod download failed: <first error>; build again when the Go proxy can be reached (offline, the modules must be in the Go module cache)`. The `go.mod` lines stay written, so the next build only downloads.

**Rejected.** `go list -mod=mod -deps <bound packages>` before the binder (the precise set, but the packages are known only after the name resolution, whose probes load packages themselves); `go get m@v ...` (the full resolver, may upgrade modules the project pinned, marks every new module indirect, and fetches only root packages' code); recommending `go mod tidy` on failure (before `gen/` exists it removes the requirements again). P-179's `completeGoMod` after the compile stays: it completes for the packages of `gen/` (modules a library's `go.mod` does not list, `-test`).

**Known limits.** A requirement that a library lists but the project's `gen/` does not need (a test-only module of the library) is added too; `go mod tidy` in the project removes it and the next build adds it back. A module that only the transitive binding names (a package of the bound API, P-19) and that no library lists is still left to the binder's `go list`; with a `GOFLAGS` that makes it `-mod=readonly` that binding is skipped as before.

## Amended for P-198 (2026-12-14): build B' now

**Why now.** The spike amendment (2026-12-11) parked B' until "the warm compiler is the norm and the remaining cold cost is the library". That condition holds: `gokt serve` (P-254) is the default compiler, and P-229 removed the 7 s of name-resolution probes the spike found ahead of the library. A warm build of genki's `app/` is 6.8 s (`docs/research/2026-12-benchmark-before-after.md`), and the library's analysis and generation (about 1 s warm, about 4 s cold in the spike) is now the largest part of it that the program does not need. The spike's numbers predate P-229 and P-254 and its prototype no longer applies, so P-198a measures again on current master before the production work. The measured gain goes into this section.

**Decision (owner, 2026-12-14).** B' as described in the spike amendment: the program analyses a **header** of each library, and the library's Go is generated **once** per cache key and copied into the program's `gen/`. Rule 4 stays for users: the library's packages are in the program's `gen/` and the program's Go module, as under A. B (the library's own Go module) stays rejected.

```mermaid
flowchart TB
  L["library sources, resources, gokt.yaml"] --> K{"cache key:<br/>library inputs, compiler identity,<br/>binding closure keys, tags, line policy,<br/>helper demand set"}
  P["program sources"] --> H1["frontend: program + header"]
  K -- hit --> E["libs/&lt;key&gt;/ header/*.kt, gen/**, manifest"]
  K -- miss --> LM["library mode compile:<br/>library alone, multi-package names,<br/>helpers of the demand set"] --> E
  E --> H1
  H1 --> D["helper demand set of the program<br/>(from the header's declarations)"] --> K
  E --> C["copy library Go into the program's gen/:<br/>import prefix and //line paths rewritten (Go AST)"]
  H1 --> G["program Go"]
```

1. **Header.** Written at the end of the library-mode compile. FIR decides what goes in (the spike's Q1 table: public API, `@PublishedApi internal`, `inline` bodies, default expressions and every declaration they name, including private ones, inferred types written out with type-alias abbreviations and type annotations, every direct subclass of a sealed type, enum entries in order, field or accessor shape, non-abstract markers, `const` values, `@file:` annotations, `internal` kept with a marker so the "internal of a dependency" error of rule 5 stays). The bodies and default expressions are taken from the source ranges FIR points to; nothing is chosen by scanning text. Every declaration carries the **Go name** the library's own `GoNaming` chose. The consumer never recomputes a library Go name.
2. **Helpers that only a program needs** (key struct + `AsKey` / `AsValue` for a library data class used as a map key, `XAny` erased interface for a star-projected library generic class, a Go function for a library `inline fun` used as `::f`): the consumer computes the set of helpers it needs from the header declarations it uses, and that **demand set is part of the cache key**. A new demand set is a miss: the library is generated again with those helpers. The library's Go carries no helper that no program asked for (no dead code), and a cached and an uncached build give the same bytes.
3. **Relocation.** The cache entry is independent of the program: Go import paths of the library's packages and `//line` paths are written relative to a placeholder and **rewritten on copy** with a Go-side tree rewrite (no text substitution). The program's module path is not part of the key, so two programs of one workspace share one entry (P-183's shared `build/gokt/cache`). A debug build's absolute `//line` paths are a key part (line policy).
4. **Cache key.** The library's sources, resources and `gokt.yaml`; the compiler identity (so the header's names are written and read by the same compiler: no cross-version naming contract); the binding closure keys of the library's Go packages (P-183); build tags; line policy; the helper demand set. Entries are written with a rename, like the binding cache.
5. **One path.** B' replaces A's generation step for libraries; `--no-cache` runs the same library-mode compile without reading the cache. There is no fallback to A, so the byte-identity of cached and uncached `gen/` holds by construction and is tested.
6. **Output change.** A library is always generated in multi-package mode (P-41 exports, clash numbers per library). The Go of a library may differ from A's output for the same program in Go names of clashing or helper declarations; the user-visible Kotlin API and rule 4 do not change. Golden cases with libraries are updated in the ticket that changes them.

**Measured gain (P-198a, 2026-12-19, master, genki `app/`; method and tables in `docs/research/2026-12-p198-header-spike.md`, "Re-measure on master").** The frontend of the program with the header instead of the library sources is **1.46 s faster cold** (9.46 to 7.99 s, paired over 10 rounds, all positive) and **0.69 s faster warm through `gokt serve`** (3.82 to 3.14 s, 12 rounds, spread 0.62 to 0.80 s). With the library's share of lowerings, IrToGo and printing (the program is 22 % of the user lines) a production header build of `app/` is about **3.5 s of 15.1 s (23 %) faster cold and about 1.7 s of 7.1 s (24 %) faster warm**, less the copy of the cached Go (0.1 to 0.3 s, estimated). The warm saving is far outside the spread, so the condition of P-198a ("stop if not measurable") is not met. The numbers are with the P-229 name resolution (binding now 1.4 s cold instead of 8 s), the start-up cache and the warm daemon, and a header without Go names.

**Tickets.** P-198 is split; P-198 itself closes when P-198a..f are done and this section has the measured gain.

| Ticket | What | Size |
|---|---|---|
| P-198a | Port the spike's measurement to master (header prototype, cold and `gokt serve` warm, genki `app/`); numbers into this section. Stop and report if the header no longer saves a measurable amount warm | S |
| P-198b | Header emission from FIR + Go names, goldens | M |
| P-198c | Consumer side: header declarations as foreign (`GoNaming` from the header, `TypeMapper` / `GoCalls` / class lowerings treat them as another Go package; the `userFiles` gates in `IrToGo` and `GoNames` reviewed) | L |
| P-198d | Library mode: the library compiled alone, multi-package names, the helpers of a demand set | M |
| P-198e | Cache: key, demand set, miss rules, copy with the import-prefix and `//line` rewrite, byte-identical cached / uncached `gen/` | M |
| P-198f | Parity: `@file:GoBuild`, `@GoEmbed` and resources, `internal` diagnostics, `module:` libraries from the read-only module cache | S-M |

## Amended in P-198b (2026-12-19): the header format

**Data flow.** fir2ir replaces FIR bodies and initializers with stubs, so the header is **drafted from FIR before fir2ir** (`HeaderWriter.draft` in `compiler/frontend-bridge/.../LibraryHeader.kt`, only for the files of `FrontendOptions.headerSources`) and **finished after it**: each kept declaration is linked to its IR declaration through the `FirMetadataSource` that fir2ir sets on every class, function, constructor, property and accessor (enum entries by name in their class). The backend's lowerings keep IR identity, so after `IrToGo.generate` the driver asks `IrToGo.headerNames(d)` (the `GoNaming` maps, `erased` for the `XAny` interface, the P-230 default-argument helpers) and writes one header file per library source (`Driver.compile(header = HeaderRequest(sources, base, outDir))`, `<outDir>/<path below base>`). The Go output is the same with and without a header request (genki: byte-identical `gen/`).

```mermaid
flowchart LR
  F["FIR (resolved, bodies present)"] --> D["HeaderWriter.draft:<br/>keep set, cuts on the light tree,<br/>types written out, slots"] --> I["fir2ir"] --> M["finish: slot -> IR declaration<br/>(FirMetadataSource)"] --> L["lowerings + IrToGo<br/>(GoNaming)"] --> T["HeaderFile.text(IrToGo.headerNames)"] --> H["header/&lt;pkg&gt;/&lt;File&gt;.kt"]
```

**What is kept** (the Q1 table, as built). Non-private top-level declarations and their non-private members are the roots; `private` ones are kept when a kept declaration names them (default expressions, `inline` bodies including private `inline` functions, types in signatures, annotation arguments, type alias expansions, enum entry arguments, constructor delegation), transitively; every direct subclass of a sealed type is kept whatever its visibility; so is, without its members, the private companion of a class that can have subclasses, because the first use of a subclass starts it (P-880), and that of a final class with a visible constructor that has parameters, because a call starts it before its arguments (P-884); constructors stay (a private primary one too); `init` blocks, private members nothing names and bodies go. Selection is by FIR declarations and resolved references; the text is cut on the light tree (`KtNodeTypes` / `KtTokens` of the FIR source elements), never by scanning text. Bodies become: nothing (function, no body needed under the file's suppressions), `{ kotlin.TODO() }` for a non-abstract interface member, `= kotlin.TODO()` for a getter with a body and `{}` for a setter with a body (so a property read through accessors stays one, ADR-0030), and a `by lazy` delegate becomes stub accessors. `inline` functions and accessors keep their bodies, `const` values their initializers. An implicit type is written out fully qualified, with its type-alias abbreviation (which carries `@GoNamedType`) and its custom type annotations; a type that source cannot spell (anonymous object, local class, intersection) is an error `LIBRARY_HEADER` at the declaration: "write its type". `internal` declarations keep their modifier: the file is marked `@file:gokotlin.internal.GoHeader`, which P-198c reads to keep rule 5's "internal in the dependency" error.

**Go names.** Every kept declaration that has Go names carries `@gokotlin.internal.GoHeaderNames("role=Name", ...)` (`stdlib/src/gokotlin/HeaderNames.kt`), placed after its KDoc and before its modifiers; unqualified names (the Go package follows from the Kotlin package, rule 6), in a fixed order. Roles:

| Declaration | Roles |
|---|---|
| class, interface, object, enum | `type`, `global` / `instance` / `clinit` (object), `key` (map-key struct), `base` / `setself` / `baseof` / `marker` (open class, sealed class, interface), `samfunc` (`fun interface`), `wtype` / `wvalue` / `clinitfn` (companion as a value), `start` (the exported function that starts a lazy companion, P-654), `names` (enum), `erased` (`XAny`); generated members with a prefix: `copy.method`, `toString.method`, `valueOf.func`, `entries.table`, ... |
| constructor | `new`, `init` (open class), `default.<param>`, `writes` (below) |
| function | `func` (package function, also companion, lifted generic member, enum entry member, interface default body), `method`, `throws` (`@Throws` body), `default.<param>` (P-230 helper), `writes` (no Go name: the last `vararg` parameter that the body may change, P-507; a consumer copies the array of `f(*arr)` for it, and always for a member that can be overridden) |
| property | `var`, `field`, `table` (enum property), `lateinit`, `value` / `setfn` (lazy companion property), `get` / `set` (accessor methods), `getfunc` / `setfunc` (accessor functions) |
| enum entry | `entry` |

A sample (golden `header_library`, `Lib.kt.header`):

```kotlin
// gokotlin library header of Lib.kt (ADR-0045, P-198b): generated by the compiler, do not edit
@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED", ...)
@file:gokotlin.internal.GoHeader
package lib

@gokotlin.internal.GoHeaderNames("func=Greet", "default.greeting=GreetDefaultGreeting") fun greet(name: String, greeting: String = defaultGreeting + suffix()): kotlin.String
@gokotlin.internal.GoHeaderNames("var=defaultGreeting") private val defaultGreeting: kotlin.String
@gokotlin.internal.GoHeaderNames("func=Show_Int") fun show(x: Int): kotlin.String
@gokotlin.internal.GoHeaderNames("type=Data", "new=NewData") class Data(@gokotlin.internal.GoHeaderNames("field=N") val n: Int)
@gokotlin.internal.GoHeaderNames("func=Data_2") fun data(): lib.Data
@gokotlin.internal.GoHeaderNames("type=Counter", "new=NewCounter") class Counter(start: Int) {
    @gokotlin.internal.GoHeaderNames("get=Doubled") val doubled: Int get() = kotlin.TODO()
}
```

**Not recorded.** `@GoOverloads` variants (Go-only API, a Kotlin caller never names them); locals, receivers, type parameters and temporaries; helpers that the library compile did not generate (P-230 helpers, key structs and `XAny` are demand-driven: the names are those of the compile that wrote the header; P-198d's demand set decides which exist).

**Imports** stay as written, except one whose name only the header's dropped declarations carry (a file importing its own private declaration), which goes with them; an import that only dropped text used stays (it still resolves: non-private declarations are kept, Go stubs and other libraries are in the program's analysis).

**Known limits (P-198b).** Types are written fully qualified, so a nested class named like a package root would shadow it (Q-row); a project with `@file:GoBuild` files got no header (refused with an error; lifted in P-198f: the header of a source is written by the pass that writes its Go and keeps its `@file:GoBuild`).

## Amended in P-198d (2026-12-19): library mode

**Entry.** `Driver.compileLibrary(sources, outDir, root, demand, headerDir)` compiles a library's main sources alone (no program, no tests) into Go and, with `headerDir`, the header of every source (P-198b format, `root` as the base). The program-wide scans of A do not see a program here, so the **demand** (`gokotlin.backend.LibraryDemand`, shared with P-198c) says which program-only helpers to make on top of what the library's own files need. An empty demand makes none (golden `library_mode_empty`).

```mermaid
flowchart LR
  S["library sources"] --> F["frontend (+ header draft)"] --> L1["lowerings up to DefaultArgsLowering"]
  D["demand: keyStructs, erasedInterfaces,<br/>inlineReferences, defaultHelpers"] --> R
  L1 --> R["LibraryMode.resolve:<br/>library-mode naming,<br/>key -> declaration"] --> H["demanded P-230 helpers made,<br/>lowered like the others"] --> L2["remaining lowerings"]
  L2 --> G["IrToGo.generate: MapKeys / ErasedClasses / referencedInline<br/>= the files' own + the resolved demand;<br/>final naming verified against the resolution"]
  G --> O["Go below the import placeholder,<br/>//line below the line placeholder, header"]
```

**Rules.**

1. **Names as under A.** Every Kotlin package is a Go package (`Driver.libraryTarget`: `<outDir>/a/b`, Go package name `Driver.goPackageName`, the same function as `gokt build`'s layout) and `internal` / `protected` are exported as in a program of several packages (`GoNaming(libraryMode = true)`: `exportInternal` does not depend on the package count, the program being another package). P-300's "exported overload" warning is off: the library of a program is read by Go of the same compiler, as under A, where the program's `fun main` silenced it.
2. **The source's names do not depend on the demand.** In library mode a key struct (`PointKey`) yields on a clash like a P-230 helper (clash rank 3, no rename warning: it has no source), so a demanded key never renames a declaration of the library (`class PKey` keeps `PKey`, the key struct of `P` is `PKey_2`). The erased interface is no naming entry, and inline functions are named whether or not they get Go. So a demand computed from the header of one compile finds the same declarations in a compile with another demand; only the helpers' own names (`key=`, `erased=`, `default.<param>=`) belong to the compile that wrote the header (Q906), which is why P-198e keeps the header with the Go of one demand.
3. **How a key finds its declaration** (`LibraryMode`, all within the key's Kotlin package): `keyStructs` / `erasedInterfaces` `lib.Point` by role `type`; `inlineReferences` `lib.Twice` by role `func` (a member or a non-`inline` function already has Go: nothing to do); `defaultHelpers` `lib.Greet.greeting` by role `func`, `new`, `init` or `method` of the middle part, or a member written `<type>_<method>` (`lib.Cart_Add.qty`, unambiguous where two classes share a method name, Q915), with a parameter of that Kotlin name that has a default. The keys are resolved once, with a library-mode naming made when `DefaultArgsLowering` has lowered the files (the P-230 helpers must exist before the later lowerings run); code generation checks that its own naming gives each found declaration the same name (an internal error otherwise).
4. **A key the library cannot serve is an error** (`error: the library demand (keyStructs) names `lib.Box`, which this library cannot provide: ...`): no class or function of that Go name, a class that cannot be a map key (`MapKeys.problem`) or has no erased interface, a function without a defaulted parameter of that name, a malformed key (golden `library_mode_demand_unknown`). Never a silently missing helper.
5. **Exactly the demanded helpers.** Key structs: the demanded classes plus the data classes their key structs hold (as A); erased interfaces, inline functions' Go and P-230 helpers: the demanded ones plus the library's own uses (a library's own cross-package call makes its helper once, the demand reuses it). Demanded P-230 helpers are made in source order (a constructor's before a method's), placed after their declaration as under A.
6. **Placeholders** (constants in `Driver`, the table below).
7. **Go may receive whatever a program can reach** (sentinel decision, 2026-12-19; Q914). Under A, P-346's nil handling (`GoNilReads`) learns from the program which library classes it hands to Go (`json.Unmarshal(data, doc)`) and which library functions it passes to Go as values (`::parse`); the demand has no kind for that. In library mode every class and every function or constructor that a program can reach (no `private` on it or on a class around it; `internal` and `protected` count) is taken as given to Go: a read of a non-null array / list / map / set property of such a class gets `rt.OrEmpty` where it may reach a nullable place, and such a function gets the nil prologue (`if b == nil { b = []int8{} }`) where its reads may show the nil. Sound without the program, and the library's Go stays independent of the program (one cache entry serves every program, P-198e). The cost is that of the P-346 guards (P-383 measured the prologue: no measurable change on goktmark). So the library's Go may have **more nil guards than A's** for the same program (rule 6 of "Amended for P-198"); golden `library_mode_demand` (`Doc`, `describeBytes`), driver test `LibraryModeTest` ("a program's Go use of the library is assumed").

**Placeholders:**

| Placeholder | Value | Where | P-198e rewrites it to |
|---|---|---|---|
| `LIBRARY_IMPORT_PREFIX` | `gokt-library.invalid` | import path of package `a.b`: `gokt-library.invalid/a/b` (also between the library's own packages) | `<program module>/gen` (A's `gen/a/b`) |
| `LIBRARY_LINE_BASE` | `@gokt-library` | relative `//line` path of a source below the library root: `//line @gokt-library/src/main/kotlin/lib/Lib.kt:3:1` | the path from the Go file's directory to the library root |

The import prefix is a valid Go import path (`.invalid` is reserved, RFC 2606, so no real module has it): the files are gofmt-clean as written and a Go module of that path vets them (the golden runner's library cases do). The `//line` base starts with `@`, which no path that the driver writes does; a source outside the root keeps its absolute path, `LinePaths.ABSOLUTE` and `NONE` are as in any compile (the line policy is a cache-key part).

**Measured against A** (genki, `app/`'s demand read off A's header and Go, a throwaway test): the 84 library Go files of library mode (measured before rule 7) equal A's `gen/genki/**` after the prefix rewrite except for the import blocks (sorted and grouped by path: the placeholder sorts as a dotted third-party path, so the copy sorts the block again after the rewrite, Q916) and one line where A writes a `const val` as its value (apparently because the program has a `const` of the same name, Q917); the 84 header files are byte-identical. Golden `library_mode_demand`: the four kinds, a key struct that holds another, two packages, member and constructor defaults; driver test `LibraryModeTest`: the Go of a demand equals A's Go of a program that makes it, for a library without non-null array / collection parameters or properties (else rule 7 adds guards that A has only for the program's Go uses).

**Known limits (P-198d).** A star projection of another package's generic class failed under A with an internal error (Q913, fixed in P-391: `LibraryModeTest` now compares the `erasedInterfaces` path with its A twin). With `@file:GoBuild` files each pass resolves the demand on its own selection (P-198f: a key is served by any pass, an error only when no pass serves it).

## Amended in P-198c (2026-12-19): the program compiled against headers

**Data flow.** `Driver.compile(libraryHeaders = mapOf(header to libraryName))` (needs a package map: a library is its own Go package) analyses the header files like stub sources (`FrontendOptions.libraryHeaders`, `FrontendResult.Success.headerFiles`); a file without `@file:gokotlin.internal.GoHeader` is refused. Before the lowerings the backend reads every `@GoHeaderNames` into `HeaderDeclarations` (by IR identity, which the lowerings keep; a class's `new` / `init` / `default.*` roles go to its primary constructor, `<member>.<role>` to the generated member). The lowerings run over program and header files as one module (inline bodies of the header are inlined, P-230 default helpers are made in the header file and named from `default.<p>`). `IrToGo.generate(program, header, defaultHelpers)` writes Go only for the program files.

```mermaid
flowchart LR
  H["header/*.kt<br/>@GoHeader, @GoHeaderNames"] --> FE["frontend: program + headers<br/>(headers as stubs)"] --> R["HeaderDeclarations.read<br/>(before the lowerings)"] --> L["lowerings over program + headers"] --> N["GoNames: header seeded,<br/>program named around it"] --> G["IrToGo: Go of the program files only"]
  N --> D["HeaderDemand.scan -> LibraryDemand per library<br/>(CompileResult.demands)"]
```

**Names.** `GoNames` is seeded from the header before it names the program: types, constructors, init functions, functions, methods, `@Throws` bodies, properties, fields, enum tables and entries, lateinit flags, lazy-companion parts, accessor methods and functions, markers and base accessors. Header package-level names (with every recorded default helper) are taken first, so a program name never takes one; a header class's member scope (super chain, embedded base, members, self / marker / base accessor) is built from the header, so a program subclass names its members around it. Rule 1 holds: a name the header lacks is never computed.

**`userFiles` gates.** Three sets: *program* (Go is generated, program-only analyses), *reachable* = program + headers (a declaration that is user code, not a stub: calls, references and default-argument callees of a header declaration are user calls), *project* = program + headers (Go qualifiers, `exportInternal`, `isLibrary`, `GoNilReads`' declarations). The scans that decide the program's own Go (`MapKeys`, `MutableLists`, `referencedInline`, `ErasedClasses`, `FixedArrays`, `BaseReads`, anonymous / local / member naming, reportRenames) stay on the program. Outside `IrToGo` / `GoNames`, a body-less header function is no missing intrinsic (`Builtins`), a call of one is a Go call (`isGoCall`), its vararg pass-through is harmless (`EmptyVarargs`), a header object with no `instance` role has a constant initialiser (`objectHasConstInit`), a non-const header companion property may initialise (`companionMayInit`, conservative), a program companion initialiser that calls a header function is lazy (`isLazyCompanion`), `*xs` into a header function needs no non-nil conversion (`GoNilReads.spreadTarget`: the library's compile does it). The full list with the decision per gate is in the completion note of `tickets/done/P-198c-consumer-foreign-declarations.md`.

**Two facts beyond names (header roles).** The program's Go depends on two decisions made from the library's bodies, which the header does not carry, so the writing compile records them: `gofilled=X` on a class whose properties Go may fill with nil (P-346; a program read is made non-nil) and `array=<n>` on a property that is a Go array (ADR-0056; a program read through an inlined library body is `t[:]` where a slice is meant). They are written by `IrToGo.headerNames` from the same analyses that generate the library's Go (Q909); `gofilled` only for a class with an array / list / map / set property of its own (the classes such a property holds are filled again by the program). In library mode `gofilled` follows rule 7 of P-198d: a reachable class with such a property has it, so the program guards its reads as the library guards its own. P-510 adds `nullable=A,B` on a generic class or function: the type parameters that it uses as `A?` inside another type (ADR-0021), also in a body, so that the program reports `Z<Int>` and reads a `T?` of the class as the library's Go has it.

**Demand (rule 2).** `HeaderDemand.scan` runs after naming over the program's lowered IR and returns a `LibraryDemand` per library (`CompileResult.demands`, sorted): `keyStructs` (header classes `MapKeys` finds as a key), `erasedInterfaces` (star-projected header classes), `inlineReferences` (`::f` of a header `inline fun`, or a call left after the inliner), `defaultHelpers` (a call of a header P-230 helper). Keys are `<Kotlin package>.<Go name>` as recorded: `lib.Point`, `lib.Twice`; a method is always `<Type>_<Method>` (one member of one class): an inline method reference `lib.Scale_Scaled`, a default helper `lib.Label.mark` (function), `lib.NewCart.qty` (constructor), `lib.Cart_Add.qty` (method). This amends P-198d rule 3: `LibraryMode` resolves an inline reference written `<type>_<method>` too; `LibraryDemand`'s KDoc states the forms. A demanded key struct, erased interface or default helper whose name the header lacks is an error at the header class or at the program's call (Q906: the library's compile must generate the demand), reported in a sorted order; the demand is still returned.

**Documented differences from A.** The program's Go against the header equals the Go from program and library sources together, except where the header's omissions change the program's scope (Q908): a program subclass does not see the library's private member names (`secret` instead of A's `secret_2`), and a program `const` is not folded when only a dropped private const of the library shares its name. Conservative decisions for header declarations (Q910) produced no difference in the sweeps (genki `app/`, goktmark, the launcher against headers of the rest: byte-identical). The golden runner checks this for every `.header` + `.packages` case: the Go of each program file equals the case's, or the documented `<File>.go.header`, whose program must also vet and print `.out` (spec 07).

**Rule 5** (internal of a dependency) is kept: `LibraryBoundary` treats each header file as a file of its library.

**The halves agree** (driver test `HeaderLibraryRoundTripTest`): the program's demand against the header of A is served by `Driver.compileLibrary` without an error; the header library mode writes has every name the demand uses and the facts `gofilled` / `array`; the program against that header asks for the same demand, and one Go module of the library's Go and the program's Go vets and runs. Against a library-mode header the program's Go may have more nil guards than under A (rule 7, rule 6 of "Amended for P-198").

**Known limits.** A program star projection of a library class (and a call of a library function with such a parameter) failed under A and B' alike (Q913); fixed in P-391, which also tests the `erasedInterfaces` demand end to end (Q912: `HeaderLibraryRoundTripTest`, golden `header_consumer`, the missing `erased` role in `LibraryDemandTest`). `CompileResult.demands` exposes a backend type (Q911). `.gokt-marks` lists the program only (P-198e merges the library's).

## Amended in P-198e (2026-12-19): the library cache

**Build order.** A program build with libraries (`gokt build`, `gokt run`, `gokt test`, the warm `gokt serve` and the Gradle plugin; all go through `Gokt.compile` → `LibraryBuild.compile` in the driver, so the CLI needs no backend type, Q911) is:

```mermaid
flowchart TB
  M["demand guess: build/gokt/library-demands<br/>(the last build's), else none"] --> O
  O["libraries in dependency order<br/>(their own gokt.yaml dependencies, transitively)"] --> K{"entry of key(library, entries it uses, demand)?"}
  K -- hit --> E["libs/&lt;sha&gt;/ header/, gen/, manifest"]
  K -- "miss (or --no-cache)" --> LM["Driver.compileLibrary: the library alone,<br/>against the headers of the libraries it uses"] --> E
  E --> P["Driver.compile: program against every header<br/>(+ the libraries' .gokt-marks)"]
  P --> D{"demands (program's + each entry's<br/>on the libraries it uses) = the guess?"}
  D -- no --> O
  D -- yes --> C["gokt-relocate: library Go into gen/<br/>(import prefix, //line, import block)"] --> W["gen/ + new memo"]
```

The program's demand does not depend on the libraries' helper names (Q906), so the loop has one fixpoint; it ends after at most `2 × libraries + 3` rounds (more is an internal error). With an unchanged use of the libraries the guess is right and the program is compiled once. A guess the library cannot serve (the memo names a class the library no longer has) costs a round from the empty demand, not the build.

**Layout.** `<cache>/libs/<sha256 of the key>/` with `header/` (the header `.kt` files), `gen/` (the library's Go with the placeholders of P-198d and its other output files), `key.txt` (the key in clear, for debugging) and `manifest` (format line, key hash, header files, Go and other files, the library's `.gokt-marks`, the demand of the entry on each library it uses, its warnings; `end` last). `<cache>` is the shared `build/gokt/cache` of P-183 (workspace, else the project). An entry is made in `libs/tmp-*` and renamed into place; a reader accepts only a manifest with the format line and `end`, and removes an incomplete entry. `--no-cache` (also the native `gokt`'s, now sent in the compile request) compiles without reading and replaces the entry (old one renamed to `stale-*`, then deleted).

**Key** (`LibraryCache.baseKey` + `fullKey`, text lines): cache format; compiler identity (`ProjectLayout.toolchainKey`: the version and the jars of the running compiler); the `gofmt` of the build (path, size, time: the library's Go is formatted by it); line policy (`relative`, or `absolute` with the library root); build tags; every library source by path below the library root and SHA-256 (test fixtures marked as such); every resource likewise; the library's `gokt.yaml`; the **binding stubs the library reaches**: the stub files of the Go packages its `go.*` imports and qualified names name, closed over what those stubs name (`StubClosure`, from the parse-based `SourceFacts`; stub content stands for the bind JSON, `nonNull`, qualifiers and the stub generator); the keys of the entries of the libraries it uses; the demand. The program's module path and location are not in it: two programs of a workspace with the same demand share one entry.

**Relocation.** `gokt-relocate` (Go, standard library only, source in the driver's resources) is built on first use with the `go` on the PATH into `<cache>/tools/relocate-<hash of source and go>/` (about a second, once per workspace and Go). It parses each Go file with `go/parser`, rewrites import paths `gokt-library.invalid/…` to `<module>/gen/…` and rebuilds the import block as the printer groups it (a dotless module path groups with the standard library, Q916), rewrites `//line` and `/*line*/` comments `@gokt-library/<path>` to A's rule (relative to the Go file when the library lies below the program root, else absolute), refuses a placeholder anywhere else, formats with `go/format` and writes only changed files. Its tests are table-driven Go tests next to it.

**Library-to-library.** A library is compiled against the headers of the libraries in its own `gokt.yaml` `dependencies:` (transitively), in topological order (a cycle is an error). Under A every library saw every other; now a library using one it does not list is an unresolved reference, and its use of another library's `internal` is reported as a program's is (rule 5). Each entry records its demand on the libraries it uses; it joins the program's. A library compile that fails only because a used library's entry lacks a helper it demands (its own map key of the other library's data class) adds that demand and starts the next round, so the used library is compiled again with it (`LibraryBuildTest`); the round limit is `2 × libraries + 3`.

**Output differences from A** (documented in `docs/dialect.md`): the library's Go is library mode's (P-198d rule 7: guards and nil prologues for every reachable class, not only the ones the program hands to Go); the program's Go against a library-mode header has the matching `rt.OrEmpty` reads (P-198c); Q908's scope differences; Q917's const form. genki `app/`: the 704 changed lines of `gen/` between A and B' are all of these kinds (nil prologues, `rt.OrEmpty` / `rt.OrEmptyMap`, `AGENT_USAGE`); `go vet` is clean.

**Parity status for P-198f** (as P-198e left it; resolved in "Amended in P-198f" below). A library with `@file:GoBuild` files is refused (`a library header of a project with @file:GoBuild files is not supported yet (P-198f)`, as P-198b left it): such a project built under A and fails now, so P-198f is needed before a release. `@GoEmbed` and resources of a library are resolved inside its compile as under A (e2e `library_embed`, `DependenciesTest`: a module library's resources, the error naming the dependency). `module:` libraries take the same path (`DependenciesTest`: fetched, compiled, resources), their entries keyed like a `path:` library's. `gokt export` still compiles library sources with the project (A, Q934).

**Measured gain (P-198e, 2026-12-19, genki `app/`, frozen copy of P-198a).** A = a CLI built from master `624c620f` (the library compiled with the program); B' hit = this ticket, a program-only change (one comment toggled in `AgentCmd.kt`, as for A); B' miss = `--no-cache` (the library compiled again). Cold: `GOKT_SERVE=off gokt-jvm build`, one JVM per build, 8 rounds; warm: the native `gokt build` through its own `gokt serve` daemon per variant, 3 warm-up rounds, then 12. Order rotated per round (A H M, H M A, M A H), each build after a quiet check of the other agents' trees; wall time of the whole command, seconds:

| | A | B' hit | B' miss | A − hit (paired) | A − miss (paired) |
|---|---|---|---|---|---|
| cold, median | 14.63 | 12.14 | 18.93 | **2.54** (IQR 2.24..2.71, n=7) | −4.20 (IQR −4.33..−3.93) |
| cold, IQR / min..max | 14.45..15.34 / 14.30..23.30 | 11.98..12.56 / 11.78..14.38 | 18.76..18.98 / 18.61..19.86 | min..max 1.67..11.06 | |
| warm, median | 7.46 | 5.86 | 10.67 | **1.58** (IQR 1.32..2.49, n=12) | −3.45 (IQR −3.54..−2.88) |
| warm, IQR / min..max | 7.12..8.43 / 6.99..8.74 | 5.79..5.93 / 5.73..6.25 | 10.59..10.74 / 10.44..17.82 | min..max 1.09..2.69 | |

(Cold A has one disturbed round, 23.3 s, another agent's build started during it; the paired median is robust to it. Warm A was still getting faster over the 12 rounds, 8.7 to 7.0 s; over the last six rounds the gain is 1.2 to 1.4 s.) Inside the B' hit: the library part (stub closure, keys, reading the entry) is 40 ms cold / 10 ms warm, the program's compile against the header 10.1 s cold / 4.2 s warm, the relocating copy of the library's Go (84 files) 0.27 s. A miss pays the library compile alone (11.2 s cold, 4.8 s warm) and then the program (5.7 s cold, the JVM already warm; 4.1 s warm): two compiles cost 3.5 to 4.2 s more than A's one. `gokt-relocate` is built once per Go install and workspace: 0.12 s with a warm Go build cache, 2.9 s with an empty one. So: **a build after a program-only change is 2.5 s (17 %) faster cold and 1.6 s (21 %) faster warm**, close to P-198a's estimate (3.5 s / 1.7 s); a build after a library change is 3.5 to 4.2 s slower than A (Q936). genki's `app/` has no demand on its library, so its first build compiles the library once.

## Amended in P-198f (2026-12-19): parity with A

Everything a library could do under A works through the header and the cache. P-198f decided four points and checked a fifth.

**`@file:GoBuild` (P-126, ADR-0042; Q931).** Option chosen: **one header file per source, carrying the source's `@file:GoBuild`**. The alternative, one header with the declarations of every variant, is impossible in general: two variants may declare the same name with different shapes (`class Conn(dsn)` and `class Conn(dsn, pool = 8)`), and no single Kotlin file holds both. The rules:

```mermaid
flowchart LR
  L["library sources<br/>(some with @file:GoBuild)"] --> S1["library compile:<br/>one pass per selection<br/>(ADR-0042 #2)"]
  S1 --> G["Go of each source from the first pass that has it<br/>(//go:build kept)"]
  S1 --> H["header of each source from that same pass<br/>(@file:GoBuild kept by the cut)"]
  H --> P["program compile: selections over<br/>program sources + header files"]
  P --> PG["program Go<br/>(first pass that has the file)"]
  G --> R["gokt-relocate: go/format keeps //go:build"]
```

1. **Library side.** `Driver.compileLibrary` runs the selections as for a program. In a pass, a header is written only for the sources whose Go that pass writes (`writeHeader` with the pass's `emit` set), so the Go names a header records are those of the Go that exists. The cut keeps the file annotations, so the header of a constrained source starts with its `@file:GoBuild`. `CompileResult.headerFiles` collects every pass's files in source order.
2. **Program side.** `Driver.compile` with `libraryHeaders` reads the constraints of the program's sources **and of the header files** (`BuildTags.read`, as under A, where the library's sources were among the program's) and enumerates the selections over both. Each pass compiles the program files of a selection against the header files of the same selection. The tags are the same as under A, so the selections and the pass that writes each program file are the same, and so is the program's Go (golden `header_go_build`, driver test `LibraryParityTest`: byte-identical `gen/`, program and library, against A's).
3. **Demand.** A key may name a declaration of one variant (the key struct of a class only `!cgo` has, the default of a parameter only `cgo` has). In a multi-pass library compile, `LibraryMode(selection = true)` keeps the problems of a key in `unserved` instead of reporting them; the driver reports the keys that **no** pass served, with the first pass's message (golden `library_mode_go_build_unknown`). A served key's helper is made in the passes that have its declaration and written with the file's Go, in the first of them (golden `library_mode_go_build`). The program's demands of all passes are merged, as P-198e already did.
4. **Copy.** `gokt-relocate` formats with `go/format`, which keeps `//go:build` lines; nothing changed there (e2e `library_build_tags`: `CGO_ENABLED=0` / `=1`, `GOOS=windows`).
5. **Limit, same as A.** A file without a constraint gets its Go and its header from the first pass. If its Go names or written-out types depend on the selection (a clash that only one variant has), the other variants see the first pass's names, as the Go of A's first pass did (ADR-0042 #5, "code that uses them is checked in every selection"). B' is consistent in itself here: a program pass uses the header names of exactly the Go that is written.
6. **Difference from A.** `.gokt-marks` of a library lists the `internal` / `protected` exports of every pass; A's file was the last pass's (ADR-0042 #5).

**`@GoEmbed` and resources (P-175).** These were already resolved inside the library's compile, against its own `src/main/resources`, and copied with the entry's other files. Added: e2e `library_embed_tests`, where a program's test build (`gokt test`) uses a library's embedded string and directory.

**`internal` of a dependency (rule 5).** The error is `LibraryBoundary`'s, unchanged, and fires on the header's declarations at the program's offsets. `LibraryParityTest` compiles one program both ways and requires the same error lines: text, `file.kt:line:col`, order and the `@GoBuild` selection note. It covers calls, a constructor, a property, an enum entry, an annotation, a type argument, a callable reference, and an `internal` of one variant. Warnings were different. The program's analysis of a header repeated a warning in a library `inline` body or default, at the header's path in the cache and with the header's line (`build/gokt/cache/libs/<sha>/header/...: warning: 'fun old()' is deprecated`). The library's compile already reports that warning at its source. The frontend now drops non-error diagnostics of header files (`Session.collect`), so the warning appears once, as under A. An **error** in a header file still names the header. That happens only when the library's compile and its header disagree, which is an internal inconsistency such as a demanded helper whose name the header lacks after the demand settled. Mapping such a position back to the library source needs a line map of the cut (Q965).

**`module:` libraries.** The library compile writes only below the cache (`tmp-*` renamed to the entry: Go, header, resources). `DependenciesTest` takes a snapshot of the module directory from the read-only Go module cache (paths, sizes, times), builds with and without `--no-cache`, and requires the snapshot unchanged. The headers live in the program's cache, constrained files keep `//go:build`, and `//line` paths are absolute (A's rule: the module lies outside the program's root).

**`gokt export` stays on A (Q934, decided).** The export compiles a library project once per export, so the cache saves little. And its contract differs from library mode in two ways. `--export-check` (ADR-0030 #3) checks the exported Go names of every compiled file, so the names of the library's packages in the exported tree are a promise too; library mode does not check them, and a cached entry would need export mode as a key part. Also, the exported tree's import paths have no `gen/` (`exportTarget`), while the relocation writes `<module>/gen/...`. Moving export to the cache would need an export variant of library mode and of the relocation for no measurable gain. Export keeps `libraryFiles` (A), with A's `internal` boundary. This is recorded in `docs/dialect.md` ("How a library is built").

**e2e on genki** (a fresh copy of P-198e's B' genki at `/tmp/p198f/genki`, this tree's `gokt-jvm` and native `gokt`, `GOKT_SERVE=off`): `gokt build` in `app/` exit 0; `gen/` byte-identical to P-198e's B' build except for the copy's directory in the absolute `//line` paths. `go vet ./gen/genki/...` (the library) is clean. `go vet ./gen/...` reports two `lostcancel` findings in the program's own `Local.kt` (a `return` before `cancelRun()`); A's `Local.go` is byte-identical, so they are genki's and not B''s. `gokt test` exit 0, and `--no-cache` writes a byte-identical `gen/`.

## Amended in P-654 (2026-12-27): a fifth kind of demand, the start of a companion

A lazy companion (an initialiser that runs code, P-09: `lClassInit.Run(initLCompanion)`) that the program reads as a value (`take(L)`) or as a statement (`L`) must start in front of that read. The variable and the function are unexported in the library's package. The rules of "Amended for P-198" stay; the demand gets the kind `companionStarts`:

- **Key** `lib.L`: the class of the companion by its role `type`, as for `keyStructs`. A class without a companion that runs code is an error (rule 4 of P-198d).
- **Go** `func StartLCompanion() { lClassInit.Run(initLCompanion) }` in the package of the class, after `initLCompanion`, only when another Go package starts the companion (no dead code). The name yields to every name of the source (clash rank 3, no warning) and is chosen whether or not the function is made, so names do not depend on the demand. It is marked `internal` for `gokt api-dump`.
- **Header** role `start=StartLCompanion` on the companion, only when the function was made. Whether a companion is lazy the header said before: the role `clinit`. A companion without it is inert, and the program writes no start.
- **When it is known.** The program finds the start while it writes its Go (`IrToGo.companionStarts`), after the scan for the other four kinds; so a level of a dependency chain may need two rounds, and `LibraryBuild` allows `3 n + 4`.
- The same function serves the packages of one project, its external tests and the selections of `@file:GoBuild` files (`VariantDemand.companionStarts`).

Rejected: exporting `lClassInit` and `initLCompanion` of every lazy companion (Go names that nothing uses, in every library); starting the companion in the methods of its value (`LCompanion.Name()`): that is what was wrong, too late.

## Amended in P-693 (2026-12-27): the header says which types may hide a `toString` that does something

A program keeps Kotlin's order in a template around a `toString` that writes, prints or throws (`backend/lower/MemberEffects.kt`), and asks for that what the members of every class do. The class of a header has no bodies, and a private one is not in the header at all. So the library's compile records its own answers, per source file:

```kotlin
@file:gokotlin.internal.GoHeader
@file:gokotlin.internal.GoHeaderEffects("text.writes=kotlin.Any", "text.writes=lib.Loud", "text.writes=lib.Shape", "compare.writes=kotlin.Any")
```

- **Entry** `<member>.<effect>=<type>`: member `text` (`toString`, the `message` of an exception, `string()` of a Go interface) or `compare` (`equals`, `hashCode`, `compareTo`); effect `writes` (also prints), `fails` (may throw), `locals` (depends on a `var` of the function around an object or lambda). The types are the class and its supertypes, without the classes that the headers do not have (`Hidden` is recorded as `lib.Named` and `kotlin.Any`).
- Sorted, by the text of the types; the annotation is left out for a file without such a member, so most headers do not change.
- The program's own analysis starts from these entries. It adds the data classes of the headers (their properties are in the header).
- **The library's Go does not depend on the program** (rule 7 of P-198d): its templates take a value of the program behind `Any` as one whose `toString` does nothing. Under A (`gokt export`), where library and program are one compile, they know the program's classes. Rejected: treating every unknown type of a library as writing (a temporary in every library template with an `if`).

## Amended in P-712 and P-710 (2026-12-27): two more entries of the same annotation

- `null.equals=<type>` (P-712): a class of the library, or a supertype of one, has an `equals` that does something for null, or may answer `true` for it. A program that compares such a type with a null calls it.
- `flow.catches=<function>#<parameter>:swallows` and `:again` (P-710): the function catches an exception of an `emit` that it runs through that parameter (a collector, or a function value), and returns or emits again. `flow.catches=kept`: something in the file does so with a collector that an object keeps; `flow.catches=values`: a function value of the file does so. `flow.emits=<function>`: a member emits through a collector that its object keeps. A flow body of the program that uses such a function gets the check of `rt.CheckedEmit`.
- Sorted, and left out for a file without such a member, as before. The selections of `@file:GoBuild` files exchange the same entries (`VariantDemand.nullEquals`, `VariantDemand.catchingFunctions`).
- **The library's Go still does not depend on the program.** For `equals` that needs no record: the Go file of the class, in the program or in the library, imports `rt/nullequals`, whose `init` switches `rt.Equals` and the comparisons of collections for the whole program before any package variable of the program is set. So a comparison inside a precompiled library reaches a class of the program. What the library inlined into its own Go (a comparison with the literal null, the order of the operands of `contains`) stays as it was compiled.
- Rejected: a second set of runtime functions chosen at the call site (P-704 had `rt.EqualsWithNull`): every collection function would need a twin, and a library could not choose.
