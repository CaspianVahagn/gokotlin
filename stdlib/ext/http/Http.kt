// gokt-ext-go: net/http crypto/tls time io encoding/json context strings bytes
//
// P-98 (ADR-0038): the net/http DSL. A compiler-shipped extension source: analysed next to the binding stubs of the Go packages above when a program
// imports `gokotlin.http`, and every declaration is `inline`, so it emits no Go of its own: a block becomes field assignments on a local, a route
// becomes one `HandleFunc` call. The receiver of the server block is the bound `go.net.http.Server`, so every field of the Go struct is a property.
@file:Suppress("WRONG_MODIFIER_TARGET", "NOTHING_TO_INLINE", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED", "NON_MEMBER_FUNCTION_NO_BODY")

package gokotlin.http

import go.context.Context
import go.net.http.*
import go.time.Duration
import gokotlin.GoName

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
    http2 = cfg // the stub names the Go field HTTP2 `http2` (P-431; it was `httP2`)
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

/**
 * Wraps this handler (P-319, Go's `func(next http.Handler) http.Handler` applied to it) and returns the wrapped `Handler`: `route(..).wrap { w, r, next -> ...; next.serveHTTP(w, r) }`.
 * [Server.use] is the same for the handler of a server; this is for a handler that is not in a server yet (a mux, `newServeMux { }`), and several `wrap { }` nest, the last one outermost.
 */
inline fun Handler.wrap(noinline mw: (ResponseWriter, Request, Handler) -> Unit): Handler {
    val next: Handler = this
    return HandlerFunc { w, r -> mw(w, r, next) }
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
 * `encoding/json`. [maxBytes] is 1 MiB unless given. Unlike `json.NewDecoder(r.Body).Decode(target)` it reads the whole body first: an empty body is `unexpected end of JSON input`
 * (the Decoder says `EOF`), and text after the first JSON value is an error (the Decoder stops after the first value).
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

// ---- client (P-292, spec 08 OQ2): `client { baseUrl = ..; timeout = .. }`, `get` / `post` / `postJson`, text or a JSON target

/**
 * The receiver of `client { }` (`httpc.HTTPClient`, a Go type because an extension emits no Go of its own): a [baseUrl] and a [timeout] around `net/http`. The zero value is
 * a usable client. The requests go through `http.DefaultTransport`, a `timeout` of 0 is none.
 */
@GoName(name = "HTTPClient", pkg = "github.com/CaspianVahagn/gokotlin/rt/httpc")
external class HttpClient {
    @GoName(recv = "zero")
    constructor()

    /** Joined to every path with exactly one `/` (`"http://h/"` + `"/users"`); a path that is itself an `http://` or `https://` URL is used as it is. */
    @GoName(name = "BaseURL")
    var baseUrl: String

    /** `http.Client.Timeout`: the limit of a whole exchange, reading the body included. */
    @GoName(name = "Timeout")
    var timeout: Duration

    /**
     * `Fetch(ctx, method, path, body, contentType)`: the body of the response of a 2xx status, read and closed by Go. Another status throws the `GoError` of an
     * `HTTPStatusError` (read it with [httpStatus]); a transport failure or a timeout throws the `GoError` of `net/http`.
     */
    @GoName(name = "Fetch", recv = "pointer", error = true, results = 1, returns = "bytes")
    fun fetch(ctx: Context, method: String, path: String, body: go.io.Reader?, contentType: String): ByteArray
}

/** The error of a response outside 200..299 (`httpc.HTTPStatusError`): reached through [httpStatus] and [httpBody]. */
@GoName(name = "HTTPStatusError", pkg = "github.com/CaspianVahagn/gokotlin/rt/httpc")
external class HttpStatusError {
    @GoName(name = "Status")
    var status: Int

    @GoName(name = "Body")
    var body: String
}

/** `http.Client` of `baseUrl` and `timeout`: `client { baseUrl = "https://api.example.com"; timeout = 5.seconds }`. */
inline fun client(configure: HttpClient.() -> Unit): HttpClient {
    val c = HttpClient()
    c.configure()
    return c
}

/** The status of the response that made this call fail (`e.err` is an `HTTPStatusError`), null for every other error (transport, timeout, invalid JSON). */
inline val GoError.httpStatus: Int? get() = (err as? HttpStatusError)?.status

/** The start of the body of the failing response (at most 4 KiB, trimmed), null for an error that is not a status error. */
inline val GoError.httpBody: String? get() = (err as? HttpStatusError)?.body

// ---- get

/** `GET` of [path] (joined to `baseUrl`): the body as text. A status outside 200..299 throws the `GoError` with [httpStatus]. */
inline fun HttpClient.get(path: String): String = fetch(go.context.background(), "GET", path, null, "").decodeToString()

/** ctx-form of [get]: the request ends with [ctx] (`ctx.withTimeout(..)` of `gokotlin.concurrent`). */
inline fun HttpClient.get(ctx: Context, path: String): String = fetch(ctx, "GET", path, null, "").decodeToString()

/** `GET` of [path] and `json.Unmarshal(body, target)`: [target] is a fresh object of a `@GoTags("json")` class with `var` properties; it is filled and returned (Kotlin defaults stay). */
inline fun <T : Any> HttpClient.get(path: String, target: T): T {
    go.encoding.json.unmarshal(fetch(go.context.background(), "GET", path, null, ""), target)
    return target
}

/** ctx-form of [get] with a target. */
inline fun <T : Any> HttpClient.get(ctx: Context, path: String, target: T): T {
    go.encoding.json.unmarshal(fetch(ctx, "GET", path, null, ""), target)
    return target
}

/** `GET` of [path] decoded into a map: the decoded map is returned (Go zero values for class values, not Kotlin defaults). */
inline fun <K, V> HttpClient.get(path: String, target: Map<K, V>): Map<K, V> {
    var m = target
    go.encoding.json.unmarshal(fetch(go.context.background(), "GET", path, null, ""), ptr(m))
    return m
}

/** ctx-form of [get] with a map target. */
inline fun <K, V> HttpClient.get(ctx: Context, path: String, target: Map<K, V>): Map<K, V> {
    var m = target
    go.encoding.json.unmarshal(fetch(ctx, "GET", path, null, ""), ptr(m))
    return m
}

/** `GET` of [path] decoded into a list: the decoded list is returned (Go zero values for class elements, not Kotlin defaults). */
inline fun <E> HttpClient.get(path: String, target: List<E>): List<E> {
    var l = target
    go.encoding.json.unmarshal(fetch(go.context.background(), "GET", path, null, ""), ptr(l))
    return l
}

/** ctx-form of [get] with a list target. */
inline fun <E> HttpClient.get(ctx: Context, path: String, target: List<E>): List<E> {
    var l = target
    go.encoding.json.unmarshal(fetch(ctx, "GET", path, null, ""), ptr(l))
    return l
}

// ---- post

/** `POST` of [body] to [path] with `Content-Type` [contentType] (text unless given): the response body as text. */
inline fun HttpClient.post(path: String, body: String, contentType: String = "text/plain; charset=utf-8"): String =
    fetch(go.context.background(), "POST", path, go.strings.newReader(body), contentType).decodeToString()

/** ctx-form of [post]. */
inline fun HttpClient.post(ctx: Context, path: String, body: String, contentType: String = "text/plain; charset=utf-8"): String =
    fetch(ctx, "POST", path, go.strings.newReader(body), contentType).decodeToString()

/** `POST` of [value] as JSON (`json.Marshal`, `Content-Type: application/json`): the response body as text. A value that cannot be marshalled throws the `GoError`. */
inline fun HttpClient.postJson(path: String, value: Any?): String =
    fetch(go.context.background(), "POST", path, go.bytes.newReader(go.encoding.json.marshal(value)), "application/json").decodeToString()

/** ctx-form of [postJson]. */
inline fun HttpClient.postJson(ctx: Context, path: String, value: Any?): String =
    fetch(ctx, "POST", path, go.bytes.newReader(go.encoding.json.marshal(value)), "application/json").decodeToString()

/** [postJson] and `json.Unmarshal(response, target)`: [target] is a fresh object of a `@GoTags("json")` class, filled and returned. */
inline fun <T : Any> HttpClient.postJson(path: String, value: Any?, target: T): T {
    go.encoding.json.unmarshal(fetch(go.context.background(), "POST", path, go.bytes.newReader(go.encoding.json.marshal(value)), "application/json"), target)
    return target
}

/** ctx-form of [postJson] with a target. */
inline fun <T : Any> HttpClient.postJson(ctx: Context, path: String, value: Any?, target: T): T {
    go.encoding.json.unmarshal(fetch(ctx, "POST", path, go.bytes.newReader(go.encoding.json.marshal(value)), "application/json"), target)
    return target
}
