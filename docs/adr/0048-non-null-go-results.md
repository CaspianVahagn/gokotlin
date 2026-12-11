# 0048 · Non-null Go results: `(T, error)`, functional options and `bind.nonNull`, checked at the call

## Status

Accepted

## Date

2026-12-10

## Context

P-160 (genki finding GK-025). The stubs (ADR-0009, rule 4) type every Go result that can hold `nil` as nullable: a pointer `T?`, an interface `T?`, a func value `(…)?`, a defined func type `Cmd?` (P-154), a channel `Chan<T>?`. Only P-111 / P-127 / P-140 make a few shapes non-null by signature (a single `*T` of the package, a builder step, a channel), trusted without a check. Everything else needs `!!` at the call: `color("#e0def4")!!` (lipgloss), `background()!!` (`context`), `dial(...)!!` (`net`), `stdEncoding!!` (`encoding/base64`), about 15 sites in genki. P-154 added more: `withWidth(30)!!`, `lightDark(dk)!!` (functional options of bubbles / lipgloss) and `cancel!!()` of `context.WithCancel`. Owner decision 2026-12-10: the `T` of a Go `(T, error)` result is non-null (the error is already thrown), and a `gokt.yaml` `bind.nonNull:` list names more symbols.

Go's convention is that a function returns a usable value when it returns no error, and a constructor-like function never returns nil, but nothing in the type says so. A non-null Kotlin type that is `nil` at run time would be dereferenced somewhere later (a Go nil pointer panic in a later statement, or inside a Go library that calls a nil option), far from the call that produced it.

## Decision

1. **Three rules make a result non-null** (`stubgen/PackageStub.signature`, `TypeMapper.nonNullResult`):
   1. **`(T, error)`**: a function or method with exactly one value and an `error` last; the throwing form returns `T`. Not when the doc says that the value is nil without an error (`http.ProxyFromEnvironment`: "A nil URL and nil error are returned if no proxy is defined"); what a doc says about the error or a non-nil value does not count (`Client.Do`: "If the returned error is nil, the Response will contain a non-nil Body"). The doc test is skipped for a method of a Go interface and for the methods that implement one: an override must not be less null-safe than the method it overrides, so both are non-null. Two or three values with an error (`os.Pipe`) keep their nullable components.
   2. **Functional options**: a function of a package whose only result is a defined func type of the same package (or an alias of one), that takes no value of that type and whose doc does not mention nil: `progress.WithWidth(w int) Option` (`type Option func(*Model)`), `lipgloss.LightDark(isDark bool) LightDarkFunc`, `tea.Tick(d, fn) Cmd`. A combinator that takes the type (`tea.Batch(cmds ...Cmd) Cmd`, which returns nil when every argument is nil) stays nullable, as do methods (`Model.Update`), fields and parameters (P-154).
   3. **`bind.nonNull`** in `gokt.yaml`: a list of Go symbols, `<import path>.<Func>`, `<import path>.<Var>` or `<import path>.<Type>.<Method>` (`charm.land/lipgloss/v2.Color`, `encoding/base64.StdEncoding`, `net/http.Request.Context`). Every value result of a listed function or method that can be nil is non-null, and so is a listed package variable. The import path is the longest bound package that the symbol starts with. A built-in list is always on: `context.Background`, `TODO`, `WithCancel`, `WithCancelCause`, `WithDeadline`, `WithDeadlineCause`, `WithTimeout`, `WithTimeoutCause`, `WithValue`, `WithoutCancel`, `net/http.Request.Context`, `os/signal.NotifyContext` (their docs say non-nil, or they construct the value). The list of the project and the lists of its gokotlin libraries (`dependencies:`, P-145) add up: one set of stubs serves all their sources.
2. **What can be made non-null.** A pointer to a bound or opaque type, a pointer to a slice (`MutableList<T>`), a non-empty interface, a defined func type, a func value, a channel. Not: `error` and `any` (their nil is a value: `json.Decoder.Token` returns `nil` for JSON null), a pointer to a basic type (`Int?` is the Go `*int`; `Int` would be another Go type), a pointer to a type parameter, slices and maps (never null in a result anyway), structs by value.
3. **Checked at the call.** Each value that a rule made non-null is checked where Go hands it over, `rt.NonNil(x, "context.Background")`: a nil is a `NullPointerException` with the message `context.Background returned nil where its binding declares a non-null result`, at the `//line` of the Kotlin call. It never travels on as a non-null Kotlin value. The stub carries the positions (`@GoName(nonNull = "0")`, `"0,1"` for both values of `WithCancel`); a destructuring `val (ctx, cancel) = withCancel(bg)` is `ctx, cancel := context.WithCancel(bg)` followed by `rt.NonNilResults("context.WithCancel", ctx, cancel)`, a `Pair` value is built value by value with the check on each. A call used as a statement drops the check (nothing reads the value). The check is a type switch on the value's kind (`reflect`), only on these calls.
4. **Kept nullable on purpose.** The `fResult` twin returns `Result<T?>` (the escape hatch when a Go function does return `nil, nil`), function types keep `(…) -> Pair<T?, GoError?>`, a parameter, a field and an element keep their ADR-0009 / P-154 rules. The P-111 / P-127 / P-140 rules stay as they are (trusted, no check): changing them is not part of this decision.
5. **Configuration.** `bind.nonNull` is parsed with the other keys (`ProjectConfig`); a malformed item is an error with its line. A symbol that names nothing, a constant, an interface method (its implementations would have to be non-null too) or a declaration without a result that can be nil is a warning when the stubs are generated (`gokt: bind.nonNull: 'x' ... (ignored)`), once per build; a default whose package is not bound is skipped silently. The list is applied to the stubs, not to the bind JSON, so the binding cache key does not include it; `gokt.yaml` is part of the build digest (`BuildDigest`) and of the Gradle task inputs, so a change regenerates the stubs and the Go.
6. **User code that breaks.** A `!!`, `?.` or `?:` on such a result is now a compiler warning ("unnecessary non-null assertion"), not an error: remove it. A Kotlin class that implements a Go interface method with a `(T, error)` result must return `T`, not `T?`. A program that relied on getting `null` from a `(T, error)` call without an error (rare, see 1.1) now gets the `NullPointerException`; it uses the `fResult` twin.

## Consequences

- `withCancel(background())`, `parse(url)`, `dial(...)`, `newRequest(...)`, `withWidth(30)`, `lightDark(dark)` need no `!!`; the launcher lists `charm.land/lipgloss/v2.Color` in `launcher/gokt.yaml`. The Go of such a call is `rt.NonNil(rt.Must(url.Parse(s)), "url.Parse")`, about what `!!` produced before (`rt.NotNil(rt.Must(...))`), with the declaration named in the failure.
- Golden `go_nonnull_results` (each form, the twin, a doc that keeps the value nullable), `go_err_discarded` without `!!`; `StubGeneratorTest` (the three rules, the defaults, the warnings); `ProjectConfigTest`; `rt` `TestNonNil`; e2e `go_binder_gaps` with a `gokt.yaml` `bind.nonNull` variable.
- Docs: `docs/dialect.md` ("Nullability of a Go result", project layout), the docs site `interop/calling-go`, `interop/bindings`, `reference/agents.md`.

## Alternatives rejected

- **Trust without a check** (as P-111 / P-127). A nil would surface as a Go panic in a later statement or inside a library (a nil option called by `progress.New`), which is the outcome this decision avoids; a `(T, error)` function that returns `nil, nil` is a real, documented Go pattern.
- **Platform types (`Color!`)**: Kotlin has no syntax for them in source, the stubs are source.
- **Heuristics from the Go source** (no `return nil` in the body, initialised package variables): out of scope of P-160; the binder sees types and docs only.
- **Making the `fResult` twin non-null too**: the twin is the form that can carry `nil, nil` without a crash.
- **Listing interface methods**: the stub of a struct that implements the interface would be a nullable override of a non-null member, which Kotlin rejects.

## Amendment (P-236, 2026-12-11): more built-in symbols, struct fields, slice elements

GK-058 / GK-063 (genki listed nine standard library symbols in two `gokt.yaml` files). Decision 1.3 and 4 change as follows.

- **More built-in symbols.** Each one is never nil because its Go documentation says so, or because it is a constructor that returns the value it builds. A program that sets one of the variables to nil itself gets the `NullPointerException` at the next read.

  | Symbol | Reason (Go doc or source) |
  |---|---|
  | `os.Stdin`, `os.Stdout`, `os.Stderr` | "Stdin, Stdout, and Stderr are open Files pointing to the standard input, standard output, and standard error file descriptors." (`NewFile` of a non-negative descriptor) |
  | `encoding/base64.StdEncoding`, `URLEncoding` | `var StdEncoding = NewEncoding(...)`: "StdEncoding is the standard base64 encoding, as defined in RFC 4648." |
  | `encoding/base64.RawStdEncoding`, `RawURLEncoding` | `StdEncoding.WithPadding(NoPadding)`: "the standard raw, unpadded base64 encoding" (`WithPadding` returns a new `*Encoding`) |
  | `encoding/base32.StdEncoding`, `HexEncoding` | `var StdEncoding = NewEncoding(...)`, "HexEncoding is the “Extended Hex Alphabet” defined in RFC 4648" (base32 has no raw variables) |
  | `net/http.MaxBytesReader` | "MaxBytesReader's result is a ReadCloser" (it returns `&maxBytesReader{...}`) |
  | `crypto/hmac.New` | "New returns a new HMAC hash using the given hash.Hash type and key." |
  | `net/http/httptest.NewRequest` | "NewRequest wraps NewRequestWithContext using context.Background." (it panics instead of returning nil) |
  | `net/http/httptest.NewRecorder`, `NewServer` | "NewRecorder returns an initialized ResponseRecorder", "NewServer starts and returns a new Server" |
  | `bufio.NewScanner`, `NewReader`, `NewWriter` | "returns a new Scanner to read from r", "returns a new Reader", "returns a new Writer" (or the argument when it already is one) |
  | `bytes.NewBuffer`, `bytes.NewReader`, `strings.NewReader` | "creates and initializes a new Buffer", "returns a new Reader reading from b / s" |
  | `os.ReadDir`, `io/fs.ReadDir` (the elements) | "returning all its directory entries sorted by filename" / "returns a list of directory entries": the entries are values that the read made |
  | `net/http.Request.URL` (a field) | "For server requests, the URL is parsed from the URI supplied on the Request-Line"; `NewRequest` sets it for client requests |

  `httptest.NewRecorder` / `NewServer`, `bufio.New*`, `bytes.New*` and `strings.NewReader` are non-null by signature already (P-111 / P-127: the only result is a pointer to a struct of the package, the doc does not mention nil). Listing them makes no difference to the stub or the Go code today; it keeps them non-null if a later Go doc mentions nil.
- **Struct fields** (decision 1.3). A `bind.nonNull` symbol may name a field, `<import path>.<Type>.<Field>` (`net/http.Request.URL`). Its property is non-null (`url: URL`) and each read is checked like the read of a listed variable, `rt.NonNil(r.URL, "http.Request.URL")`. A write takes no `null`. A promoted field is the same Go field: `Outer.url` of a struct that embeds `Request` is non-null too. A field whose type cannot be nil (`Request.Method`) is the warning `is a field whose type cannot be nil (ignored)`. `gokt.yaml` needs no new syntax: the shape is the one of a method.
- **Slice elements** (decision 4 narrowed). A listed function or method whose value result is a slice of elements that can be nil (an interface, `[]DirEntry`) returns non-null elements: `readDir(name): List<DirEntry>`. The `fResult` twin keeps `Result<List<DirEntry?>>`. The call checks every element: `rt.NonNil` of a slice loops over it, and a nil element, a typed nil in an interface included, is the `NullPointerException` "os.ReadDir returned a nil element where its binding declares non-null elements". A nil slice is still an empty list. Slices of pointers and functions have non-null elements already (ADR-0009). Slices of `error`, `any` or `[]byte` are not changed. Only listed declarations get this: the `(T, error)` rule and the functional options leave elements as they were.
- **Kept.** Interface methods still cannot be listed. `bind.nonNull` still cannot remove a built-in symbol.
- **Tests.** `StubGeneratorTest` ("P-236 ..."), `rt` `TestNonNil` (elements), golden `go_nonnull_stdlib` (no `!!` on each symbol, a leftover `!!` still compiles, `readDir` elements, `req.url`, `maxBytesReader`), e2e `http_dsl` (`r.url.path`). The goldens `go_field_writes`, `go_func_field_reads`, `go_transitive`, `http_dsl`, `http_dsl_smoke` dropped their `req.url!!` / `newRequest(...)!!`. The launcher's generated Go (`gokt/`) reads `os.Stdout` / `Stderr` / `Stdin` through `rt.NonNil`.
