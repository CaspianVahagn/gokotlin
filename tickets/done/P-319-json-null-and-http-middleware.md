# P-319 · JSON `null` into a non-null nested class property; `Handler.wrap` middleware; JSON error text and decoder docs (RW-09, RW-11, RW-14)

| Field | Value |
|---|---|
| Stage / WP | post-POC (gokt-realword findings, from P-313) |
| Depends on | — |
| Route | scout (diagnostic + stdlib DSL + docs) |
| Spec | docs/dialect.md#json-dsl-p-276, #net-http-dsl-p-98, Q708 |

## Goal
A decoded JSON `null` cannot crash silently on a non-null class property, middleware wrap a plain `Handler`, and the JSON/HTTP docs say what differs from Go.

## Problem
- RW-09 (silently crashing): a Kotlin class property is a pointer; `encoding/json` sets it to nil for `null`:
  ```kotlin
  @GoTags("json") class B(var x: Int = 0)
  @GoTags("json") class A(var b: B = B())
  unmarshal("""{"b":null}""".toByteArray(), a)
  println(a.b.x)   // NullPointerException: invalid memory address or nil pointer dereference
  ```
  Documented for top-level targets (Q708), not for nested non-null properties.
- RW-11: a public class is an exported Go type; `encoding/json` puts its name in error text returned to clients (`Go struct field UserPostRequestBody.user.username`). Workaround `private class`.
- RW-14: `Server.use { w, r, next -> }` wraps a server, but `route(..)` returns an `http.Handler`; middleware are hand-written `HandlerFunc { w, r -> ...; next.serveHTTP(w, r) }`. `r.json(target)` reads the whole body and `Unmarshal`s: empty body = `unexpected end of JSON input` (Go's `json.NewDecoder(r.Body).Decode` says `EOF`), trailing text is an error.

## Scope
- in RW-09: a compile-time warning on a non-null class-typed `var` property (not a value type, not a String/primitive) of a `@GoTags("json")` class, saying `null` in the input makes it nil; suggest `T?`. Alternatively a decode-time check in the JSON DSL (`json()` / `unmarshal` wrappers) that throws a clear error. Pick one, document why; golden or diagnostic test.
- in RW-11: docs (JSON DSL page): name request bodies `private` when error text reaches clients.
- in RW-14: `Handler.wrap { w, r, next -> }` (returns a Handler) in the net/http DSL, consistent with `Server.use`; docs for `r.json` vs Decoder, and a `r.jsonDecode(target)` (decoder form) only if it is one line in the stdlib-ext.
- out: everything else from P-313.

## Deliverables
- diagnostic or runtime check + test; DSL function + golden; docs/dialect.md + docs site (`interop/` JSON and net/http pages, `reference/agents.mdx`)

## Acceptance criteria
- [ ] the RW-09 snippet produces a warning (or a clear error at decode) instead of a silent nil, pinned by a test
- [ ] `route(...).wrap { w, r, next -> ...; next.serveHTTP(w, r) }` compiles and works in a golden or e2e test
- [ ] docs updated for RW-11 and the `r.json` behaviour
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note (2026-12-15)
- RW-09: chose the compile-time warning (a decode-time check has no hook: `unmarshal` / `r.json` are plain `encoding/json` calls, and a nested pointer can be nil after any Go decode). `ClassCodegen.jsonNullWarning`: a `var` property with a `json` tag, of a non-null class of the program (a Go pointer) warns at the property. It is per class, not per decode target (the compiler does not know the targets); only `var` warns (decode targets have `var`s), so encode-only classes with `val`s are quiet; `T?` or `val` silences it. Golden `json_null_warning` (`.warn` pins one warning, on `inner` only).
- RW-14: `Handler.wrap { w, r, next -> }` in `stdlib/ext/http/Http.kt`, golden `http_handler_wrap` (two nested wraps). `r.jsonDecode` not added. KDoc and dialect.md say how `r.json` differs from `json.NewDecoder(r.Body).Decode` (empty body, trailing text).
- RW-11: dialect.md JSON DSL: name request bodies `private` when error text reaches clients.
- Deviation: no DriverTest; the golden `.warn` is the pinning test. Other goldens that tag classes with class-typed properties may now print the warning (not compared without a `.warn`).
- Verification: goldenTest -Pcase= json_null_warning, http_handler_wrap, json_dsl, http_dsl, http_dsl_server, http_dsl_smoke, httptest_dsl, json_decode_class, ctx_http all PASS; `:stdlib:checkStdlib` up to date/pass.
