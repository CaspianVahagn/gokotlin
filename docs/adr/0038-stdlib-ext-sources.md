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

## Amended in P-292 (2026-12-13): state that an all-inline extension cannot hold lives in `rt`

The HTTP client of `gokotlin.http` (`client { baseUrl = ..; timeout = .. }`) needs a value that keeps a base URL next to the `*http.Client`. Rule 4 (all-inline, no Kotlin classes in an extension) leaves no Kotlin place for it, and the bound `http.Client` has no field for it. So the state is a small Go type in `rt/httpc` (`httpc.HTTPClient` with `BaseURL`, `Timeout` and `Fetch`), bound as an `external class` stub, as `rt.Group` already is for `gokotlin.concurrent`. Reading and closing the response body is done in `Fetch` as well: the Kotlin release-only close forms either did not apply to `io.ReadCloser` (Q732) or produced a nested recover closure (Q682). A non-2xx status is the Go error `httpc.HTTPStatusError`, read from Kotlin through `GoError.httpStatus` / `httpBody` (Kotlin cannot construct a `GoError`).

Consequence: the rule for later extensions is "inline Kotlin first; a Go helper in `rt` only for state or for a release that Kotlin cannot express without noise", and each such helper is named here.

## Amended in P-287 (2026-12-13): lambdas as Go func types with an `error` result

The first consequence above made the convert constructor "only for function types without `error` result", and the alias rule of ADR-0013 likewise left a
named func type with an `error` a class that Kotlin could call but not build: `walkDir(fsys, ".") { path, d, err -> }` failed with `Argument type mismatch
... 'WalkDirFunc?' was expected` (spec 08 X3, probe P1). Spec 08 needs it for `gokotlin.fs` walk (P-288) and for `exec.Cmd.Cancel` (P-286).

1. **Stub: the alias of the function type.** A named func type that is not generic, not variadic, has at most one result and no methods but Go-side hooks,
   and whose only conversion is `error` (an `error` parameter, the single `error` result) is a `typealias` of its Kotlin function type
   (`fs.WalkDirFunc` is `(String, DirEntry, GoError?) -> GoError?`, `filepath.WalkFunc` likewise), so a trailing lambda is the argument. The alias carries no
   `@GoNamedType`: Kotlin's function value has `rt.GoError` where Go has `error`, so it is not convertible to the Go type (the Q186 conversion of ADR-0018
   would emit `fs.WalkDirFunc(f)` for a value passed as `any`). Every Go parameter, result and field of the type carries the `fn:` conversion of the
   underlying func (`TypeMapper.funcAliasConv`, `namedConv`), so the P-65 / P-76 conversions apply exactly as for an unnamed `func(...) error`.
   The convert constructor (consequence 1) is still not offered for a func type with methods and an `error` result: no Go standard type is one (the
   named func types with an `error` result of the standard library are `WalkDirFunc` and `WalkFunc`, both without methods); Q711.
2. **Backend: the lambda in Go's signature.** A lambda written at the place, passed to a Go parameter or assigned to a Go field whose conversion is only
   `error` (parameters and a single result), is generated as Go's func literal itself (`ClassHost.goFuncLit`): `func(path string, d fs.DirEntry, err error) error { ... }`.
   A read of an `error` parameter is the `GoError?` that Kotlin declares (`rt.WrapError(err)`; `err != null` is `err != nil`), a `return v` is the Go error of
   the value (`nil` for null, the Go error itself for a `GoError` that wraps one, else `rt.ErrorOf(v)`), so `return skipDir` returns `fs.SkipDir`, which
   WalkDir compares with `==`. A function value, a lambda with a `try` in its body (the closures and handlers of S4-02 / P-246 store the Kotlin value), and a
   Go type with `[]byte` or struct parameters or several results keep the wrapper of P-65.
3. **A thrown exception is the returned error.** For a Go function type whose single result is an `error` (the literal of 2 and the P-65 wrapper alike) an
   exception that the Kotlin function throws is the error it returns, by the rule of a Kotlin member that implements a Go method (S5-08, ADR-0006):
   `defer rt.Caught(&result)`, a Throwable is stored as the error as it is (a `GoError` too: return `skipDir`, do not throw it), a Go runtime error as the Kotlin
   exception of its kind, any other panic goes on. The handler is left out when the body cannot throw (the safety predicate of the P-246 error checks). The
   caller of the Go function then sees the exception again through `rt.Check` / `rt.Must` (the same object) or, when the Go code wraps the error
   (`http.Client` and `CheckRedirect`: a `*url.Error`), a `GoError` around it. This changes P-65 for `func(...) error` callbacks: before, the exception went
   through the Go code as a panic, which ended the program where Go calls the function on a goroutine of its own (`exec.Cmd.Cancel`) and skipped the cleanup
   of the Go code between. A func type with several results (`func() (T, error)`) keeps the panic (out of scope).

Golden `go_func_type_error_result` (`fs.WalkDir`, `filepath.Walk`, `skipDir` also from an inlined `forEach`, another error, a thrown exception and its
identity, the `walkDirResult` twin, a lambda without a handler, a function value of the alias, a lambda with a `try`, `exec.Cmd.Cancel` returning and
throwing, a `func(w, r, error)` field without result); `go_field_writes` and `go_func_field_reads` now show the literal form of `CheckRedirect`.

## Amended in P-304 (2026-12-13): Go's func values go back to Go as they are (GK-112)

Amendment P-287 made every named func type with an `error` an alias of its Kotlin function type, and every Go position of it carries the `fn:` conversion. That broke
the functional options of Go libraries in two ways: moby's `type Opt func(*clientConfig) error` became `typealias Opt = (clientConfig) -> GoError?`, so the value of
`client.WithHostFromEnv()` was read as a Kotlin function (the reader of P-76) and had to be wrapped again for `client.New`, and that wrapper names the unexported
`*clientConfig`, which Go code outside the package cannot (`unsupported: call of the Go New: a function value of this type has no conversion to Go yet`, also through a
`val` and for a spread). v0.7.1 had compiled `new(withHostFromEnv(), withAPIVersionNegotiation())`.

1. **Stub: an unexported type in the signature keeps the class.** `TypeMapper.funcAliasConv` gives no alias for a func type whose signature names an unexported Go
   type anywhere (a parameter or result, through a pointer, slice, map, type argument, or a func / struct / interface literal: `TypeMapper.namesUnexported`). Such a
   type is the class of v0.7.1 (`@GoName(..., recv = "value") class Opt` with its `invoke`), its positions carry no conversion, and its values pass through as opaque Go
   values: directly, through a `val`, as a spread of a `List<Opt>`. No Kotlin lambda can be written for it, which no Go code outside its package can either.
2. **Backend: a func value that Go made is not converted.** For a func type that keeps the conversion (an alias with an exported signature such as `type Option
   func(*Config) error`, or an unnamed one such as `http.Client.CheckRedirect`), a value whose producer is Go is passed to a Go parameter, a `vararg` element or a Go
   field unchanged (`GoCalls.goMade`): the call of a Go function or method, or the read of a Go field or package variable, whose single result has the same `fn:`
   conversion and the same Kotlin function type as the place it goes to; the call is generated without the reader (`call(..., raw = true)`). A `val` initialised by
   such a call holds Go's value (`opt := opts.WithHost("h1")`) when every read of it goes back to Go in that way and none is in a local class (`goFuncLocalsOf`, decided
   per function before its code is generated; a read that takes another way after all gets the reader, so the local is never used as the wrong type). Everything else is
   Kotlin's function value and goes through the wrapper of P-65 as before: a lambda, a function reference, a `val` that Kotlin also calls, a `var`, an element of a
   collection. A spread of a Kotlin array of such values into a Go variadic is reported (each element needs the wrapper). The origin is decided on the IR: after the
   alias the type is the plain Kotlin function type, so the producer (the Go stub call) is what tells a Go value from a Kotlin one.
3. **Kept:** a value that took the Kotlin way and goes back to Go is read and wrapped (two closures), which behaves like Go's own value except that a Go runtime error in
   the Go function becomes the returned error through `rt.Caught` (amendment P-287, 3). The functional options keep the non-null check of P-160 (`rt.NonNil(opts.WithHost("h1"), ...)`).
   Two different named Go func types of one signature are one Kotlin function type: Go's value of the one passed where Go takes the other is a Go build error (Q761).

Golden `go_func_pass_through` (`CheckRedirect` and `DialContext` from Go into another field, directly and through a `val`, a `val` that Kotlin also calls), e2e
`go_func_options` (a local Go module with both shapes: options of an unexported config directly, through a `val` and as a spread; options of an exported config
directly, through a `val`, next to a lambda and a function value, a failing option, a Go field written from another), `StubGeneratorTest` (P-304 case).

## Amended in P-314 (2026-12-15): lambdas as named Go func types with the results `(T, error)` (RW-02)

Amendment P-287 left a named func type with several results a class that Kotlin can call but not build. golang-jwt's `type Keyfunc func(*Token) (interface{}, error)` is
one, so `jwt.ParseWithClaims(s, claims, keyFunc)` could not be called with a Kotlin lambda (`Too many arguments for 'constructor(): Keyfunc'`), and gokt-realword
verified tokens by hand (once over a re-encoded signing string, which let a modified payload keep its signature).

1. **Stub: the alias of the function type that returns the `T`.** A named func type that meets the rule of amendment P-287 (not generic, not variadic, no methods but
   Go-side hooks, no unexported type in the signature, `error` the only parameter conversion) and whose results are exactly `(T, error)` with a `T` that needs no
   conversion is a `typealias` of `(...) -> T` without `@GoNamedType`: `jwt.Keyfunc` is `(Token) -> Any?` (a pointer that Go passes is non-null, an `any` result is
   `Any?`, ADR-0048), `zip.Compressor` is `(Writer) -> WriteCloser?`. The error is not a value of the Kotlin function but the exception that it throws, the rule of
   every Go call. Every Go position of the type carries the conversion `fn:<params>>;thrown` (`TypeMapper.funcAliasConv`): the result part `;thrown` tells it from
   the `;error` of an unnamed `func() (T, error)`, which stays `() -> Pair<T, GoError?>` (P-47). Kept a class: three or more results (`(A, B, error)`), an `error`
   that is not the last result, a converted `T` (`[]byte`, a struct by value, `int32`), and the other cases of amendment P-287 (Q782).
2. **Backend: the lambda in Go's signature.** A lambda written at the place (a Go parameter or a Go field) is Go's func literal itself (`ClassHost.goFuncLit` with the
   result `thrown`): `func(tok *jwt.Token) (any, error) { ... }`, `return v` is `return v, nil` (the value converted to the Go type as any return: a `ByteArray`
   as `any` is its `[]byte` view, P-235; a null `ByteArray?` the nil interface). A function value, a function reference and a lambda with a `try` keep the wrapper
   of P-65, `func(p0 *jwt.Token) (_ any, err error) { defer rt.CaughtValue(&err); return f(p0), nil }`; Go's value read into Kotlin (P-76) is
   `func(p0 *jwt.Token) any { return rt.Must(f(p0)) }`, so a Kotlin call of it returns the key or throws. Go's own values go back to Go as they are (amendment P-304:
   `parse(s, staticKey(k))`, a `val`, a field copied from another).
3. **A thrown exception is the returned error; a `GoError` is its Go error.** When the body can throw, the literal and the wrapper have the named results
   `(_ T, err error)` and defer `rt.CaughtValue(&err)` (a fresh name when the lambda has an `err` of its own: `err_1`). Unlike amendment P-287, 3, a thrown
   `GoError` is the Go `error` that it wraps, not the GoError: such a lambda has no other way to give Go an error, so `throw errUnknownKid!!` must return
   `ErrUnknownKid` itself (Go code compares sentinels with `==`, and the text has no `GoError: ` prefix). Any other Throwable is the error as it is (its `Error()`
   is `Kind: message`, and `errors.As` finds it); a Go runtime error is the Kotlin exception of its kind; any other panic goes on. The value result is the zero
   value then. Where the Go code returns the error unchanged the caller of the Go function sees a `GoError` again (`==` to the one thrown) or the same Kotlin
   exception; jwt wraps it (`token is unverifiable: error while executing keyfunc: ...`), and `` `is`(e, errUnknownKid) `` still finds it.
4. **Kotlin's trailing-lambda rule is not changed.** `jwt.ParseWithClaims(tokenString, claims, keyFunc, options ...ParserOption)` has the Keyfunc before a `vararg`,
   so Kotlin takes no trailing lambda for it: `parseWithClaims(token, claims, { t -> key })`. A Keyfunc that is the last parameter takes one (`parse(token) { t -> key }`
   of a function `Parse(s string, kf Keyfunc)`; Q783).

Golden `go_func_type_value_error` (`zip.Writer.RegisterCompressor`: a trailing lambda that returns the value, a thrown GoError and its `errors.Is`, a thrown Kotlin
exception with a lambda parameter named `err`, a lambda that only throws, a function value, a function reference, a lambda with a `try`, a `return@` from an inlined
`forEach`, the alias called from Kotlin, the `Result` twin), e2e `go_func_keyfunc` (a local Go module of jwt's shape: `ParseWithClaims` with options, a trailing lambda,
a tampered payload, GoError / Kotlin exception / null / typed-null / wrong-type keys, a null Keyfunc, Go's Keyfunc directly, through a `val` and read back, a field
written with a lambda and copied from another parser), `StubGeneratorTest` (P-314 case), rt `TestCaughtValueTurnsTheThrownExceptionIntoTheError`.

## Amended in P-329 (2026-12-15): a Kotlin member that implements a Go method returns a thrown `GoError` as its Go error (MK-18)

The wrapper of a Kotlin member that implements a Go method with an `error` result (S5-08: `func (s *StringReader) Read(p []byte) (int, error)`) ran the member under
`rt.Try`, which returns a thrown exception as the error as it is, a `GoError` too. A Kotlin `io.Reader` could therefore not end its stream: `throw eof!!` reached Go
as the `GoError` around `io.EOF`, which `io.ReadAll`, `io.Copy` and `bufio.Scanner` compare with `==` and report as a failure ("EOF"); goktmark replaced its own
reader by `io.LimitReader` (MK-18). The member's Kotlin form returns only the value, so throwing is its only way to give Go an error, the situation of the `(T, error)`
lambdas of amendment P-314, 3.

1. **The Go method runs the member under `rt.TryImpl` / `TryImplErr` / `TryImpl2` / `TryImpl3`** (`GoInterfaces.wrapper`): as `Try*`, but a thrown `GoError` is the Go
   `error` that it wraps (`rt.unwrapGoError`, the rule of `rt.CaughtValue`). `throw eof!!` returns `io.EOF` itself; a `GoError` around a wrapping error
   (`fmt.Errorf("...: %w", io.ErrUnexpectedEOF)`) returns that error, so `errors.Is` sees through it as before; any other Throwable is the error as it is, a Go runtime
   error the Kotlin exception of its kind, any other panic goes on. A Kotlin caller that gets the error back from Go (`rt.Must` / `rt.Check`, a call through the Go
   interface) throws a new `GoError` around it, equal (`==`, Q162) to the one thrown but not the same object.
2. **`rt.Try*` keep the exception itself.** They are the wrapper of a `@Throws` function (ADR-0030 #5), whose error a Kotlin caller of another package throws again as
   the same object (its stack is the one where it was created), and the helper a Go consumer calls around a panicking Kotlin function. `TryCtx*` likewise.
3. **Not changed: `rt.Caught` (amendment P-287, 3).** A lambda with a single `error` result can return the Go error (`return skipDir`), and its documented rule keeps
   a thrown `GoError` as the wrapper; whether it should unwrap as well is Q796.

Alternatives: change `rt.Try` itself (the `@Throws` wrapper would lose the identity of a propagated GoError and its stack, and the consumer-side helper of ADR-0030
would change meaning); `defer rt.CaughtValue(&err)` with named results in the Go method instead of a closure (no closure, but a larger change of every wrapper and the
`err` name clash handling of P-314 in each method; a candidate for the allocation work of P-331).

Golden `go_reader_impl_eof` (a Kotlin `io.Reader` over a string through `io.ReadAll`, `bufio.Scanner` and `io.Copy`, an empty reader, a reader that hands on to a Go
reader, a `%w`-wrapped error and its `errors.Is`, a Kotlin exception and its identity, the reader read through the Go interface, `Close` throwing `os.ErrClosed`); the
interface goldens show `rt.TryImpl`; rt `TestTryImplUnwrapsTheThrownGoError`, `TestTryImplEndsAGoReadLoop`.

## Amended in P-342 (2026-12-16): `rt.Caught` unwraps a thrown `GoError` too (Q796, owner decision: unwrap)

Point 3 of amendment P-329 left three rules where Go calls Kotlin through a Go signature: the Go method of a Kotlin member (`rt.TryImpl*`) and a `(T, error)` lambda
(`rt.CaughtValue`) returned a thrown `GoError` as the Go error it wraps, a lambda with a single `error` result (`rt.Caught`, amendment P-287, 3) returned the wrapper.
So `throw skipDir!!` in an `fs.WalkDir` lambda ended the walk with the error "skip this directory" (WalkDir compares with `==`) instead of skipping, and
`throw errUseLastResponse!!` in `client.checkRedirect` did not stop the redirect. The owner decided Q796 on 2026-12-16: unwrap.

1. **`rt.Caught` is `catchValue` followed by `unwrapGoError`**, the rule of `rt.CaughtValue` and `rt.TryImpl*`: a thrown `GoError` is the Go error that it wraps, a
   `GoError` around a `%w` error returns that error (`errors.Is` sees through it as before), any other Throwable is the error as it is, a Go runtime error the Kotlin
   exception of its kind, any other panic goes on. One rule now holds wherever Go calls Kotlin through a Go signature with an `error` result; only `rt.Try*` / `TryCtx*`
   (the `@Throws` wrappers, point 2 of amendment P-329) keep the exception itself.
2. **No change in the generated Go**: every lambda and wrapper of P-287 already defers `rt.Caught(&result)` (the literal written at the place and the wrapper around a
   function value alike).
3. **Consequence:** a Kotlin caller that gets the error back from Go (`rt.Check(fs.WalkDir(...))`) throws a new `GoError` around it, equal (`==`, Q162) to the one
   thrown but not the same object; `===` on a `GoError` is reported anyway (P-47). `return skipDir` keeps working and stays the plain form.

Golden `go_func_type_error_result` (`thrownSkip`: `throw skipDir!!` over an `fstest.MapFS` skips the directory and the walk returns no error, also through
`walkDirResult`; `thrownError`: a thrown `GoError` of `fs.ErrPermission` ends the walk, the caller's `GoError` is equal to it and `errors.Is` holds); rt
`TestCaughtTurnsTheThrownExceptionIntoTheResult` (GoError and `%w` rows), `TestCaughtSkipDirSkipsTheDirectory`.

## Amended in P-345 (2026-12-16): Kotlin calls a Kotlin member that implements a Go method through its Kotlin twin, not through the Go bridge (MK-34)

Since P-334 `w.write(p)` of `w: BufWriter`, `interface BufWriter : io.Writer`, compiled, as the Go call `rt.Must(w.Write(rt.Bytes(p)))`; every implementer is Kotlin,
and its `Write` ran the member under `rt.TryImpl` (point 1 of amendment P-329). A Kotlin-to-Kotlin call therefore crossed the Go bridge twice: a closure and a `defer`
in the callee, the error check in the caller. goktmark's renderer writes through such an interface on every text run and measured 3.5 to 7.8 % (busy machine).

1. **The member is the Kotlin twin of the Go method.** A member that implements a Go method through a wrapper keeps its Kotlin signature as the exported method
   `Write_` (the Go name and `_`; it was the unexported `write`), and the wrapper `Write` calls it. Exported so that an implementer in another Go package has the same
   method; derived from the Go name so that every class and interface agrees without a lookup. The member scope takes the name first: a user member called `Write_`
   is renamed (`Write_2`). A member that is the Go method itself (no `error`, no conversion; P-113's several results) has no twin.
2. **A Kotlin interface that extends a Go interface declares the twin** of each such Go method it inherits (`type BufWriter interface { Flush(); Write_(p []int8) int;
   io.Writer }`), and every implementer has it (point 1). A Kotlin call whose static receiver is a Kotlin type (the interface, a sub-interface, a class, an open class,
   a `T : BufWriter`, a nullable one with `?.`, a bound or unbound reference) is the twin's call `w.Write_(p)`: no `rt.Must`, no `rt.TryImpl`. A call through the Go
   interface itself (`val w: io.Writer`) stays the Go call, since a Go value may be behind it.
3. **No fallback is needed.** A Go value never has `Write_`, so it is never a value of the Kotlin interface: a cast or test (`x is BufWriter`) of a `bytes.Buffer` fails
   in Go as in Kotlin, a typed collection or function value holds only Kotlin implementers, and a Go function cannot return one. (Before, a Kotlin interface with no
   members of its own, `interface W : io.Writer`, was satisfied by every Go writer in a Go type assertion, which Kotlin does not allow.)
4. **Exceptions.** Through the twin an exception of the member reaches the Kotlin caller as the same object, a thrown `GoError` too (point 1 of amendment P-329: through
   Go it is the Go error, and the caller throws a new, equal `GoError`). Go callers are unchanged: they call `Write`, which runs the twin under `rt.TryImpl`.
5. **P-120 is simplified.** A call from another Kotlin package of a member with a wrapper (`board.update(msg)`) called the Go method because the member was unexported;
   it calls the exported twin now (`board.Update_(msg)`).

Alternative measured and rejected: a cheaper bridge without a closure (`defer rt.CaughtValue(&err)` with named results in the Go method). rt
`BenchmarkGoIfaceCall*` (busy machine, indicative; 0 allocs in all three, pinned by `TestGoIfaceTwinCallAllocatesNothing`): bridged with the closure about 12 to 17 ns,
without the closure about 10 ns, the twin about 3 ns per call. Golden `iface_go_writer_direct_call` (interface, sub-interface, generic, nullable, smart cast, the Go
interface, references, an open class and its `super.write`, an interface that declares the member again, a user `Write_`, an anonymous object, a Go `bytes.Buffer`
behind a Kotlin adapter, exceptions and a thrown `GoError` through the twin and through `fprintf`); the interface goldens show `Write_`.
