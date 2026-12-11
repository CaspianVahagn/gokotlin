# 0013 · Go side-effect imports (`@GoBlankImport`), exported object types, plain named Go types

## Status

Accepted (owner decision 2026-12-02, P-14).

## Date

2026-12-02

## Context

P-14 (gin + `modernc.org/sqlite` e2e) found three dialect gaps that need a decision: a Go package imported only for its `init` (a `database/sql` driver) cannot be written in Kotlin; an `object` of another Kotlin package cannot be tested with `is` / `->` because its Go type is unexported (S3-03); and named Go types that are plain functions, maps or slices (`gin.HandlerFunc`, `gin.H`) were opaque classes that no Kotlin value could be assigned to.

## Decision

1. **`@file:GoBlankImport("path")`** (class `gokotlin.GoBlankImport`, `@Target(FILE)`, `@Repeatable`) is `import _ "path"` in the Go file generated from the Kotlin file. `path` is a string literal naming a package of the standard library or of a module in `go.mod`; `gokt build` checks it (`go list`) and reports `file.kt:line:col: error: @GoBlankImport("..."): not a Go package ...` otherwise. P-205: the check reads the annotations from the parsed file (`SourceNames.fileAnnotations`), every form the frontend accepts (`gokotlin.GoBlankImport`, `path =`, a raw string, `@file:[...]`, an import alias), at the annotation's position. The package is not bound. A path that the file also imports normally is not repeated. Rejected: an unused `import go.<path>.*` (Kotlin drops unused imports; a stub would be generated for nothing).
2. **Object types.** In a project with several Kotlin packages the Go type of a public `object` is exported as `<Name>Type` (`MissingType`; the value stays `Missing`), so another package can name it in `case *model.MissingType` (type switch of `is Obj` and `Obj ->` in `when`). Single-package output is unchanged (`missing`).
3. **Plain named Go types are Kotlin typealiases.** A named `func`, `map` or slice type whose underlying type maps without conversions, that is not generic and has no methods, or only Go-side hooks (`Marshal*`, `Unmarshal*`, `GoString`: encoders call them, the program does not), is `typealias HandlerFunc = (Context) -> Unit` / `typealias H = Map<String, Any?>`. The hooks are dropped from the stub with an `// omitted: methods of H ...` comment. A type with methods Kotlin could call (`http.Header.Get`, `http.HandlerFunc.ServeHTTP`) stays a class. A `nil` map result is not representable (the alias is not nullable). **Consequence (accepted, recorded in the stub comment, dialect.md and Q186):** a value built in Kotlin as an aliased type (`val h: H = mapOf(...)`) is a plain `map[string]any` at run time, so Go's encoders never call the dropped hooks on it: `c.XML(200, h)` with a Kotlin-built `gin.H` fails at run time (`MarshalXML` is what lets `encoding/xml` encode a map), and a named slice or map with a custom `MarshalJSON` / `MarshalText` serialises differently when Kotlin built it. A value that comes from Go keeps its dynamic named type and its hooks. JSON of `gin.H` is unaffected. Follow-up: Q186 (**amended by [ADR-0018](0018-go-named-type-aliases-and-interface-supertypes.md): a value whose declared type is the alias is converted to the named Go type where it is passed as an `any`, so the hooks work for `val h: H = ...; c.XML(200, h)`**).
4. **`Comparable<*>` is `any`** in the backend type mapping: Kotlin infers it (with `Serializable`, which the gokotlin stdlib lacks) for mixed `mapOf("a" to "x", "n" to 1)` / `listOf("a", 1)`.

## Consequences

The alias drops run-time behaviour for Kotlin-built values (item 3: `c.XML` of a Kotlin-built `gin.H` fails; values from Go keep their hooks); Q186 tracks keeping the named Go type at construction. `docs/dialect.md` documents all four. Golden cases `blank_import`, `mixed_map_literal`, `CliTest` (blank import, cross-package object), `StubGeneratorTest`. Nested classes and `object X : SealedClass()` remain open (P-15, P-16).
