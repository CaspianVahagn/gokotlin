// gokt-ext-go: net/http net/http/httptest testing io strings bytes encoding/json
//
// P-277 (ADR-0038, spec 08 §6): in-process tests of an http.Handler, phase 1. A compiler-shipped extension source: every declaration is `inline`, so it emits no Go of
// its own: `serve` becomes `httptest.NewRequest` + `httptest.NewRecorder` + `h.ServeHTTP(rec, req)`, `withTestServer` an `httptest.NewServer` with a `defer srv.Close()`.
// P-285 adds phase 2, `T.testServer(h)` (`httptest.NewServer` closed by `t.Cleanup`, for a `@Test fun x(t: T)`). kotlin.test stays the assertion API (ADR-0031). The recorder is the Go `*httptest.ResponseRecorder`: `rec.code`, `rec.header()`, `rec.bodyText()`.
@file:Suppress("NOTHING_TO_INLINE")

package gokotlin.httptest

import go.net.http.Handler
import go.net.http.Request
import go.net.http.Response
import go.net.http.httptest.ResponseRecorder
import go.net.http.httptest.Server
import go.testing.T

// Each form is its own overload (not a default `configure = {}`): a default would allocate an empty closure in the generated Go.

/** Calls this handler in-process, without a socket and without a body: `h.ServeHTTP(rec, httptest.NewRequest(method, target, nil))`. */
inline fun Handler.serve(method: String, target: String): ResponseRecorder {
    val req = go.net.http.httptest.newRequest(method, target, null)
    val rec = go.net.http.httptest.newRecorder()
    serveHTTP(rec, req)
    return rec
}

/** [serve] without a body; [configure] sets headers on the request (`header.set(..)`) before it is served. */
inline fun Handler.serve(method: String, target: String, configure: Request.() -> Unit): ResponseRecorder {
    val req = go.net.http.httptest.newRequest(method, target, null)
    req.configure()
    val rec = go.net.http.httptest.newRecorder()
    serveHTTP(rec, req)
    return rec
}

/** Calls this handler in-process with [body] as the request body. */
inline fun Handler.serve(method: String, target: String, body: String): ResponseRecorder {
    val req = go.net.http.httptest.newRequest(method, target, go.strings.newReader(body))
    val rec = go.net.http.httptest.newRecorder()
    serveHTTP(rec, req)
    return rec
}

/** [serve] with a [body]; [configure] sets headers on the request before it is served. */
inline fun Handler.serve(method: String, target: String, body: String, configure: Request.() -> Unit): ResponseRecorder {
    val req = go.net.http.httptest.newRequest(method, target, go.strings.newReader(body))
    req.configure()
    val rec = go.net.http.httptest.newRecorder()
    serveHTTP(rec, req)
    return rec
}

/** Calls this handler in-process with [value] as a JSON body (`Content-Type: application/json`, `json.Marshal`); a value that cannot be marshalled throws the `GoError`. */
inline fun Handler.serveJson(method: String, target: String, value: Any?): ResponseRecorder {
    val req = go.net.http.httptest.newRequest(method, target, go.bytes.newReader(go.encoding.json.marshal(value)))
    req.header.set("Content-Type", "application/json")
    val rec = go.net.http.httptest.newRecorder()
    serveHTTP(rec, req)
    return rec
}

/** [serveJson] with a [configure] block that runs after the content type is set (it may override it or add headers). */
inline fun Handler.serveJson(method: String, target: String, value: Any?, configure: Request.() -> Unit): ResponseRecorder {
    val req = go.net.http.httptest.newRequest(method, target, go.bytes.newReader(go.encoding.json.marshal(value)))
    req.header.set("Content-Type", "application/json")
    req.configure()
    val rec = go.net.http.httptest.newRecorder()
    serveHTTP(rec, req)
    return rec
}

/** The body the handler wrote, as text (`rec.Body.String()`). */
inline fun ResponseRecorder.bodyText(): String = body!!.string()

/**
 * The body of this response as text (`io.ReadAll`). The body is closed on every way out; the error of the close is dropped (release-only cleanup, spec 08 0.3).
 * The Go is `defer body.Close()` (P-291): a body that is null fails at `body!!` before the read.
 */
inline fun Response.bodyText(): String {
    // the `!!` tells the defer rule that the value is checked (P-463: a binding's own non-null check is not seen yet)
    @Suppress("UNNECESSARY_NOT_NULL_ASSERTION") val body = body!!
    try {
        return go.io.readAll(body).decodeToString()
    } finally {
        try { body.close() } catch (_: Throwable) {}
    }
}

/** Starts an `httptest.NewServer(handler)` on a loopback port, runs [block] with it (`srv.url` is its address) and closes it on every way out. */
inline fun <R> withTestServer(handler: Handler, block: (Server) -> R): R {
    val srv = go.net.http.httptest.newServer(handler)
    try {
        return block(srv)
    } finally {
        srv.close()
    }
}

/**
 * Phase 2 (P-285): `srv := httptest.NewServer(handler)` closed by the test itself, `t.Cleanup(srv.Close)`: the server lives until the test (and its subtests) end,
 * no block and no `defer`. `srv.url` is its address. The test declares `t: T` (P-284).
 */
inline fun T.testServer(handler: Handler): Server {
    val srv = go.net.http.httptest.newServer(handler)
    cleanup { srv.close() }
    return srv
}
