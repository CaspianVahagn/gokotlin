# 0038 · `stdlib/ext`: compiler-shipped extension sources

## Status

Accepted (P-98, 2026-12-06)

## Date

2026-12-06

## Context

P-98 adds a ktor-style DSL over `net/http` (`import gokotlin.http.*`). It is written in Kotlin against the binding stubs of the Go packages (`go.net.http`, `go.crypto.tls`, `go.time`). `stdlib/src` cannot hold it: the stdlib is analysed alone and before any project (`:stdlib:checkStdlib`, ADR-0001, ADR-0032), and the stubs exist only after `gokt-bind` ran for a project (ADR-0009). A DSL that sits in the stdlib would not compile there.

## Decision

1. **A second source tree, `stdlib/ext/<name>/*.kt`.** The extension `<name>` is the Kotlin package `gokotlin.<name>`. It is packaged like the stdlib (`syncExtResources`: classpath resources `gokotlin-ext/` plus `index.txt`, loaded by `ExtSources`) and versioned with the compiler. It is not part of the stdlib-mode analysis and costs nothing for a program that does not use it.
2. **When it is added.** `GoBindings.stubsFor` scans the sources of the program for `gokotlin.<name>` (an `import` or a qualified name, `ExtSources.usedBy`; since P-200 read from the parsed source, `SourceNames`, so a comment or string does not select an extension). For every extension found it adds the Go packages of the extension to the bound packages and writes the extension files next to the stubs, below `<bindings>/gokotlin-ext/<name>/`, and returns them with the stubs. Every caller (the CLI, the golden runner, the IDE's `gokt stubs`) already hands the stubs to the frontend, so the extension is analysed with the program, gets no Go emitted (it is a stub source, not a user source), and the IDE sees it where it sees the stubs. A program without the import binds exactly what it did before and its output is unchanged.
3. **The mapping extension to Go packages** is the header of the extension file, `// gokt-ext-go: net/http crypto/tls time io encoding/json`, read by `ExtSources.goPackagesOf`. It is the only place; the scanner does not know any package. Listing the packages also makes the extension work with `bind.transitive: false`.
4. **All-inline rule.** Every top-level declaration of an extension is `inline` (a function, or an `inline val` with a getter). A plain function, class or object would emit Go of its own into the user's package. `ExtSources.notInline` checks it and `:stdlib:checkStdlibExt` fails on a violation. The inlined body is then part of the caller: a block becomes assignments on a local, a route a single `HandleFunc` call. A lambda that is a `noinline` parameter of an extension function and is passed on once is spliced in as the func literal at that use (`ReturnableBlocks`), so `get("/x") { w, r -> }` is `mux.HandleFunc("GET /x", func(w, r) {...})` with no temporary.
5. **Verification.** `:stdlib:checkStdlibExt` (`StdlibExtCheckTest`) binds the Go packages of every extension, analyses a program that imports it, and requires zero errors. It is part of `./gradlew build` (through `check`). `stdlib/ext` is an input of the golden, e2e and interop tasks. The build digest of `gokt build` needs no change: it fingerprints the jars of the compiler class path, which contain the extension resources.
6. **How a configuration block maps onto the stub.** The receiver of the server block is the bound `go.net.http.Server` itself, so every Go field is a property that the stub already has (and a field of a later Go version appears without a DSL change). The DSL adds blocks only for the pointer-to-struct fields (`routes`, `tlsConfig`, `http2`, `protocols`): each allocates the struct, configures it and stores the pointer. A route function is a `ServeMux` extension that calls `handleFunc("METHOD pattern", h)` (Go 1.22 method patterns; `GET` also matches `HEAD`).
7. **Names.** The DSL returns `go.time.Duration` for `Int.seconds` and the like (`time.Second * 5`, P-64) and lives in `gokotlin.http`, so it cannot clash with a later `kotlin.time` port (Q263): an explicit import resolves it.

## Consequences

- A conversion that the DSL needed from the stubs: a named Go function type with methods (`http.HandlerFunc`) gets a constructor `HandlerFunc(f)` (`@GoName(recv = "convert")`, the Go conversion `http.HandlerFunc(f)`), so `Server.use { w, r, next -> }` can set `handler = HandlerFunc { w, r -> mw(w, r, next) }` (a `Handler`) without a Kotlin class that implements `Handler`. Only for function types without `error` result, slice or map values and type parameters.
- The stub names the Go field `HTTP2` `httP2`; the block is `http2 { }` and writes that property.
- A new extension is a directory under `stdlib/ext`, a `gokt-ext-go` header and an entry in `docs/dialect.md`.
- The extension sources are written to `<bindings>/gokotlin-ext/` on every `gokt stubs` / build; the directory is rewritten, not merged, so an import that was removed disappears at the next run.

## Alternatives considered

- Put the DSL in `stdlib/src`: it would need the stubs of a project in stdlib mode (see Context).
- Generate the DSL as Kotlin text in the driver: no tooling support, no syntax check at build time of the compiler.
- A third `FrontendOptions` category next to stubs: not needed. Stub sources already are analysed and produce no Go, and inline bodies of them are inlined at call sites like the stdlib's.
- A Kotlin class that implements `Handler` for the middleware: it would emit a Go type into every program that imports the DSL, against the all-inline rule.

## Amended in P-162 (2026-12-10)

Decision 7 is narrowed: a name is declared by **one** extension only. `Int.seconds` and the other durations moved out of `gokotlin.http` into `gokotlin.concurrent` (ADR-0039 amendment), because `import gokotlin.http.*` and `import gokotlin.concurrent.*` in one file made `5.seconds` ambiguous (GK-030) and Kotlin cannot re-export a declaration of another package. An extension may not repeat a top-level name of another extension or a top-level function of its Go stubs with the same parameter types; `StdlibExtCheckTest` checks both. An extension still cannot depend on another one (an extension is added only for the `gokotlin.<name>` that the program names); a program that uses the http DSL with timeouts imports `gokotlin.concurrent.seconds` itself.

## Amended in P-220 (2026-12-11)

An extension file is analysed twice: by gokt (the Wasm-style frontend of ADR-0001, where `external class` is valid) and, as a source root below `<bindings>/gokotlin-ext/`, by the IDE and `-PideProbe` as Kotlin/JVM (ADR-0010), where it is not. A file that declares a hand-written stub type (`external class Group` in `gokotlin.concurrent`) therefore carries `WRONG_MODIFIER_TARGET` in its `@file:Suppress`, like the generated binding stubs (ADR-0010 decision 5); before P-220 every project that imported `gokotlin.concurrent` had the IDE error `Modifier 'external' is not applicable to 'class'` at that line. The suppression changes nothing in gokt's analysis or output (the golden and e2e cases of both extensions are unchanged). The IDE-facing copy stays the shipped file itself (no rewritten copy for the IDE): the IDE and the compiler see the same text. Checked by the TestKit test of P-189, whose library imports every extension of `stdlib/ext` and runs the probe with zero `e: file:` lines.

## Amended in P-237 (2026-12-11)

`gokotlin.http` gets the request-side counterparts of `ResponseWriter.json` (GK-063). Like the rest of the DSL, both are inline and emit no Go of their own.

- `Request.json(target, maxBytes = 1 shl 20)` is `json.Unmarshal(io.ReadAll(http.MaxBytesReader(nil, r.Body, maxBytes)), target)` and returns `target`.
- `Request.query(name)` is `r.URL.Query().Get(name)` when `Has(name)`, else `null`.

The ticket asked for `r.json<T>(maxBytes)` decoding into a fresh `T()`. Kotlin cannot construct a `T` from a reified type parameter. Decoding into a nil `*T` would let Go allocate a zero struct, which skips the Kotlin defaults and can leave a non-null class property nil. So the caller passes the fresh object: `r.json(Order())`. `MaxBytesReader` gets no `ResponseWriter`, which Go allows (the writer is only told to close the connection). `Request.URL` is non-null through the built-in `bind.nonNull` field `net/http.Request.URL` (P-236, ADR-0048 amendment). Test: e2e `http_dsl` `TestRequestHelpers`.
