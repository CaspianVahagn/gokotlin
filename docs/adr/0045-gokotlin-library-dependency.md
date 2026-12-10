# 0045 · gokotlin library dependency: source dependency now, header linking later

## Status

Accepted (owner 2026-12-10)

## Date

2026-12-10

## Context

A gokotlin project cannot depend on another gokotlin project and keep its Kotlin API (genki finding GK-001, ticket P-145, review `docs/research/2026-12-genki-findings-review.md`).

- `gokt export` (ADR-0030) gives a consumer the **Go** API. A gokotlin consumer reads it through `gokt-bind`, so default arguments, receiver lambdas, exhaustive `when` over a sealed type and `inline` functions are lost (`inline` functions emit no Go at all).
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

1. **Key.** `gokt.yaml` gets a list `dependencies:`. An entry is either `path: <dir>` (a gokotlin project on disk, relative to the project, may be outside it) or `module: <go module path>@<version>` (a gokotlin project published as a Go module):
   ```yaml
   dependencies:
     - path: ../genki-dsl
     - module: github.com/example/genki-sentinel@v0.2.0
   ```
2. **What a library is.** A gokotlin project without `fun main`. Its sources are the `source` directory of its own `gokt.yaml`; its tests are not compiled or run by the app. A dependency with `fun main` is an error.
3. **Fetching.** `module:` entries are fetched with `go mod download -json <m>@<v>`: a gokt project has its `go.mod` at the root, so the module zip contains the Kotlin sources, and Go's proxy and checksum database verify them. Versions are resolved across the whole dependency graph with Go's minimal version selection (highest required version wins). `path:` entries are only honoured in the root project, like a Go `replace`; a `path:` entry inside a fetched library is an error.
4. **Compilation.** Dependency sources are analysed with the app's sources and generated like more packages of the app: Kotlin package `genki.dsl` is `gen/genki/dsl`, import path `<app module>/gen/genki/dsl`. Everything multi-package projects can do works across the dependency boundary.
5. **Rules at the boundary.**
   - Kotlin `internal` is module-scoped: an app source that uses an `internal` declaration of a dependency is an error at the use. A `@PublishedApi internal` declaration reached through an inlined body is allowed, as in Kotlin.
   - A Kotlin package declared in two of {app, each library} is an error that names both places.
   - A Go package that a library imports is bound for the app like one of the app's own imports; its module must be in the app's `go.mod` (gokt adds the library's `require` lines when it fetches the library).
   - `import go.<library module>...` of a module that is also a gokotlin dependency is an error with the hint to use its Kotlin API (two copies of the same types otherwise).
6. **Builds.** The build digest includes the dependency sources (`path:`) and the resolved versions (`module:`); a change in either rebuilds. The IDE model (`docs/ide.md`) gets the dependency sources as read-only source roots.
7. **Header linking later (B).** A later ADR may switch step 4 to "analyse only, call the library's own Go module". That needs export-mode names (ADR-0030: `@GoName` for suffixed names, `api.txt`), the library built with a compatible gokt version, and `@PublishedApi` / class-model helpers as exported Go. Rules 1-3, 5 and 6 stay as they are, so projects do not change.

To settle in P-145, not here: the exact `go.mod` handling of library requirements (`go get` vs. writing `require` lines), and whether a resolved version list is written to a lock file or is recomputed from `go.mod` / `go.sum`.

### Amendment: settled in P-145 (2026-12-10)

- **Go requirements of a library (`go get` vs. `require` lines).** gokt writes `require` lines, with `go mod edit -require=<module>@<version>` run in the project directory before the Go packages are bound (`Dependencies.syncGoMod`, called by `gokt build`, `bind` / `stubs` and `export`). A library's *direct* requirements are taken (not `// indirect` ones, not `rt`, whose version the project decides, and not another gokotlin library); for a module that two libraries or the project require, the highest version wins, and a module that the project already requires at that version or higher, or `replace`s, is left alone, so a second run changes nothing. `go get` was rejected: it resolves against the network and may upgrade modules the project pinned, while the library's own `go.mod` already names the version it was built with. `go.sum` is completed by the `go list -mod=mod` of the binder as for any other import, and the indirect requirements by the go command (`-mod=mod`, as for `gokt run`).
- **Lock file.** None. The versions come from `gokt.yaml` (the project's and the libraries') and MVS, recomputed on each build; the integrity of a `module:` library is the Go module cache's (`go.sum` and the checksum database through `go mod download`), and the resolved versions are part of the build digest. A `gokt.lock` can be added later without changing `gokt.yaml`.
- **`path:` inside a path library.** Rule 3 says `path:` entries are only honoured in the root project; they are an error inside a `path:` library too, not only inside a fetched one (a library under development lists its siblings in the application's `gokt.yaml`). A `path:` entry stands in for a module of the same Go module path in the graph, like a Go `replace`.
- **`@PublishedApi`.** `kotlin.PublishedApi` did not exist in the gokotlin stdlib, so the frontend rejected an `internal` function used by a public `inline` function ("Public-API inline function cannot access non-public-API function"); P-145 adds the annotation to `stdlib/src/kotlin/Annotation.kt`. The `internal` check runs on the IR of the project's own files before any lowering (`LibraryBoundary`), where the body of a library's `inline` function has not been copied into the project yet; that is why a `@PublishedApi` use through such a body is not reported. `internal` declarations are exported Go names, so the inlined body compiles in the project's package.
- **Not covered yet** (listed in `docs/dialect.md`): `bind.extra` and `build.tags` of a library are not merged into the project (its `src/main/resources` is, since P-175, see the amendment below); `//line` paths of a `module:` library are absolute (a `path:` library below the project root is relative).

## Consequences

- genki can split `genki.dsl` / `genki.sentinel` into a library project and keep receiver lambdas, default arguments, sealed types and `inline` functions.
- Every app compiles its libraries again. Acceptable at POC sizes; the warm compiler (ADR-0032) keeps it cheap in Gradle. B is the remedy if it becomes a problem.
- An app's `gen/` contains the library's packages. When the app itself is exported (ADR-0030), the library packages are part of its Go surface; that is noted in `docs/export.md`.
- `docs/dialect.md` (project layout) and the docs site project-layout / `gokt.yaml` pages describe the key and the boundary rules. The interim workaround (symlink or vendor) is mentioned until P-145 is done.
- New diagnostics: `internal` across a dependency, package collision, Go import of a gokotlin dependency, `fun main` in a library, `path:` inside a fetched library.

## Alternatives rejected

- **B (header linking) now.** One Go copy and faster app builds, but it turns export-mode naming, `@PublishedApi` declarations and the class-model helpers into a cross-module Go contract and needs a version check between the library's compiler and the app's. More work and more risk than genki needs; kept as the planned next step.
- **C (metadata, klib-like).** Serialised FIR/IR plus inline bodies is exactly the kind of Kotlin-internals use ADR-0001 keeps small, and it would break with each Kotlin release.
- **`gokt export` + `gokt-bind` (status quo).** Loses the Kotlin surface (see Context).
- **Several `source` directories, or allowing `..` in `source`.** Shares code but has no versioning, no `internal` boundary and no collision rule; it is the workaround, not the feature.
- **Library Go under `gen/_deps/<module>/...`.** Avoids package collisions, but adds a second layout rule and longer import paths; a collision is rare and is reported clearly instead.

## Amended in P-175 (2026-12-10): a library's resources go with its code (GK-039)

A `@GoEmbed` in a library's source resolves against the `src/main/resources` of that library (the directory of its `go.mod`; for a `module:` library the module in the Go module cache, whose zip holds the whole project tree), not against the consumer's. The matched files are copied below the library package's directory in the consumer's `gen/` (`gen/store/migrations/...`), as ADR-0041 #6 does for the project's own packages, because Go embeds only files in or below the package directory; `gokt export` follows the same rule. One Kotlin package belongs to one project (rule 5), so one Go package directory takes files from one resources directory. The resources of a `path:` library are part of the build digest of `gokt build` and of the `dependencySources` inputs of the Gradle tasks; a `module:` library is its resolved version, as for its sources. A pattern that matches nothing names the library (`the dependency path: .. has no src/main/resources directory`).
