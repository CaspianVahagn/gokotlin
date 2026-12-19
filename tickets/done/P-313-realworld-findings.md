# P-313 · gokt-realword findings (port of raeperd/realworld.go): JWT interop, JSON null into classes, stdlib gaps, noise

| Field | Value |
|---|---|
| Stage / WP | post-POC (showcase port, like the genki findings) |
| Depends on | — |
| Route | split before implementing: RW-01..RW-03, RW-09 major (stubgen / codegen); RW-04, RW-13 major; RW-05..RW-08, RW-10, RW-12, RW-14, RW-16 scout; RW-11, RW-15 drone |
| Spec | docs/dialect.md#go-binding-stubs-s5-04, #calling-go-s5-07, #json-dsl-p-276, #net-http-dsl-p-98, ADR-0009, ADR-0048, ADR-0038 (P-287 amendment) |

## Goal
Remove the gaps the RealWorld API port hit. The project is `../gokotlin/gokt-realword` (README section "gokotlin findings", repros and workarounds in the code): 784 Kotlin lines against 1909 Go lines for the handlers, 149 requests response-identical to the Go original (`scripts/parity.sh`), 89 tests.

## Split (2026-12-15)
| RW | Ticket |
|---|---|
| RW-02 | P-314 |
| RW-03, RW-16 | P-315 |
| RW-01 | P-316 |
| RW-04, RW-07 | P-317 |
| RW-05, RW-06, RW-08, RW-12 | P-318 |
| RW-09, RW-11, RW-14 | P-319 |
| RW-13, RW-15 | P-320 |
| RW-10 | P-310 (section "Added from P-313") |

## Findings

Ordered by cost to the port. `RW-n` is the number in the project's README.

### Go interop (the JWT library could only be used through its low-level steps)

- **RW-01 `jwt.MapClaims` cannot be written.** A defined map type with methods is a class without `get` / `set` / `contains`:
  ```kotlin
  val c = MapClaims()
  c["user_id"] = 1       // error: No 'set' operator method providing array access.
  ```
  Workaround: `class UserClaims(...) : Claims` with `@GoTags("json", naming = GoTagNaming.SnakeCase)`. Proposal: indexing operators (and iteration) on such a class, the underlying `map[K]V` read and written in place.
- **RW-02 `jwt.Keyfunc` (a named func type with `(any, error)` results) cannot be made from a lambda**, so `jwt.Parse` / `parseWithClaims` cannot be called:
  ```kotlin
  parseWithClaims(token, claims, Keyfunc { t -> secret })
  // error: Too many arguments for 'constructor(): Keyfunc'.   error: Cannot infer type for value parameter 't'.
  ```
  The stub is `class Keyfunc { operator fun invoke(p0: Token?): Any? }`: callable, not writable. Workaround: `parseUnverified`, `method.verify(raw, sig, key)`, `newValidator().validate(claims)`, a security check written by hand. It went wrong once in the port: `token.signingString()` of golang-jwt v5 re-encodes the parsed header and claims, so a payload with an extra field kept its signature (fixed there: verify over `tokenString.substringBeforeLast('.')`, pinned by `auth/JwtTest.kt`). **Security-relevant: the gap pushes users into hand-written verification.** Proposal: treat a `(T, error)` result like the single `error` result of P-287: an alias of `(Token?) -> Any?` whose lambda may throw a `GoError` (the thrown error is Go's `err`).
- **RW-03 A Kotlin implementation of a Go interface cannot return the nil that means "absent".** `Claims.GetExpirationTime()` is `(*NumericDate, error)`, bound non-null by rule 0 of ADR-0048 (P-160: an interface method is non-null whatever its doc says), but `(nil, nil)` is the normal Go answer for "no `exp`":
  ```kotlin
  override fun getExpirationTime(): NumericDate = NumericDate()   // the zero time: expired in 1970; null is a type error
  ```
  Effect: a token without `exp` is rejected, the Go original accepts it. Proposal: the result of an interface method that Kotlin *implements* stays nullable (the non-null rule is for calls), or a `bind.nullable` list.
- **RW-16 `go.io.discard` and `listener.addr()` are nullable** and need `!!` (`jsonLogger(discard!!)`, `splitHostPort(listener.addr()!!.toString())`); like `os.Stdout` they are never nil. Add them to the built-in `bind.nonNull` list (ADR-0048).
- **RW-10 Two spellings of an out-parameter, and the wrong one compiles.** A `*T` parameter takes the bare `var` (`fs.uintVar(port, ...)`; `ptr(port)` is a type mismatch), a `vararg Any?` takes `ptr(n)`, and a bare `var` there compiles and fails at run time:
  ```kotlin
  var n = 0L
  sscanf("5", "%d", n)         // GoError: type not a pointer: int64   (n stays 0)
  ```
  Proposal: a warning for a `var` of a value type given to the `...any` of `Sscan*` / `Scan*` / `Unmarshal` (overlaps with P-310's out-parameter work; link there instead of a second mechanism).

### JSON and classes

- **RW-09 (silently crashing) A decoded `null` makes a nested class property nil, and the next read dereferences it.** A Kotlin class property is a pointer; `encoding/json` sets it to nil for `null`:
  ```kotlin
  @GoTags("json") class B(var x: Int = 0)
  @GoTags("json") class A(var b: B = B())
  unmarshal("""{"b":null}""".toByteArray(), a)
  println(a.b.x)               // NullPointerException: invalid memory address or nil pointer dereference
  ```
  The Go original answers `{"user":null}` with 422; the port's first version crashed. Documented for top-level targets (Q708), not for nested non-null properties. Workaround: `var user: Fields? = Fields()`. Proposal: a compile-time warning for a non-null class-typed `var` in a `@GoTags("json")` class used as a decode target (or decode-time check), plus the docs.
- **RW-11 Kotlin visibility shows in Go's error text.** A public class is an exported Go type, and `encoding/json` puts its name into the message the API returns: `... Go struct field UserPostRequestBody.user.username ...` against upstream's `userPostRequestBody`. Workaround: `private class`. Docs only (JSON DSL page: name request bodies `private` when error text is returned to clients).
- **RW-14 No middleware on a `Handler`, and `r.json(target)` is not Decoder-compatible.** `Server.use { w, r, next -> }` wraps a server, but `route(..)` returns an `http.Handler` (tests call it without a server), so middleware are hand-written `HandlerFunc { w, r -> ...; next.serveHTTP(w, r) }`. Proposal: `Handler.wrap { w, r, next -> }`. `r.json(target)` reads the whole body and `Unmarshal`s it: an empty body is `unexpected end of JSON input` where `json.NewDecoder(r.Body).Decode` says `EOF`, and trailing text is an error. Document the difference (or offer a decoder form); the port uses `body!!.jsonDecoder().decode(target)` for parity.

### Language and stdlib

- **RW-04 `: Exception(<expression>)` is rejected.**
  ```kotlin
  class ApiException(val status: Int, val errors: List<String>) : Exception(errors.joinToString("; "))
  // error: unsupported: DelegatingConstructorCall
  ```
  `Exception(message)` with a plain parameter works.
- **RW-05 `toString()` of stdlib objects missing in two places.**
  ```kotlin
  "x$sb"          // sb: StringBuilder   error: unsupported: value of type kotlin.text.StringBuilder in a string template (toString of other types is S3-12)
  e.toString()    // e: Exception        error: unsupported: call to kotlin.Exception.toString has no Go mapping
  ```
  The first message names a spec id instead of what to write.
- **RW-06 `MutableSet.addAll` is missing.** `val s = HashSet<Long>(); s.addAll(listOf(1L))` is an unresolved reference.
- **RW-07 A local class is unsupported** (documented). A table of test cases is where users reach for one: `fun f() { class Case(val a: Int) }` is `unsupported: local class Case (S3-17)`. Decide: support (lift to a file-private top-level type) or keep and make the message say "move it to the top level".
- **RW-08 `50 * Millisecond` needs `import go.time.*`.** With `import go.time.Millisecond` only: `None of the following candidates is applicable: fun times(other: Int) ...`, although dialect.md says `n * Second` works. The `Int.times(Duration)` operator is presumably not imported by a member import.
- **RW-12 `GoError.message` is `String?`.** Every use needs `?: ""` and generates six lines of Go although `err.Error()` is never nil. Proposal: a non-null `message` override on `GoError`.

### Readable Go (definition of done 3)

- **RW-13 An `inline fun` with `try` / `catch` is copied into every call site.** `inline fun guarded(w, block)` put a 20-line `recover` + type switch into each of 19 handlers: 2292 lines for six files against 1791 with a plain `fun`. Proposal: a note in the docs (inline guide, readable-Go section), or a compiler hint when an inline body with `try` is inlined many times.
- **RW-15 Redundant checks and noise:**
  - `rt.NonNil(context.Background(), "context.Background")`, `rt.NonNil(os.Stdout, "os.Stdout")` although both are on the built-in non-null list; `*&os.Args` for a plain read; `rt.NonNil(r.Context(), "http.Request.Context")` on every request.
  - A KDoc comment becomes `// text` followed by an empty `//` line before the declaration (also seen in gokt-1brc).
  - A `Time` property of a class is a `*time.Time`, one heap copy per row, where Go keeps the struct by value.
  - A list spread into a `vararg Any?` is copied twice (`append([]any{}, args...)`, `rt.WidenList[any](append([]int64{}, ids...))`); related: Q765.

## Scope
- in: each RW item gets a fix, a diagnostic, or a documented decision (won't fix goes to `CHANGELOG.md`).
- out: the gokt-1brc findings (P-312, Q773..Q779); P-310 (explicit pointers), which RW-10 should join.

## Deliverables
- Split into one ticket per group before implementation (owner decides the order); this file stays the index of the RW items.

## Acceptance criteria
- [ ] every RW item has a golden case (fixed), a diagnostic test, or a CHANGELOG won't-fix row
- [ ] RW-02 first: `parseWithClaims(token, claims) { t -> key }` compiles and gokt-realword's `parseToken` uses it (the hand-written verification removed)
- [ ] RW-09 cannot crash silently any more (warning, check or documented rule with a golden)
- [ ] gokt-realword rebuilt with the fixes: workarounds removed, `gokt test` and `scripts/parity.sh` green
- [ ] Definition of Done (CLAUDE.md) satisfied for each change

## Notes
- Source: `/home/caspian/development/gokotlin/gokt-realword/README.md` "gokotlin findings" (2026-12-15); the workarounds are in the code (`auth/Jwt.kt`, the request body classes, `Main.kt` middleware).
- What worked well (keep): `db.transaction(ctx) { }`, `queryFirstOrNull`, `w.json(v, status)`, `newServeMux { get(..) }`, `select { onReceive; onDone }`; no hand-written Go and no reflection of its own in the app.

## Completion note (2026-12-19)
- Summary: index closed. Every RW item is done through P-314..P-320, except RW-10, which moved into P-310 ("Added from P-313") and stays open there.
- Deviations: none.
