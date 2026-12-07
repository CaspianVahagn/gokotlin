# 0009 · Go binding stubs: the mapping decisions of S5-04

## Status

Accepted

## Date

2026-12-02

## Context

S5-04 generates `external` Kotlin stubs from the `gokt-bind` JSON (plan S5.3, spec `06-go-interop.md#stub-mapping`). The plan table leaves open how a Go signature that Kotlin has no direct form for is written: `Tuple2` (no such type), unsigned and 32-bit integers (D3: no unsigned types in the 0.1.0 stdlib), nullability of pointers and interfaces, `[]T` that Kotlin may modify (ADR-0004 §6), packages whose path has dots, and what S5-07 needs to know about a call.

## Decision

1. **Packages and files.** Go import path `a/b.c/d` is `package go.a.b.c.d`; every segment is split at its dots, a character that an identifier cannot have becomes `_`, a Kotlin keyword is in backticks (`go.x.\`in\``). One file per Go package: `<bindings>/go/<import path>.kt` (`build/gokt/bindings/go/net/http.kt`). The header line says the file is generated; the directory `go/` is rewritten on every run (stale stubs vanish).
2. **Names.** Functions, methods, fields and variables are lowerCamel with the acronym rule `ServeHTTP` -> `serveHTTP`, `URL` -> `url`, `HTTPServer` -> `httpServer`; types and constants keep their Go name. When a name is taken in its scope (or is `copy`, `toString`, `hashCode`, `equals` in a class) the Go spelling is used, then the Go spelling with `_` appended. A blank parameter is `p<index>`.
3. **Multiple results.** `Tuple2` of the plan is the stdlib `Pair` (ADR-0007), three results are a `Triple`; more than three are omitted with a comment. A trailing `error` is not a value: the function throws `GoError`, and `fResult` (same parameters) returns `Result<R>`. This holds for every shape: `error` only is `Unit` and `fResult(): Result<Unit>`, `(A, B, error)` is `Pair<A, B>` and `Result<Pair<A, B>>`. A method of a Go *interface* has no `fResult` twin (a Kotlin class implementing the interface would have to implement it). Inside a *function type* the results are values (`func() (int, error)` is `() -> Pair<Int, GoError?>`): a function value cannot throw through Go.
4. **Nullability.** A pointer is `T` as a parameter, `T?` as a result or a field; a pointer to a basic type is the nullable Kotlin type (`*string` is `String?`, which gokotlin already represents as `*string`), a pointer to a slice is `MutableList<T>` (ADR-0004). An interface (a declared interface, `error`, `any`) is nullable everywhere, because a Go caller passes and receives `nil` (`http.ListenAndServe(addr, nil)`), except for the parameters of Go callbacks and of interface methods (and so of the methods that implement them): Go hands Kotlin a non-nil value there, and the override of a method must have the signature of the method it overrides. Function types and channels are non-null as parameters, nullable as results and fields. `error` is `GoError?`.
5. **Collections.** `[]T` is `List<T>` as a parameter or result and `MutableList<T>` as a field or package variable (the place that Kotlin may modify, ADR-0004 §6: the stub is the `*[]T` of the field); `map[K]V` is `Map` / `MutableMap` the same way; `[N]T` is `Array<T>`; `chan T`, `<-chan T`, `chan<- T` are `Chan<T>`, `RecvChan<T>`, `SendChan<T>` (S5-06; `chan struct{}` is `Chan<Unit>`).
6. **Integers.** *(Amended by P-07, see the amendment at the end: the unsigned types now have Kotlin counterparts.)* Go has types that Kotlin does not (D3: no unsigned types in the 0.1.0 stdlib; `int32` is not `Int`, which is `int`). A stub uses the signed Kotlin type of the same width: `int`, `uint`, `uintptr`, `int32`, `uint32` -> `Int`; `int8`, `uint8`, `byte` -> `Byte`; `int16`, `uint16` -> `Short`; `int64`, `uint64` -> `Long`; `rune` -> `Char`; `float32` / `float64` -> `Float` / `Double`. The exact Go type stays in the bind data, not in the stub: S5-07 converts at the call and Q155 records that a `[]byte` is a `List<Byte>`. An integer constant beyond 32 bits is a `Long` (`const val x: Int = 4294967296` does not compile).
7. **Types.** A struct is `external class` with a zero-value constructor, its fields as `var` properties, its methods, and `copy()`. A named non-struct type is an `external class` with its methods; a named function type also has `operator fun invoke` (`cancel()`). An interface is `external interface` with the full method set; a type has the interfaces of its `IMPLEMENTS` data as supertypes (generic and unbound interfaces left out; an interface only extends an interface with strictly fewer methods, so two with the same set do not extend each other) and marks the methods of those interfaces `override`. Embedded fields and methods are promoted into the struct nearest-first; a name that the struct declares, or that two embedded types of the same depth declare, is not promoted. An alias is a `typealias`. A constant of a basic type is `const val`, of a named type `external val`; a variable is `external var`.
8. **Omitted API.** A Go type with no Kotlin form (`unsafe.Pointer`, complex numbers, a struct or an interface with methods written in place, a type-set constraint, a constant that does not fit) drops the one declaration that mentions it, with `// omitted: <what>: <reason>`; it is never a frontend error. A constraint that is a method interface is the Kotlin upper bound; `any` and `comparable` have none.
9. **Opaque types.** A named type that the stubs mention and no bound package declares (`time.Time` when `time` is not bound, an unexported type) is an `external class` without members in the file of its package, one type parameter per type argument seen.
10. **Standard type names.** A package that declares a type with the name of a Kotlin standard type (`math/big.Int`) writes the standard type fully qualified in that file (`kotlin.Int`); otherwise the bare names.
11. **What S5-07 reads.** Every declaration has `@gokotlin.GoName(name, pkg, recv, error, asResult, results, via)` (`stdlib/src/gokotlin/GoName.kt`): the Go name, the import path, the receiver kind of a method (`value`, `pointer`, `interface`), the Go-side shape (`error`, number of values), whether it is the `Result` twin, and the embedded field a promoted member comes through.
12. **Wiring.** `FrontendOptions.stubSources` hands the stub files to the frontend next to the stdlib: they are analysed, they are not user files (no Go is generated for them). The driver's `Driver.compile(..., stubs = ...)` passes them on.

## Consequences

- Kotlin code can name every type and call every signature of a bound Go package in the frontend (`StubFrontendTest` compiles the S5-01 set with zero errors); generating the Go for those calls, the conversions of 6 and the `error` -> exception wrapper is S5-07.
- Docs: `docs/dialect.md` ("Calling Go") and `docs/spec/06-go-interop.md` (`Tuple2` is `Pair`) are updated.
- Known limits (open questions): unsigned values above the signed range, `[]byte` as `List<Byte>` (no `String` / `ByteArray` helpers yet), a `Kotlin` implementation of a Go interface cannot implement `fResult`, generics only as far as Go's own (no variance).

## Alternatives rejected

- **A new `Tuple2` / `Tuple3` class.** `Pair` / `Triple` exist (ADR-0007, destructuring works) and are the Go `rt` types already.
- **`UInt` / `UByte` for the unsigned types.** They do not exist in the stdlib (D3 is a plan entry); adding them is a larger change than this ticket, and the stub can be regenerated when they do.
- **Nullable pointer parameters everywhere.** Most Go pointer parameters are non-nil; `T?` everywhere makes every call site check for null. The few that accept `nil` are interfaces, which are nullable.
- **`MutableList` for every `[]T` result.** It boxes the slice (`&s`) at every call, and most results are read only; `toMutableList()` makes one when needed.
- **A `fResult` on interface methods.** It would be an abstract member that every Kotlin implementation has to write.

## Amendment (P-07, 2026-12-03): unsigned integers

P-07 adds `UByte`, `UShort`, `UInt` and `ULong` to the stdlib (D3, `stdlib/src/kotlin/Unsigned.kt`), so §6 and the rejected alternative "`UInt` / `UByte` for the unsigned types" no longer hold. The stubs map (Q155):

| Go | Kotlin | Conversion at the call (`params` / `returns` of `@GoName`) |
|---|---|---|
| `uint`, `uint32` | `UInt` | none for `uint` (the same Go type); `uint32` is converted (`uint32(x)`, `uint(f())`) |
| `uint8`, `byte` (a lone value) | `UByte` | none |
| `uint16` | `UShort` | none |
| `uint64` | `ULong` | none |
| `uintptr` | `ULong` | `uintptr(x)` / `uint64(f())` (token `uintptr`) |
| `int32` | `Int` | unchanged: `int32` |
| `int8` / `int16` / `int64` | `Byte` / `Short` / `Long` | none |

- **`[]byte` is still `List<Byte>`** (S5-07: the `[]int8` that `ByteArray`, `encodeToByteArray()` and `decodeToString()` share, converted to the Go `[]byte` at the call with `rt.Bytes` / `rt.Int8s`). Only a slice whose element is `uint8` / `byte` keeps `Byte`; `[]uint16`, `[]uint64` and `[]uint` are `List<UShort>`, `List<ULong>` and `List<UInt>` (the same Go slice type, no conversion); `[]uint32` has no conversion yet (`!`). An array `[N]byte` is `Array<UByte>` (not callable, as before). A lone `byte` is `UByte`, because Go's `byte` is unsigned and `UByte` loses nothing, while `Byte` made `255` read as `-1`.
- **`uint` is `UInt`, which is 64-bit** like `Int` (D1, D3): the Go `uint` and Kotlin's `UInt` are the same type, so no conversion is needed, and `uint32` is the only one that converts (widening to `uint`, narrowing back on the way into Go).
- **Constants** of an unsigned type are unsigned literals (`const val Flags: UByte = 255u`); a `UInt` constant beyond 32 bits is a `ULong` (the Kotlin frontend types a literal above 2^32-1 as `ULong`, the same rule as `Int` beyond 32 bits being `Long`), and a `uint64` constant above `Long.MAX_VALUE` is no longer omitted.
- **Bind data.** The bind JSON and the `GoBindings` cache keep the exact Go type, so the cached data does not change shape and `BindingCache.DATA_REVISION` stays 2 (the stub text is generated from it on every run).
- Changes of existing cases: `tests/golden/go_bytes_string` (`writeByte(100u)`, `formatUint(255uL, 2)`, `onesCount32(255u)`, `reverse8(1u)`, whose result is now `128`, not `-128`) and `go_unsupported` (`mul32(3u, 4u)`) take unsigned arguments. New: `tests/golden/go_unsigned` (`hash/crc32`, `math/bits`, `strconv`).

## Amendment (P-19, 2026-12-03): nullable pointer parameters, transitive packages

Owner decision of 2026-12-03, [ADR-0025](0025-go-generics-transitive-binding.md) for the rest of P-19.

- **§4 is reversed for called functions (Q158).** A pointer parameter of a Go function or method that Kotlin **calls** is nullable: `func Exp(x, y, m *Int) *Int` is `fun exp(x: Int?, y: Int?, m: Int?): Int?`, `func (c *Client) Do(r *Request)` takes `Request?`. Go accepts `nil` there more often than the heuristic knew (`big.Int.Exp` with no modulus, `tls.Config` of a transport), a non-null argument needs no check, and `f(g())` with a `T?` result needs no `!!`. A nil that Go cannot take is a Go run-time panic, which becomes a Kotlin exception (P-11). The rejected alternative "nullable pointer parameters everywhere" of this ADR is withdrawn for this case only. What stays non-null: a pointer inside another type (`[]*T` is `List<T>`, a map key or value, a type argument, a variadic element), the parameters of **interface methods and callbacks that Kotlin implements** (`Pos.RECEIVED`: Go hands Kotlin a non-nil value there, and an override must keep its signature), results and fields (nullable as before). `*string` and `*int` stay `String?` and `Int?`; a pointer to a slice is `MutableList<T>?` (`nil` is `null`, ADR-0019).
- **Transitive packages, one level deep (Q156), see ADR-0025.** §9 (opaque types) now applies to the packages two levels away.
- **Bind data.** The JSON does not change shape; `BindingCache.DATA_REVISION` is 3 because the stub set of a binding grew (the cache is rebuilt once).

## Amendment (P-60, P-64, P-65, P-66, P-68, 2026-12-04): interop gaps found by the native launcher

- **Named integer types (P-64).** The stub class of a named Go type whose underlying type is an integer (`FileMode`, `Duration`, `Signal`) gets `constructor(value: Int)` and `constructor(value: Long)` (`@GoName(recv = "convert")`, the Go conversion `os.FileMode(420)`), `toInt()` / `toLong()` (`int(x)`, `int64(x)`), and the operators `plus` / `minus` (same type) and `times` / `div` (an `Int` or a `Long`; `@GoName(name = "*", recv = "operator")`, written as the Go binary operator, a number that is no literal converted to the type first: `time.Second * time.Duration(n)`). A Go method that already took the Kotlin name keeps it and the member is left out. P-74 adds `compareTo` (`d > time.Second` is the Go comparison; a `compareTo` call by name is a diagnostic), the infix `or` / `and` / `xor` of the same type (`|` `&` `^`), `inv()` (`^x`) and the infix `shl` / `shr` with an `Int` count (`<<` `>>`, the count is not converted); the stub data is unchanged, so `BindingCache.DATA_REVISION` stays 4. A conversion between two named types is not generated.
- **Interfaces satisfied across packages (P-66).** `gokt-bind` records on an exported interface the named non-struct types of the packages that its own package imports directly and whose value method set satisfies it (`implementedBy`, `os.Signal` lists `syscall.Signal`; `syscall` cannot name `os.Signal`, so its own `implements` lacks it). The stub generator makes the interface a supertype of such a type when both are bound. `BindingCache.DATA_REVISION` is 4.
- **Nullable leading slice (P-68).** The first parameter of an append-style function (first parameter and first result are the same slice type; named `Append...` or documented as appending) is `List<T>?`; `null` is Go `nil` (`h.Sum(nil)`). The overrides of such an interface method keep the nullable parameter.
- **Function values with an `error` (P-65).** The conversion token of a Go function type that Kotlin's function type does not match is `fn:<param tokens separated by ;>><result token>` (parameters `error`, `bytes` or none, result `error` or none), written for fields and parameters; the call codegen wraps a Kotlin lambda in a Go function literal that converts the arguments and the result. Reading a field of such a type stays reported. A slice field takes a `MutableList` (`cmd.Env = *list`).
- **Binding scan (P-60).** The binder finds `import go.x.y.name as Alias` and a qualified `go.x.y.name` in the code; an unbound package is reported by the driver as `the Go package of '...' is not bound` instead of `Unresolved reference 'go'`.

## Amendment (P-75, P-76, P-78, 2026-12-04): structs as implementers, function reads, named integer equality

- **Structs satisfy interfaces of another package (P-75).** `implementedBy` (P-66) also lists the exported non-generic structs of the packages that the interface's package imports directly whose *pointer* method set satisfies the interface (`net/http.File` lists `os.File`): a stub class of a struct is the Go pointer `*T`, so a pointer receiver is the normal case. Named non-struct types stay by value method set (a Kotlin value of such a type is not addressable). `BindingCache.DATA_REVISION` is 5. Golden `go_implemented_by_struct`.
- **Reading a function field (P-76).** A Go function value whose conversion token is `fn:...` is read as a Kotlin lambda of the declared type, the inverse of the wrapper of the write direction (`rt.ErrorOf` / `rt.Bytes` for the arguments, `rt.WrapError` for the result, nil is `null` for a nullable type). The `error` result is returned as a `GoError?`, not thrown. Golden `go_func_field_reads`.
- **`MutableList` fields stay copies (P-76, Q383).** Assigning a list to a Go slice field stores the slice at that moment; a later `add` to the Kotlin list is not seen by Go. Reading the field gives the field's own `MutableList` (a pointer to it). A live view would need a write-back on every `add` of a Kotlin variable, which the representation of ADR-0004 does not have.
- **Equality of named integers (P-78).** `a == b` / `a != b` of two values of a named Go integer type are the Go `==` / `!=` (P-74 gave the ordering and the bit operations).

## Amendment (P-47, 2026-12-04): arrays, function values with several results, tuple results of `fResult`

- **Arrays.** The conversion token `bytes[N]` (`[N]byte`) and `arr[N]` (an array of a primitive that needs no conversion) is a `List<Byte>` / `List<T>` copy in Kotlin: a result is sliced from a temporary (`func() []int8 { _t1 := f(); return rt.Int8s(_t1[:]) }()`), a parameter is `[N]T(list)` (Go 1.20: shorter lists panic). Other arrays keep `Array<T>` and the token `!`.
- **Function values.** The `fn:` token takes several result tokens separated by `;` (`fn:>;error`): two or three results are the `Pair` / `Triple` of Kotlin in both directions; a `[]byte` is a result token like `error`.
- **Precise `!` tokens.** `!*int32` (a pointer to a Go integer with no Kotlin type) and `!?pkg.Name` (a type by value of an unbound package) are `!` with the reason in the diagnostic.
- **`fResult` of converted tuples.** `rt.ResultFailureOf[T](err)` is the failure; the success is the converted tuple (`convertedTuple` serves both forms).
- **`===` of an `error`** stays reported (Q162 closed by design).

## Amendment (P-107, P-108, 2026-12-07): pointers to variables, generic structs as values

Found by the huh spike of P-102 (Q457..Q460).

- **A `*T` parameter that receives a `var` gets its address (P-107, Q457).** A stub parameter `*string`, `*bool`, `*int`, ... is `String?`, `Boolean?`, `Int?`. A call that passes a non-null **`var`** (a local, a property of a class of the program, a field of a Go struct) writes `&x` / `&recv.Field`: the Go function writes into the variable itself, which lives on the heap as Go's escape analysis decides (a variable that a closure captured stays the same variable). No new Kotlin spelling: the plain argument is unambiguous, because a nullable value (`String?`) is already the pointer and is passed as it is. A non-null **`val`** (a local, a parameter, a `val` property of a class of the program) is a **diagnostic** (`unsupported: the value `x` ... is passed to the pointer parameter ... which may write through it`): `rt.Ptr(x)` would be a pointer to a copy and a write through it would be lost silently. A constant or any other expression (`intVar(0, ...)`, `f(a + b)`) stays `rt.Ptr(v)`: there is no variable to write back to. To pass a copy of a `val` on purpose, give it the nullable type (`val c: String? = x`) or an expression.
- **Generic Go structs are values (P-108, Q458).** `*Select[T]` (a result or receiver) is the pointer that every stub class is, `Option[T]` by value is held as a pointer (`val`, a copy at the call), and a generic Go interface (`Accessor[T]`) as a parameter or result is the interface; the type arguments must be ones that Kotlin writes as the same Go type (a type parameter, `string`, a number, a class, an interface), otherwise the call is reported as before. A class as the type argument is its pointer where the Go type uses the parameter bare: `newSelect<Jdk>()` is `widgets.NewSelect[*Jdk]()`. Where the Go type uses the parameter both as `*T` and bare (`Select[T].Value(*T)`), a class argument would need a `**Jdk`, which Kotlin has no value for: the call of that member is reported (use an `Accessor<Jdk>`, a `String` or a number).
- **Generic types implement interfaces (P-108, Q459).** `gokt-bind` checks a generic non-interface type over its own type parameters (`Select[T]`): an interface that its method set satisfies for every type argument is recorded, so the stub reads `class Select<T> : Field` and `newGroup(select)` type checks. A generic interface is still left out of `implements`.
- **A Kotlin class implements a generic Go interface (P-108, Q460).** `class Cell : Accessor<String>` already compiled; the assertion that Go checks is now `var _ widgets.Accessor[string] = (*Cell)(nil)` (it was `Accessor[T]`, which did not compile). Passing the object where `Accessor<String>?` is expected works.


## Amendment (P-115, 2026-12-07): slices of structs by value, a generic class that implements a generic Go interface

Found by the DSL of P-102a (Q464, Q465).

- **Token `vals` (Q465).** A Go slice whose element is a struct by value (`[]Option[T]`, `[]image.Point`) is a `List` of pointers in Kotlin (`[]*Option[T]`). A parameter or variadic element converts with `rt.DerefAll`, a result with `rt.PtrAll` (a copy each, a nil slice stays nil), the result of a function value (`func() []Option[T]`, token `fn:>vals`) is converted back with `rt.DerefAll`. A spread `f(*list.toTypedArray())` into a variadic of structs by value is `f(rt.DerefAll(list)...)`; a spread mixed with other elements stays reported. A generic interface with a slice type argument (`Accessor[[]T]`) is a plain argument (`Accessor<List<T>>`).
- **A generic class implements a generic Go interface (Q464).** Allowed for a final generic class when every method of the Go interfaces it reaches is direct (the Kotlin member has the Go signature, so no wrapper is written). The assertion cannot be a package variable (it would name `T`): `func _[T any]() { var _ widgets.Accessor[T] = (*Answer[T])(nil) }`. A Kotlin type parameter has no `comparable` bound in Go, so it cannot be the type argument of a Go `Select[T comparable]`; a class such as `Choice<T>` can (a pointer is comparable). Open, abstract or wrapper-needing generic classes stay reported.
