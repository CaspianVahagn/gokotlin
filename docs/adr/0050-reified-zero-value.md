# 0050 · `zeroValue<T>()`: Go's zero value of a reified type parameter

## Status

Accepted

## Date

2026-12-13

## Context

P-289, spec 08 X5 (section 0.5, row X5 of 0.7). The workflow DSLs of spec 08 need a target that Go fills, typed by the caller: `decodeJson<List<X>>()` and `queryValue<Long>()` (P-290) are, in Go, `var v []X; json.Unmarshal(b, &v)` and `var n int64; row.Scan(&n)`. The spec writes the wish as "`var v: T` -> Go `var v T`" in an inline function with a reified `T`.

Plain Kotlin cannot say it. A local `var v: T` without an initialiser may not be read before it is assigned (`UNINITIALIZED_VARIABLE`), and `ptr(v)` reads it. `lateinit var` takes no primitive and no nullable type, and gokotlin's `lateinit` is the holder `rt.Lateinit[T]`, not a plain Go variable. Accepting the uninitialised read in gokotlin would mean dropping a frontend error of the unmodified Kotlin compiler (ADR-0001), for every type and every function, and IntelliJ would still mark it red (ADR-0010).

The zero value of the type is not always a Kotlin value of the type. A class of the program is a pointer in Go (`*User`): its zero value is nil, which Kotlin types non-null, and an object that Go makes through the pointer (`json.Unmarshal` of `&v`, `new(User)`) skips the constructor, the property defaults and `init` (spec 08 section 0.5). A Go struct is also held by its pointer, a non-null Go interface or function type is nil, and a `MutableList` (`*[]E`) or `MutableMap` (a map that panics on a write) is unusable at its zero value.

## Decision

1. **The surface is a stdlib function, `zeroValue<T>()`**, in package `kotlin` (no import, next to `ptr`, `deref`): `public inline fun <reified T> zeroValue(): T`, bodyless. The idiom is

   ```kotlin
   inline fun <reified T> decode(text: String): T {
       var v = zeroValue<T>()
       unmarshal(text.toByteArray(), ptr(v))
       return v
   }
   ```

   It is plain Kotlin for the frontend and the IDE. `T` is reified, so the frontend requires a reified type (or a concrete one) at every call: a plain `<T>` gets `Cannot use 'T' as reified type parameter`. After the inliner, `T` is the type of the call site.
2. **IrToGo emits it.** A variable initialised with it (behind an implicit cast at most) whose Go type is the type argument's is Go's `var v T`; anywhere else the call is `*new(T)`. A Go struct is the zero struct `&pkg.T{}` in both places (what `T()` makes, a non-null value), so `ptr(v)` is a `**T` that `encoding/json` and `database/sql` fill.
3. **Which types have one** (`codegen/ZeroValues.kt`): the primitives and `String`; a named Go number type (it has the conversion constructor) or slice type (the empty constructor of P-158); a Go struct; every nullable type whose Go form has nil as null (a box `*int64`, a Go struct pointer, a nullable collection, `Any?`).
4. **Everything else is a diagnostic at the call**, `.kt:line:col` of the call of the inline function in the program's file (ReturnableBlocks gives inlined code the offsets of the outermost call site), reported once per call site: a type of the program, nullable or not (class, interface, enum class, object; spec 08 section 0.5: pass an instance, `text.decodeJson(User())`), a mutable collection, a non-null `Any`, function type, array or named Go map or function type, a generic Go type, and a type parameter (the Go function that an inline function gets when a reference `::f` names it). A Go interface never arrives: an external interface is no reified type argument for the frontend.

## Consequences

- P-290 builds `decodeJson<T>()` and `queryValue<T>()` on it; the Go is the spec's `var v T` and `&v`. Golden `reified_zero_value` covers the kinds (Int, Long, Double, Boolean, String, List, Map, a Go struct, a named Go number type, nullable forms; in a loop, a `try`, a lambda, a top-level property, an inline function over another), golden `reified_zero_value_class` the diagnostics.
- The elements of a `List<User>` are still made by Go, with Go zero values and no Kotlin defaults (Q681); the rule rejects only the class as `T` itself, as spec 08 does.
- `ptr(v)` of a non-null Go struct variable lets Go store nil (`json.Unmarshal` of `null`), as for any class variable since P-152 (Q708); documented.
- The stdlib convention "declare inline type parameters plain" (stdlib README) has one exception: a function that calls `zeroValue<T>()` declares `T` reified, since the frontend checks it.

## Alternatives rejected

- **`var v: T` without an initialiser, accepted by gokotlin.** Needs a frontend error to be dropped for one shape of code, in `frontend-bridge`, and stays red in the IDE; the rule "a local is assigned before it is read" would no longer hold in gokotlin code.
- **`lateinit var v: T`.** Kotlin forbids it for primitives and nullable types, and gokotlin's `lateinit` is `rt.Lateinit[T]`, not the Go variable that `&v` needs.
- **A `@GoIntrinsic("*new($T0)")` template.** Gives `v := *new(int64)` rather than `var v int64`, has no place to reject a class `T`, and would give a nil `*T` for a Go struct.
- **The zero value of a class as `&User{}` or `NewUser()`.** `&User{}` skips the defaults and `init` just as `new(User)` does; a constructor call needs arguments that only the program knows. The target form `decodeJson(User())` keeps the defaults.

## Amended in P-410 (Q710)

- Point 2: outside a variable initialiser the call is still `*new(T)`, but where the value is only stored (the value of `=` / `:=`, of `var`, of `return`, an element of a composite literal) `GoTidy` writes the Go literal of `T`: untyped (`return 0`, `return nil`) when the declared type that takes it is `T`, otherwise a literal of exactly that type (`x = int64(0)`, `(*int64)(nil)`, `""`, `false`, `0.0`). As an operand, an argument, an index or the operand of `&` it stays `*new(T)`: a literal there is a constant that Go checks at compile time (`n / int64(0)`, `uint(0) - 1`, `""[0]` are compile errors where Kotlin throws or wraps at run time), and `&` needs a variable.
- Point 4: a non-null array (`IntArray`, `Array<T>`) and a read-only `Set` / `Map` of hash-stored keys (`*rt.HashSet` / `*rt.HashMap`, P-25) are no longer rejected: their zero value is the empty value, `[]int{}` and `rt.HashSetOf[E]()` / `rt.HashMapOf[K, V]()`, also as a variable (`v := []int{}`). A nil slice would be the `null` of a nullable array (ADR-0019), so the array is never nil. Golden `readable_zero_value_literal`.

## Amended in P-424 (Q1076)

- Point 3: a non-null read-only `List`, `Collection`, `Set` or `Map` that is a Go slice or map no longer has Go's zero value (nil) as its zero value: a nil slice or map is the `null` of the nullable collection (ADR-0019, every collection the program creates is non-nil), so `val xs: List<Int>? = z<List<Int>>()` was `xs == null`. It is the empty value, `[]T{}` / `map[K]V{}` (`Zero.Empty`, as for arrays and hash-keyed collections in P-410), also as a variable (`xs := []int{}`; `ptr(xs)` is `&xs`, which `json.Unmarshal` fills or, for JSON `null`, leaves empty). Nullable collection types keep nil. A nil that Go writes after the value was made (`decodeJson<List<T>>("null")`) is the known P-340 gap and stays. Golden `zero_value_collection_not_null`.
