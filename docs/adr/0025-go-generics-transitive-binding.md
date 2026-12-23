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

**5. Objects implement Go interfaces (Q164, in part).** An `object` is a final class with one instance, so it implements a Go interface like a class (the wrappers are on its struct). An **open class** and a **Kotlin interface that extends a Go one** were reported here; see the amendment of P-46 below.

## Alternatives rejected

- **Bind the packages that a program uses transitively** (a call-graph reachability): changes with the program, so the cache entries and the stub text would too.
- **Unlimited depth**: the whole standard library for `net/http`.
- **Struct type arguments written by value with conversions at every `T`**: needs a conversion of every bare `T` in a generic signature (a `T` result is a struct in Go, a pointer in Kotlin); a larger design, P-26.
- **A wrapper cache for `error` values (`sync.Map`)**: unbounded memory for the sake of `===`.

## Consequences

- `Request.url` and every other member of a type that is named in an API one level away is usable (`req.url!!.path`); the build reads more stubs.
- A Go function that was reported for generics or a conversion now compiles; the Go that it generates is checked by `go vet` like all output.

## Amendment (P-26, 2026-12-04): struct type arguments, core types, `fResult` on interfaces

Decision 2 left "a class as a type argument is reported" for P-26. It is replaced by the third way of the P-26 review, with the owner's decisions 1 to 3 (no conversion is written anywhere):

- **The Go type argument follows the signature (Q159).** `gokt-bind` already keeps the shape (`pointer` of `typeparam` against bare `typeparam`), so the JSON and `BindingCache.DATA_REVISION` are unchanged. The stub generator classifies every Go type parameter of a function or generic type by its use in the signature: only as `*T` (`atomic.Pointer[T]`), bare, or both. `@GoName(typeParams = "...")` carries one token per Go type parameter: `*` writes a class argument as the struct (`atomic.Pointer[Config]`; Kotlin's `Config?` is that `*Config`, so `T?` needs no conversion), the plain token as the pointer `*Config` (`slices.SortFunc[[]*Config, *Config]`; a `List<Config>` is a `[]*Config`), `!` reports a class argument at the call (and `Pointer<Config>()`). An argument of another generic type counts as a bare use (`weak.Make(ptr *T) Pointer[T]` is mixed). Arguments that are not classes (numbers, strings, interfaces, named non-struct types) are unchanged by the token. The mapping of a stub class to its Go type (`TypeMapper.goTypeArgument`) and `GoCalls.goTypeArguments` / the zero-value constructor read the same tokens.
- **Core types (Q157).** A type parameter whose constraint is exactly `~[]E` or `~map[K]V` (also `interface{ ~[]E }`) is not a Kotlin type parameter: the stub writes `List<E>` / `Map<K, V>` where it occurs (`slices.Sort[S ~[]E, E cmp.Ordered]` is `fun <E : Comparable<E>> sort(x: List<E>)`), and its token (`[]E`, `map[K]V`) tells the call to write the Go slice or map type of the Go arguments of the others (`slices.Sort[[]int, int](x)`). `cmp.Ordered` is the bound `kotlin.Comparable<T>` (owner decision 3). Every other type set (`~int | ~string`, a core type that is not built from type parameters) is still omitted from the stub with the reason as a comment.
- **`fResult` on interfaces (Q157, owner decision 2).** A failing method of a Go interface has an inline extension function in the stub (`fun Reader.readResult(p): Result<Int>` = the plain method inside `try`, a `GoError` becomes `Result.failure`). It needs no change of the call lowering (the inlined body calls the interface method), an implementing Kotlin class implements the plain method, and a method that a super-interface of the stub already has gets no second twin. Rejected: a default body in the `external interface` (not allowed) and an `external` extension (not allowed).
  - **P-441 (2026-12-23)**: the twin is an `external` extension after all (the diagnostic is suppressed in stub files); the inline form stays for generic interfaces, see the P-441 amendment of [ADR-0009](0009-go-binding-stubs.md).
- **`iter.Seq` (decision, Q157).** A generic Go function type stays an external class with `invoke`; a function that takes or returns one is reported at the call (the value is not convertible to a Kotlin `Sequence`: the Go value is a function that takes a `yield`, the Kotlin one an iterator). A conversion in both directions is P-80.
  - **P-80 (2026-12-04)**: reversed. `Sequence<T>` already is `iter.Seq[T]` (ADR-0023), so the stub generator writes `iter.Seq[V]` as `Sequence<V>` (no conversion) and `iter.Seq2[K, V]` as `Sequence<Pair<K, V>>` (the `seq2` token: `rt.Seq2ToPairs` for a result, `rt.PairsToSeq2` for a parameter); the classes `go.iter.Seq` / `Seq2` are no longer generated. No `iter.Pull` is involved (no goroutine to leak) except where the user calls `iter.pull` themselves.
- **Still reported:** a class as the argument of a type parameter that is used both ways, an interface type argument of `atomic.Pointer` is not examined (Kotlin's `Reader?` is the interface value, Go's `*io.Reader` a pointer to one; see Q403).

## Amendment (P-46, 2026-12-04): open classes and Kotlin interfaces implement Go interfaces (item 5)

Owner decisions 1 and 2 of P-46 are the defaults, so there is no new ADR:

- **The Kotlin member is the Go method where the signatures match; a converting wrapper only where they differ** (decision 1). Nothing changed for a final class: a member that needs `error` or `[]byte` conversion is the unexported Kotlin method (`write`) and the exported wrapper (`Write`) calls it; the case-by-visibility naming (D22) is what keeps the two names apart.
- **The wrapper of an open class lives on `XBase` and calls through `self`** (decision 2): `func (s *SinkBase) Write(p []byte) (int, error) { return rt.Try(func() int { return s.self.write(rt.Int8s(p)) }) }`. A subclass embeds `SinkBase` and inherits it; its override of `write` is a virtual method (`self.write`), so it is what Go runs. An override of a member whose open class already has the wrapper gets none.
- The Go interface type of an open class (`Sink`) and a Kotlin interface that names a Go interface embed it (`io.Writer`), so their values are Go values of it; the assertion `var _ io.Writer = (*SinkBase)(nil)` is written for the open class (not an abstract one), for every subclass that the program declares, and for every implementer of the Kotlin interface.
- **Reported**: a member that overrides a Kotlin member and a wrapped Go method (the exported Go name would have two signatures), a Go method that a class only inherits from a Kotlin superclass that does not implement it (Q165), two Go interfaces whose same-named methods differ in the signature (golden `go_iface_open_unsupported`), a generic class, an abstract member that implements a Go method.
