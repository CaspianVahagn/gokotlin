// gokt-ext-go: net/http crypto/tls time io encoding/json
//
// P-98 (ADR-0038): the net/http DSL. A compiler-shipped extension source: analysed next to the binding stubs of the Go packages above when a program
// imports `gokotlin.http`, and every declaration is `inline`, so it emits no Go of its own: a block becomes field assignments on a local, a route
// becomes one `HandleFunc` call. The receiver of the server block is the bound `go.net.http.Server`, so every field of the Go struct is a property.
@file:Suppress("NOTHING_TO_INLINE")

package gokotlin.http

import go.net.http.*

// ---- server

/** A configured server that is not started (for `shutdown`, httptest, or starting it yourself). [addr] may also be set inside the block. */
inline fun server(addr: String = "", configure: Server.() -> Unit): Server {
    val srv = Server()
    srv.addr = addr
    srv.configure()
    return srv
}

/** `server(addr, configure).listenAndServe()`: throws the `GoError` of the stub call. */
inline fun listenAndServe(addr: String, configure: Server.() -> Unit) {
    val srv = Server()
    srv.addr = addr
    srv.configure()
    srv.listenAndServe()
}

/** `server(addr, configure).listenAndServeTLS(certFile, keyFile)`. */
inline fun listenAndServeTLS(addr: String, certFile: String, keyFile: String, configure: Server.() -> Unit) {
    val srv = Server()
    srv.addr = addr
    srv.configure()
    srv.listenAndServeTLS(certFile, keyFile)
}

// ---- nested structs as blocks: each allocates the struct, configures it and stores the pointer

/** `http.NewServeMux()`, configured by [block] and set as this server's handler. */
inline fun Server.routes(block: ServeMux.() -> Unit): ServeMux {
    val mux = newServeMux()
    mux.block()
    handler = mux
    return mux
}

/** A `tls.Config`, configured by [block] and set as `tlsConfig`. */
inline fun Server.tlsConfig(block: go.crypto.tls.Config.() -> Unit) {
    val cfg = go.crypto.tls.Config()
    cfg.block()
    tlsConfig = cfg
}

/** An `http.HTTP2Config`, configured by [block] and set as `http2`. */
inline fun Server.http2(block: HTTP2Config.() -> Unit) {
    val cfg = HTTP2Config()
    cfg.block()
    httP2 = cfg // the stub names the Go field HTTP2 `httP2`
}

/** An `http.Protocols`, configured by [block] and set as `protocols`. */
inline fun Server.protocols(block: Protocols.() -> Unit) {
    val p = Protocols()
    p.block()
    protocols = p
}

// ---- middleware

/**
 * Wraps this server's current handler (Go's `func(next http.Handler) http.Handler`): `handler = HandlerFunc { w, r -> mw(w, r, previous) }`, `previous` is
 * `http.DefaultServeMux` when `handler` is null, as in Go. Write it after `routes { }`; several `use { }` wrap in order, the last one is the outermost.
 * The middleware continues with `next.serveHTTP(w, r)`.
 */
inline fun Server.use(noinline mw: (ResponseWriter, Request, Handler) -> Unit) {
    val next: Handler = handler ?: defaultServeMux!!
    handler = HandlerFunc { w, r -> mw(w, r, next) }
}

// ---- standalone mux

/** `http.NewServeMux()` configured by [block] (the overload of the stub's `newServeMux()` by its lambda parameter). */
inline fun newServeMux(block: ServeMux.() -> Unit): ServeMux {
    val mux = newServeMux()
    mux.block()
    return mux
}

// ---- routes: Go 1.22 method patterns, "GET /users/{id}" (GET also matches HEAD)

inline fun ServeMux.get(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc("GET $pattern", h)
inline fun ServeMux.post(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc("POST $pattern", h)
inline fun ServeMux.put(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc("PUT $pattern", h)
inline fun ServeMux.delete(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc("DELETE $pattern", h)
inline fun ServeMux.patch(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc("PATCH $pattern", h)
inline fun ServeMux.head(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc("HEAD $pattern", h)
inline fun ServeMux.options(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc("OPTIONS $pattern", h)

/** A route without a method prefix: [pattern] as Go reads it (it may carry a method or a host itself). */
inline fun ServeMux.any(pattern: String, noinline h: (ResponseWriter, Request) -> Unit) = handleFunc(pattern, h)

// `handle(pattern, handler)` is the stub's member of ServeMux: a sub-mux from `newServeMux { }` or any Handler is mounted with it

// ---- durations for the timeout fields: `readTimeout = 5.seconds` uses the durations of `gokotlin.concurrent` (`import gokotlin.concurrent.seconds` or
// `gokotlin.concurrent.*`). P-162 (GK-030): they are declared once, there; a copy here made `5.seconds` ambiguous when a program imported both packages.

// ---- answers

/** `WriteHeader(code)`. */
inline fun ResponseWriter.status(code: Int) = writeHeader(code)

/** Content-Type `text/plain; charset=utf-8`, the status [code], then [body]. */
inline fun ResponseWriter.text(body: String, code: Int = 200) {
    header().set("Content-Type", "text/plain; charset=utf-8")
    writeHeader(code)
    go.io.writeString(this, body)
}

/** Content-Type `application/json`, the status [code], then [value] encoded by `json.NewEncoder(w).Encode`. */
inline fun ResponseWriter.json(value: Any?, code: Int = 200) {
    header().set("Content-Type", "application/json")
    writeHeader(code)
    go.encoding.json.newEncoder(this).encode(value)
}

// ---- requests (P-237, GK-063): the counterparts of `ResponseWriter.json`

/**
 * Decodes the JSON body of this request into [target] and returns it: `json.Unmarshal(io.ReadAll(http.MaxBytesReader(nil, r.Body, maxBytes)), target)`. [target] is a fresh
 * object whose properties the JSON fills (`r.json(CreateUser())`, a `@GoTags("json")` class with `var` properties and defaults); a property that the JSON does not mention keeps
 * its value. A body longer than [maxBytes] throws the `GoError` of `*http.MaxBytesError` ("http: request body too large"), a body that is not JSON of that shape the `GoError` of
 * `encoding/json`. [maxBytes] is 1 MiB unless given.
 */
inline fun <T : Any> Request.json(target: T, maxBytes: Long = 1L shl 20): T {
    val data = go.io.readAll(maxBytesReader(null, body, maxBytes))
    go.encoding.json.unmarshal(data, target)
    return target
}

/** The first value of the query parameter [name] (`?limit=20`), `""` for `?limit=` or `?limit`, null when the URL has no such parameter (`url.Query().Has`). */
inline fun Request.query(name: String): String? {
    val q = url.query()
    return if (q.has(name)) q.get(name) else null
}
