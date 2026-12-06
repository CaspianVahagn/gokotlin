# P-98 · Builtin `net/http` DSL: `listenAndServe(addr) { readTimeout = 5.seconds; routes { get(...) { w, r -> } } }`

| Field | Value |
|---|---|
| Stage / WP | post-POC (owner request 2026-12-06) |
| Depends on | — (S3-15 receiver lambdas, S5-04 stubs, S5-07 calls, P-60 binding by import, P-64 named integer types, P-65 function field writes: all done) |
| Route | scout |
| Spec | docs/dialect.md#lambdas-with-receiver-and-builders-s3-15, #go-binding-stubs-s5-04, #calling-go-s5-07; new ADR (below) |

## Goal
A small ktor-style DSL over the plain Go `net/http` package. It covers the whole `http.Server` configuration (timeouts, limits, TLS, HTTP/2, hooks) and routing with `ServeMux`. It ships with the compiler and compiles to the Go that a person would write by hand: `&http.Server{...}`, `http.NewServeMux()`, `mux.HandleFunc("GET /x", func(w, r) {...})`, `srv.ListenAndServe()`. It adds no runtime types and no router library.

## Owner decisions (2026-12-06)
1. **Handler shape: plain `(w, r)` lambda.** `get("/x") { w, r -> ... }` takes `go.net.http.ResponseWriter` and `Request` directly. There is no `call` wrapper and no per-request struct. A few inline helpers on `ResponseWriter` (`text`, `json`, `status`) cover the common answers.
2. **Inclusion: explicit import.** The DSL is the Kotlin package `gokotlin.http`. The user writes `import gokotlin.http.*`. A project without that import is not affected: no extra sources, no extra bindings.
3. **Location: `stdlib/ext/http/`.** The DSL is part of gokotlin's standard library (a stdlib of Go in DSL form) but lives in its own `ext/` tree, next to `stdlib/src/`, not inside it (see below).
4. **The outer block configures the server, with every option of `http.Server`.** Timeouts, limits, TLS and the rest are set in the trailing lambda, Kotlin config-DSL style. A nested struct (`tls.Config`, `HTTP2Config`, `Protocols`) gets its own trailing-lambda block. No option of the Go API is unreachable from the DSL.

## Why `stdlib/ext/` and not `stdlib/src/`
`stdlib/src/` is analysed in stdlib-compilation mode, alone (`:stdlib:checkStdlib`) and before any project. It cannot see the per-project binding stubs (`go.net.http` exists only after gokt-bind ran for that project, ADR-0009, ADR-0032). `stdlib/ext/<name>/` holds **compiler-shipped extension sources**:
- They are packaged with the stdlib (same resource sync, same versioning as the compiler).
- They are analysed as part of the user module, next to the stubs, and only when they are imported.
- They are not part of `syncStdlibResources`' `stdlib/src` index or of the stdlib-mode analysis.

That is a new mechanism, so it needs an ADR.

## Target API (names are part of the contract)
Naming (owner 2026-12-06): in the server block the routing block is `routes { }`, because the routes get the handlers. `handler { }` was rejected: it would sit next to the `handler` property of `Server` with another meaning. The standalone builder is `newServeMux { }`, after Go's `http.NewServeMux`.

```kotlin
package gokotlin.http

import go.net.http.*
import go.time.Duration

// ---- server: the receiver is the bound go.net.http.Server, so every Go field is a property
/** A configured server, not started: for Shutdown, httptest, or starting it yourself. addr may also be set inside the block. */
inline fun server(addr: String = "", configure: Server.() -> Unit): Server
/** server(addr, configure).listenAndServe(); throws GoError like the stub call. */
inline fun listenAndServe(addr: String, configure: Server.() -> Unit)
inline fun listenAndServeTLS(addr: String, certFile: String, keyFile: String, configure: Server.() -> Unit)

// ---- nested structs as blocks (each allocates the struct, configures it, stores the pointer)
inline fun Server.routes(routes: ServeMux.() -> Unit): ServeMux           // http.NewServeMux(), configured, set as this.handler
inline fun Server.tlsConfig(configure: go.crypto.tls.Config.() -> Unit)   // sets this.tlsConfig
inline fun Server.http2(configure: HTTP2Config.() -> Unit)                // sets this.http2
inline fun Server.protocols(configure: Protocols.() -> Unit)              // sets this.protocols

// ---- middleware: wraps the server's current handler (Go's func(next http.Handler) http.Handler)
/** handler = HandlerFunc { w, r -> mw(w, r, previous) }; previous is http.DefaultServeMux when handler is null, as in Go.
 *  Written after routes { }; several use { } wrap in order, the last one is the outermost. The middleware calls next.serveHTTP(w, r) to continue. */
inline fun Server.use(noinline mw: (w: ResponseWriter, r: Request, next: Handler) -> Unit)

// ---- standalone mux (tests, mounting a sub-mux with handle)
inline fun newServeMux(routes: ServeMux.() -> Unit): ServeMux   // overload of the stub's newServeMux() by its lambda parameter

// ---- routes: Go 1.22 method patterns, "GET /users/{id}"
inline fun ServeMux.get(pattern: String, noinline h: (ResponseWriter, Request) -> Unit)   // post, put, delete, patch, head, options likewise
inline fun ServeMux.any(pattern: String, noinline h: (ResponseWriter, Request) -> Unit)   // no method prefix
inline fun ServeMux.handle(pattern: String, h: Handler)

// ---- durations for the timeout fields
inline val Int.seconds: Duration        // time.Second * 5
inline val Int.milliseconds: Duration   // also minutes, microseconds; Long overloads

// ---- answers
inline fun ResponseWriter.status(code: Int)                        // WriteHeader
inline fun ResponseWriter.text(body: String, code: Int = 200)      // Content-Type text/plain; charset=utf-8
inline fun ResponseWriter.json(value: Any?, code: Int = 200)       // json.NewEncoder(w).Encode; Content-Type application/json
```
Plain fields are set directly in the block, because they are properties of the stub class `Server`. For Go 1.26 that is `readTimeout`, `readHeaderTimeout`, `writeTimeout`, `idleTimeout`, `maxHeaderBytes`, `maxHeaderValueCount`, `disableGeneralOptionsHandler`, `disableClientPriority` and `errorLog`. It includes the function fields `connState`, `baseContext` and `connContext` (lambdas, P-65), and `tlsNextProto`. A field added by a later Go version is picked up by the stub with no DSL change. The DSL only adds blocks for the pointer-to-struct fields and the route functions.

User code:
```kotlin
import gokotlin.http.*

fun main() = listenAndServe(":8080") {
    readHeaderTimeout = 2.seconds
    readTimeout = 5.seconds
    writeTimeout = 10.seconds
    idleTimeout = 60.seconds
    maxHeaderBytes = 1 shl 20
    tlsConfig { minVersion = VersionTLS13 }
    connState = { conn, state -> println("$state ${conn.remoteAddr()}") }
    routes {
        get("/users/{id}") { w, r -> w.text("user ${r.pathValue("id")}") }
        post("/users") { w, _ -> w.status(201) }
    }
}
```
Expected Go (shape, not byte-exact):
```go
func main() {
	srv := &http.Server{}
	srv.Addr = ":8080"
	srv.ReadHeaderTimeout = time.Second * 2
	srv.ReadTimeout = time.Second * 5
	srv.WriteTimeout = time.Second * 10
	srv.IdleTimeout = time.Second * 60
	srv.MaxHeaderBytes = 1 << 20
	tlsConfig := &tls.Config{}
	tlsConfig.MinVersion = tls.VersionTLS13
	srv.TLSConfig = tlsConfig
	srv.ConnState = func(conn net.Conn, state http.ConnState) { ... }
	mux := http.NewServeMux()
	mux.HandleFunc("GET /users/{id}", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.WriteHeader(200)
		io.WriteString(w, "user "+r.PathValue("id"))
	})
	mux.HandleFunc("POST /users", func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(201) })
	srv.Handler = mux
	if err := srv.ListenAndServe(); err != nil { ... }   // the usual GoError throw of a stub call
}
```

## Scope
- in: package `gokotlin.http` with the API above; every field of `http.Server` reachable from the block (the plain ones through the receiver, the struct pointers through blocks); `server` / `listenAndServe` / `listenAndServeTLS`; the driver mechanism that adds `stdlib/ext/<name>` sources and their Go packages (`net/http`, `time`, `io`, `encoding/json`, `crypto/tls`) when a source imports `gokotlin.<name>`; IDE visibility of the extension source (same place as the binding stubs, so IntelliJ resolves `import gokotlin.http.*`); golden and e2e tests; `docs/dialect.md` section; `stdlib/README.md` layout; ADR.
- in (owner 2026-12-06, for the e2e game): middleware `use { w, r, next -> }` on the server block.
- out: route groups / prefixes with `StripPrefix` (`route("/api") { ... }`), per-route middleware, a ktor-like `call` receiver (owner decision 1), graceful shutdown helpers (`server { }` returns the `Server`, so `srv.shutdown(ctx)` is the plain Go call), request body decoding helpers (`r.receive<T>()`), an `http.Client` DSL. Create follow-up tickets if wanted.

## Deliverables
- `stdlib/ext/http/Http.kt` (new): the DSL. Every declaration is `inline` (or an `inline val`), and a check rejects anything else, so an extension source emits no Go of its own (DoD 3: no dead code, no leftover calls).
- Resource packaging: `stdlib/ext/**` is copied into the frontend-bridge resources next to `gokotlin-stdlib/` (own index, e.g. `gokotlin-ext/index.txt`) and loaded from the classpath like `StdlibSources`.
- `compiler/driver`: detect `import gokotlin.<ext>` and qualified uses (next to `GoBindings.importedPackages`), add the extension's sources to the user module and its Go packages to the bind list. The mapping from extension to packages lives in one place, the extension's own header or the index, and is not hard-coded in the scanner.
- Verification task: `:stdlib:checkStdlibExt` (or part of `checkStdlib`) analyses each extension together with stubs of its Go packages, with zero errors; part of `./gradlew build`.
- `docs/adr/0038-stdlib-ext-sources.md` (new): why `stdlib/ext/` and not `stdlib/src/`, when sources are added, the all-inline rule, the extension -> Go packages mapping, versioning with the compiler, how the configuration blocks map onto the stub fields (receiver = stub class, blocks only for pointer structs).
- `tests/golden/http_dsl/` (new): the user code above, plus every route method, `any`, `handle` with a standalone `newServeMux { }`, `handler = newServeMux { }` assigned in the server block, `text` / `json` / `status`, `http2 { }` / `protocols { }`, `baseContext` / `connContext` lambdas, `listenAndServeTLS`, and `server { }` used without starting it.
- `tests/e2e/http_dsl/` (new): the tic-tac-toe server of the acceptance criteria. Kotlin `src/main/kotlin/Main.kt` exports `fun newServer(): Server`, built with `server { readTimeout = ...; routes { ... }; use { ... } }`, and `main` serves it. `server_test.go` runs `httptest.NewServer(game.NewServer().Handler)`, with table-driven steps of request, status and JSON body.
- `docs/dialect.md`: new section "net/http DSL (P-98)" with the API table and the Go it becomes.
- `stdlib/README.md`: layout entry for `stdlib/ext/`.
- `docs/ide.md`: one line if the IDE needs anything.

## Acceptance criteria
- [ ] **e2e tic-tac-toe (owner 2026-12-06)**, `tests/e2e/http_dsl`, written only with the DSL and `go.*` calls. It is a single game at a time, turn based, with its state in one Kotlin object guarded by a mutex (handlers run on several goroutines). API (JSON in and out):

  | Request | Answer |
  |---|---|
  | `POST /players` `{"x":"Ann","o":"Bob"}` | `201` + board; the game starts, X moves first. Names already set: `409` |
  | `GET /board` | `200` `{"x":"Ann","o":"Bob","cells":["","X",...9],"next":"O","winner":"","state":"playing"}`; `state` is `waiting` (no players), `playing`, `won` or `draw` |
  | `POST /turn` `{"mark":"X","cell":4}` | `200` + updated board. Errors: no players yet, not this mark's turn, or cell taken: `409`; cell outside 0..8 or mark not X/O: `400` |
  | `POST /reset` (empty body) | `200` + empty board, players cleared (`state: waiting`); everything starts again. A non-empty body: `400` |
  | any other method on these paths | `405` (from the mux method patterns) |

  - **Middleware:** a `use { w, r, next -> }` blocks every `POST` except `POST /reset` with `409` `{"error":"game over"}` once the state is `won` (or `draw`, which also ends the game). `GET /board` keeps working and shows the winner.
  - **The Go test plays these games:** a win by X in a row, a win by O on a diagonal, and a draw. In each, a `POST /turn` after the end is blocked by the middleware, and `POST /reset` with a body is `400`. Then `POST /reset` with an empty body clears the game, and a second game with new names plays to a win.
  - **It also checks** the error rows of the table, the `Content-Type: application/json` of the answers, and that `readTimeout` / `writeTimeout` / `maxHeaderBytes` set in the block are the values on the `*http.Server`.
  - Request bodies are decoded with the plain Go API (`json.NewDecoder(r.body).decode(...)` into a Kotlin data class with `@GoTag`, as in `tests/e2e/json`); a decoding helper stays out of scope.
- [ ] `import gokotlin.http.*` with the sample above builds with `gokt build`; `go vet` clean, `gofmt -l` empty.
- [ ] Every exported field of `http.Server` (Go 1.26) can be set inside the `listenAndServe` / `server` block, and the golden sets each one at least once. `TLSConfig`, `HTTP2` and `Protocols` are configured through their blocks; their own fields are the stub properties (`tls.Config` fields included).
- [ ] Inside the server block, `routes { }` creates a `ServeMux`, configures it and sets it as the server's handler. The top-level `newServeMux { }` returns a configured `ServeMux` and does not clash with the stub's `newServeMux()` when `go.net.http.*` is imported too. `handler = x` still takes any `Handler`. The golden covers all three, with no ambiguity.
- [ ] `5.seconds` is `time.Second * 5` in Go (P-64 multiplication), not a conversion of a nanosecond literal.
- [ ] The generated Go contains no function from `gokotlin.http`: all calls are inlined, and the handlers are Go func literals passed straight to `HandleFunc`. A block becomes straight-line field assignments on a local (`srv`, `tlsConfig`), with no closure.
- [ ] A literal pattern becomes one Go string literal (`"GET /users/{id}"`, not `"GET " + "/users/{id}"`). If constant folding after inlining does not give this, add a small folding step and note it in the ADR.
- [ ] Every generated statement inside a handler or a block maps (`//line`) to the user's `.kt` line; statements that come from the DSL body map to the call site (as inlined stdlib functions do).
- [ ] A project without `import gokotlin.http` compiles byte-identically to before (golden suite unchanged), and its bind list is unchanged.
- [ ] A user who imports `go.net.http.*` and `gokotlin.http.*` together gets no overload ambiguity (`listenAndServe(addr, handler)` vs `listenAndServe(addr) { }`): covered by the golden.
- [ ] Golden `http_dsl` and e2e `http_dsl` green; `./gradlew check` and `./gradlew e2eTest` green.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
- `use` needs a Kotlin lambda turned into an `http.HandlerFunc` (a named func type with methods, so a class in the stub). If the stub cannot construct a `HandlerFunc` from a lambda today, that is a blocking finding: add a Q row and a ticket for the conversion, do not work around it with a Kotlin class that implements `Handler` in the DSL (it would emit Go).
- Route methods use the method patterns of Go 1.22+ `ServeMux` (`"GET /x"`, `{name}` wildcards, `r.PathValue`); the minimum is Go 1.26 anyway (ADR-0034), so no router dependency is needed. `GET` also matches `HEAD` in Go; say so in the dialect section.
- The block receiver is the stub class `Server` itself, not a DSL-own builder. That is what makes "all options" hold without listing them, and it keeps the output a plain struct. If the stub's `Server` is `Server?` somewhere (`*T` mapping, S5-04), the DSL holds the non-null value from `Server()`.
- Types that `net/http`'s API names one level deep (`crypto/tls`, `time`, `net`, `log`, `context`) are bound transitively (P-19). The DSL also lists them as its Go packages, so it works with `bind.transitive: false`.
- `get` keeps `noinline` on the handler: it is a value passed to Go, not code to inline. Check that an inline function with a receiver lambda (`routes`, `newServeMux`, `tlsConfig`) inlines `apply`-style without a closure (dialect S2-01 / S3-15).
- Inside the stub, the `HandleFunc` callback parameter `*Request` is `Request` (non-null), per the S5-04 table; the DSL signature must match it exactly so that no adapter closure is generated.
- `w.text` writes the body with `io.WriteString` (or `fmt.Fprint`, Q168: a ResponseWriter is an io.Writer). Header first, then `WriteHeader`, then the body: Go ignores headers set after `WriteHeader`.
- `w.json` should encode with `json.NewEncoder(w).Encode(value)`. Kotlin classes encode the way `tests/e2e/json` shows (exported fields, `@GoTag`). An encode error is a GoError throw, as for any stub call.
- `Int.seconds` may later clash with a `kotlin.time` port (Q263: no `Duration` in coroutines yet). Name it in the ADR; the DSL versions return `go.time.Duration` and live in `gokotlin.http`, so an explicit import resolves a clash.
- Reuse: the import scan (`GoBindings.importedPackages`, the `IMPORT` regex) and the resource sync of `StdlibSources` (`syncStdlibResources`).
- Warm worker (ADR-0032 / P-49): the extension sources take part in `BuildDigest`, so editing the DSL in a dev build invalidates the cache.

## Completion note
- Date: 2026-12-06
- Summary: Compiler-shipped extension sources (`stdlib/ext/<name>/`, ADR-0038): `ExtSources` (frontend-bridge) loads them from resources (`syncExtResources`). The ext file's header `// gokt-ext-go: ...` names its Go packages. `GoBindings.stubsFor` detects `gokotlin.<name>` in the sources, binds those packages, and writes the ext next to the stubs (`<bindings>/gokotlin-ext/`), so every caller (CLI, golden runner, IDE stubs) gets it without change. `:stdlib:checkStdlibExt` (part of `check`) enforces the all-inline rule and analyses the ext with its stubs. The DSL is `stdlib/ext/http/Http.kt`: `server`, `listenAndServe`, `listenAndServeTLS`, `routes`, `tlsConfig`, `http2`, `protocols`, `use`, `newServeMux { }`, the route methods, `any`, `Int/Long.seconds/milliseconds/minutes/microseconds`, `status`/`text`/`json`. Two compiler changes: the stub generator gives a named Go func type with methods a conversion constructor (`HandlerFunc { w, r -> }` is `http.HandlerFunc(func...)`, `PackageStub.funcConversion`), and `ReturnableBlocks` splices a `noinline` lambda parameter into its single use as an argument of a Go function (handlers are func literals inside `HandleFunc`). Docs: dialect.md "net/http DSL (P-98)", stdlib/README.md, docs/ide.md.
- Deviations from ticket/spec: `handle(pattern, h)` is the stub's own `ServeMux` member, not a DSL function (a member shadows an extension). `tlsConfig { minVersion = VersionTLS13 }` needs `VersionTLS13.toUShort()` (Q429). `fun main` of the e2e app lives in its own package `app`, because a package with `main` is a Go `main` package and cannot be imported by the Go test. In the e2e game, input validation (400) comes before the game-state checks (409), and `Game.turn` also refuses moves after the end, so the middleware is proven by "players after the end is blocked".
- Findings / open questions added to docs/open-questions.md: Q429 (untyped Go constants are `Int`), Q430 (`rt.NotNil` around never-nil constructors), Q431 (lambda splice limited to Go callees), Q432 (`use` keeps the middleware in a temporary).
- Verification: `./gradlew --offline check e2eTest`: golden 308 passed (new: `http_dsl`, `http_dsl_server`, `http_dsl_smoke`), interop 9 passed, e2e 9 passed (new: `http_dsl`, tic-tac-toe under `go test -race`); `:stdlib:checkStdlibExt` green. IDE: `import gokotlin.http.*` resolves after regenerating the stubs with the Gradle task (owner, 2026-12-06; docs/ide.md step 4). Not tested: the Gradle plugin's TestKit suite (`./gradlew -p gradle-plugin check`).
