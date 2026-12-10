# 0041 · Embedded resource files: `@GoEmbed` and `src/main/resources/`

## Status

Accepted (P-117, owner request 2026-12-07)

## Date

2026-12-07

## Context

A Go program ships files inside its binary with `//go:embed`. gokotlin had no way to do that: the files the launcher needs for `gokt init` were turned into a 100 KB Kotlin file of base64 chunks (`launcher/src/main/kotlin/Resources.kt`), which reads like obfuscated code and cannot be reviewed. Kotlin has no counterpart in its language (the JVM reads resources with `ClassLoader.getResource`, which Go does not have), so the feature has to be a dialect rule that maps onto the Go directive one to one.

Go's rules that shape the design: the directive sits directly above a package-level `var` of type `string`, `[]byte` or `embed.FS`; the patterns are relative to the directory of the Go file; they must not contain `..` and may not name files outside the package directory tree; names that start with `.` or `_` are left out of a directory unless the pattern has the prefix `all:`; a pattern that matches nothing is a compile error; a blank import of `embed` is needed for `string` and `[]byte`.

## Decision

1. **An annotation, not a convention.** `@GoEmbed("pattern", ...)` on a top-level `val` of type `String`, `ByteArray` or `go.embed.FS` is the directive `//go:embed pattern ...` on the package-level variable. A naming convention (every file of a folder is embedded) would have to invent which variable holds what and would embed files nobody asked for. The annotation says the file, the type says the form.
2. **The initializer is the placeholder `embedded()`.** Kotlin requires an initializer for a `val`, Go has none for an embed variable. `@GoEmbed("a.txt") val a: String = embedded()` is the one accepted form (`gokotlin.embedded<T>()`, declared next to the annotation in `stdlib/src/gokotlin/GoEmbed.kt`, never called, no Go emitted for it). Any other initializer is an error, so a user cannot think that `= "default"` is a fallback. `lateinit`, `var`, `const`, `by`, a custom getter, a nullable type, a member or local property are errors.
3. **Where it lives.** The annotation is in package `gokotlin` (`stdlib/src/gokotlin/GoEmbed.kt`) like `@GoTag` and `@GoBlankImport`: the stdlib is compiled with the program and the backend reads it by its name (`IrToGo.embedVariable`). It is a user-facing annotation, not an intrinsic.
4. **Go types.** `String` is `var x string`. `ByteArray` is a Go `[]int8` in gokotlin, which the directive does not accept: the compiler writes `var _embed_x []byte` with the directive and `var x = rt.Int8s(_embed_x)` (the same memory, as for every Go call that returns `[]byte`). A `go.embed.FS` is a pointer in gokotlin (the stub convention for structs): `var _embed_x embed.FS` with the directive and `var x = &_embed_x`. A `String` or `ByteArray` file adds `import _ "embed"`; an FS uses the `embed` package as a type. The Go ordering of package initialization by dependency makes the two variables safe in any order.
5. **Path resolution.** Patterns are relative to `src/main/resources/` of the project (the Kotlin and Gradle convention, a convention and not a `gokt.yaml` key: `ProjectConfig.RESOURCES`). The rules are Go's: `*`, `?`, `[a-z]`, a directory is its whole tree without the names that start with `.` or `_`, `all:` keeps them. A pattern that is absolute, has an empty, `.` or `..` element, or matches no file is an error at the annotation (`file.kt:line:col: error: ...`). Because Go compiles every `.go` file next to the generated code, a matched file that ends in `.go` is an error too. A `String` or `ByteArray` pattern list must match exactly one file.
6. **Where the files go in `gen/`.** The driver copies the matched files, with their relative path, into the directory of the Go package of the Kotlin file that declares the property (`gen/cmd/app/` for the program, `gen/<package path>/` for another package; for `gokt export` the directory of the exported package). Go requires the files below the package directory, with no `..`; the copy is what makes `go build`, `go install` and a module download embed them, and it lives in the tracked output, so the generated module is self-contained like the Go files. Sorted order, `REPLACE_EXISTING`; `gen/` is deleted before every build, so a removed resource does not stay behind.
7. **Build digest.** `src/main/resources` is an input of the build digest of `gokt build` (path and content of every file, `resources` part, format 4) and of the Gradle tasks (`resources` of `GoktCommandTask`, relative path sensitivity, cacheable and configuration-cache safe). The IDE gets the directory as a resources root of the main source set.
8. **No helper API in the stdlib.** The raw `go.embed.FS` stub is enough: `fs.readFile(name)` is a `List<Byte>` (`.toByteArray().decodeToString()` for text), `fs.readDir(dir)` the entries. A wrapper (`readText`, `walk`) would be new API surface for little gain and can come later as an extension (ADR-0038) without changing this decision.

## Consequences

- A project without `@GoEmbed` is unchanged; the digest format changes once (every project rebuilds once).
- `docs/dialect.md` and the docs site (`guide/embedding-files`, `reference/agents.md`) describe the feature.
- Resources of dependencies or other modules are not embedded (out of scope), and there is no `getResource`. (Amended by P-175: a gokotlin library of `dependencies:` brings its own `src/main/resources`, see ADR-0045 "Amended in P-175"; resources of Go modules are still not embedded.)
- The launcher migration (`Resources.kt` to `@GoEmbed`) is P-118.
- A pattern shared by two `@GoEmbed` in the same package that differ in `all:` is resolved by Go, not by the copy: the copy holds the union of the files, Go applies its own hidden-file rule to the directory.

## Alternatives considered

- A `resource("path")` function that reads at run time from the working directory: not a single binary, not the Go way.
- Generating the base64 table (today's launcher): not reviewable, doubles the size of the source and a diff of the resource is a diff of encoded text.
- Copying the resources into one `gen/resources/` directory: Go forbids `..` and the embed variable belongs to the package of its file, so every package needs its own copy.
- `@GoEmbed` with a property that has no initializer through `external` or `lateinit`: neither is allowed on a `val` of these types in the dialect, and the placeholder keeps plain Kotlin tooling (IDE, frontend) working.
