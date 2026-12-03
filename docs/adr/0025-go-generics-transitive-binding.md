# 0025 · Go generics, wider conversions and transitive binding

## Status

Accepted (P-19, Q156, Q159, Q160, Q162, Q164 in part; Q158 is the amendment of [ADR-0009](0009-go-binding-stubs.md))

## Date

2026-12-03

## Context

The stubs of S5 name every Go type but call only what has a simple Kotlin form. P-19 widens that: Go generics (`sync.OnceValue[T]`, `atomic.Pointer[T]`) were reported at the call, several results that need a conversion (`bits.Mul32`) and `[][]byte` too, an interface of a package that the program does not import (`net.Conn`, named in `net/http`) was an opaque class, a Go `error` read twice was two unequal wrappers, and an `object` could not implement a Go interface.

## Decision

**1. Transitive binding, one level deep (Q156; owner decision).** After the packages that the program imports are bound (and the packages of the interfaces they implement, Q168), every package that the **exported API** of those packages names in a type (a parameter, result, field, embedded type, constraint or type argument) is bound too and gets a full stub. Their own dependencies stay opaque (ADR-0009 §9). The rule reads the API of the imported packages only, never which members a program calls, so a cache entry (`<pkg>.json`, keyed by package, Go version and `go.mod`) is the same whatever the program does. Only standard packages and packages of the modules of `go.mod` are bound this way (a package of another module would have to be fetched; `unsafe`, `C`, `internal` and `vendor` paths never). If binding the extra packages fails, the build goes on without them (a log line). `GOKT_BIND_TRANSITIVE=0` switches it off until `bind.transitive: 0` of `gokt.yaml` (P-03) exists; `bind.extra: [...]` for deeper packages is P-03 too.
   - Cost: the stub set grows (`tests/e2e/gin_sqlite`: 31 files instead of fewer), and with it the time of the frontend; measured in the Completion note of P-19.

**2. Generic Go functions and types (Q159).**
   - A call of a generic **function** writes the Go type arguments explicitly, from the Kotlin ones, in the order of the Go type parameters (`sync.OnceValue[int](f)`, `cmp.Or[string](a, b)`). The lambda and parameter types are instantiated first, so `() -> T` is `func() int`.
   - The zero value of a generic **type** (`Pointer<String>()`) is `&atomic.Pointer[string]{}`; its members need no type arguments (the receiver decides), `*T` is `T?` (`conv` of a pointer to a type parameter is empty).
   - **A class as a type argument is reported.** Kotlin holds a Go struct as a pointer (`Config` is `*Config`), Go instantiates it by value (`atomic.Pointer[Config]`), and a bare `T` in a signature would then be the struct in Go and the pointer in Kotlin. Numbers, strings, booleans, interfaces and named non-struct types are safe. Struct arguments (and so `atomic.Pointer[Config]`, the main use) are P-26.
   - Still omitted from the stubs: a function whose constraint is a type set (`slices.Sort[S ~[]E, E cmp.Ordered]`, `cmp.Compare`); Q157 stays open.

**3. Several results with conversions, nested byte slices (Q160).** A call with two or three results of which some need a conversion is a function literal that is called at once, which converts the values one by one into the tuple (`func() *rt.Pair[uint, uint] { _t1, _t2 := bits.Mul32(...); return &rt.Pair{...} }()`), and throws the `error` inside (`rt.Check`). Its `fResult` twin is reported. `[][]byte` is `List<List<Byte>>`, converted by `rt.BytesList` / `rt.Int8sList` (the byte slices share memory). Still `!`: arrays, a function value with an `error` or several results, `*int32`, an opaque type held by value.

**4. Go error values (Q162).** `GoErrorBase` has `Equals` / `HashCode`: two wrappers of the same Go error are equal (`io.EOF == io.EOF` is true), Go's `==` of the wrapped errors, false for a non-comparable error type. Reference equality `===` of two reads is still false (a new wrapper per read); caching the wrapper would keep every error alive.

**5. Objects implement Go interfaces (Q164, in part).** An `object` is a final class with one instance, so it implements a Go interface like a class (the wrappers are on its struct). An **open class** and a **Kotlin interface that extends a Go one** are still reported (P-26).

## Alternatives rejected

- **Bind the packages that a program uses transitively** (a call-graph reachability): changes with the program, so the cache entries and the stub text would too.
- **Unlimited depth**: the whole standard library for `net/http`.
- **Struct type arguments written by value with conversions at every `T`**: needs a conversion of every bare `T` in a generic signature (a `T` result is a struct in Go, a pointer in Kotlin); a larger design, P-26.
- **A wrapper cache for `error` values (`sync.Map`)**: unbounded memory for the sake of `===`.

## Consequences

- `Request.url` and every other member of a type that is named in an API one level away is usable (`req.url!!.path`); the build reads more stubs.
- A Go function that was reported for generics or a conversion now compiles; the Go that it generates is checked by `go vet` like all output.
