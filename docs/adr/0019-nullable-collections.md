# 0019 · Nullable collections: the collection's own Go type, `nil` is `null`

## Status

Accepted (P-22, Q199)

## Date

2026-12-02

## Context

`List<Int>?`, `Map<K, V>?`, `Set<T>?` and `MutableList<T>?` had no Go type (`TypeMapper.map` returned null for every nullable collection), so a nullable collection could not be a variable, parameter, result, property, element or type argument. Programs need them: a lookup that may find nothing (`fun find(id): List<Int>?`), an optional field of a data class, `xs?.size ?: 0`, `xs ?: emptyList()`.

The collections are ADR-0004 (`List` = `[]T`, `MutableList` = `*[]T` where shared, `[]T` where private) and D14 (`Map` = `map[K]V`, `Set` = `map[T]struct{}`). A Go slice and a Go map already have a `nil`; a `*[]T` too. Nullable value types are boxes (`Int?` = `*int`, S3-09), nullable class references are the pointer itself.

## Decision

**A nullable collection has the Go type of the non-null collection, and `nil` is `null`.** `List<T>?` is `[]T`, `Map<K, V>?` is `map[K]V`, `Set<T>?` is `map[T]struct{}`, `MutableList<T>?` is `*[]T` (nil pointer = null; a `MutableList<T>?` is never the bare-slice private form of ADR-0004, because only a non-null `MutableList` local can be one: the analysis in `MutableLists` sees a nullable variable as shared). `TypeMapper.isNullableCollection` / `isNilable` say so; nothing else about the type mapping changes, so a smart cast (`if (xs != null) xs.size`) is the identity (same Go type), and a `T?` of a generic declaration instantiated by `List<Int>?` is `nil`-able like a nullable class (`nilableArgument`).

This needs one invariant: **every collection the program creates is non-nil.** The literals already are (`[]T{}`, `map[K]V{}`, `&[]T{}`); the places that could make a nil slice are fixed: `sorted()` was `slices.Sorted(...)` (nil for no elements), it is `rt.SortedOrdered` (clone, sort); `rt.Values`, `rt.SortedKeys`, `rt.Keys` allocate. A `slices.Clone` of a non-nil slice is non-nil, `append` of a non-nil is non-nil, `[:0]` of a non-nil is non-nil. A new intrinsic that returns a collection must keep it.

Where a nil is meant, the generated code says so:
- `xs == null` / `!= null` is `xs == nil` (also for a non-null collection that Kotlin flow-typed, `rt.NotNil` for `!!`, which treats a nil slice and a nil map as null).
- `println(xs)`, `"$xs"`, `xs.toString()` of a nullable collection is `rt.ToStringNull(xs)` (`null` for a nil slice / map / pointer), `==` of two collections of which one is nullable is `rt.EqualsNull`, `hashCode` is `rt.HashCodeNull`. The text of a nil element of a list or map value is `null` (`elementString`), so a `List<List<Int>?>` prints as Kotlin does.
- A `MutableList<T>?` where a `List<T>?` is expected is `rt.ListOrNil(p)` (the slice or nil); where Kotlin knows it is not null, `*p`.

A **Go** value that is a nil slice or map is `null` where the Kotlin type is nullable (the natural reading of an absent `encoding/json` field, a Go function that returns `nil, nil`), and an empty collection where the type is not nullable (`rt.ToString`, `len`, `range` and `Equals` treat a nil slice as empty; only `rt.ToStringNull` / `rt.EqualsNull` / `rt.NotNil` and `== nil` see the difference).

## Alternatives rejected

- **A pointer for the nullable type (`*[]T`, `*map[K]V`).** `null` is then a nil pointer and an empty list is a pointer to an empty slice, so nil-slice leaks cannot change meaning. Rejected: it conflicts with the `*[]T` of the boxed `MutableList` (ADR-0004), so `MutableList<T>?` and `List<T>?` would need different boxes and every conversion between `List`, `List?`, `MutableList` and `MutableList?` an `&x` / `*x` (a smart cast would deref; `xs ?: emptyList()` would allocate; every call of a `List<T>?` parameter from a `List<T>` argument would take an address of a temporary). Go APIs (`encoding/json`, `[]string` results) would need conversions at each boundary. The extra safety only protects against a nil slice made by the compiler, which the invariant above prevents.
- **A wrapper struct / `rt.Optional[[]T]`.** Same cost as a pointer plus a new type in every signature, unreadable Go.
- **Treating every nil slice as null everywhere (`rt.ToString(nil slice)` prints `null`).** Would make a Go function's nil `[]string` print as `null` for a non-null `List<String>`, and make every `var out []T` in an unknown Go dependency a trap. The nullable-only entry points (`ToStringNull`, `EqualsNull`, `HashCodeNull`) keep the non-null path as it was.
- **Distinguishing `nil` and empty through `slices.Clone`-normalisation at the conversion of a non-null to a nullable collection.** Needs a conversion at every assignment, parameter pass and return (all would be `rt.NonNil(x)`), noisy, and still not enough for values from Go. The invariant is cheaper.

## Consequences

- The stdlib cannot return a collection from a function that may give a nil slice (`slices.Sorted`, `slices.Collect`, `maps.Keys` + `Collect`): use a helper in `rt` that is never nil (`rt.SortedOrdered`, `rt.SortedKeys`).
- A user's Go code that receives a `List<T>?` must test `xs == nil`, as it would for any Go slice that can be absent; an empty `[]T{}` is an empty list, not null.
- Golden cases `nullable_collections`, `nullable_collections_more`; `collections_unsupported` no longer pins `List<Int>?`.
- Not done: `is List<*>` of a nullable value, a nullable collection as a `Set` / `Map` key (unsupported as before: keys are primitives, Q11).

## Amendment (P-166, 2026-12-10): nullable arrays

A Go `[]byte` is a `ByteArray` since P-166 (ADR-0009 amendment), so `ByteArray?` appears where `List<Byte>?` did: `Result<ByteArray>.getOrNull()`, the nullable `[]byte` of an append-style Go function (`appendInt(dst: ByteArray?, ...)`), a variable that holds either. A nullable array (`ByteArray?`, the other primitive arrays, `Array<T>?`) now has the Go type of the array, the slice, and `nil` is `null`, under the same invariant: every array the program makes is non-nil (`make([]T, n)`, a literal `[]T{...}`, `[]byte(s)` of `toByteArray()`, `slices.Clone` of a non-nil slice). `TypeMapper.isNullableArray` makes it nilable (`== null`, `!!`, `?.`, `?:`, smart casts), and printing it is `rt.ToStringNull` (`null` for nil). A Go function that returns a nil `[]byte` as its value is `null` in a nullable position, as for collections. `==` of two arrays stays reported (Kotlin compares references). Golden `nullable_arrays`.

## Amendment (P-340, 2026-12-15): a non-null Go slice or map stays non-null where it is widened

Q793 (found in P-325). The invariant above covers what the program makes; a **Go** value bound as a non-null `ByteArray` / `List<T>` / `Map<K, V>` may still be nil (ADR-0048: a slice or map is never `null` in a result; `bytes.TrimSpace` of only spaces, `slices.Sorted` of nothing, `maps.Clone` of nil, a field of a zero Go struct). It read as empty as long as it kept its non-null type, but the paragraph "A **Go** value that is a nil slice or map is `null` where the Kotlin type is nullable" also applied when Kotlin widened that non-null value: `val b: ByteArray? = trimSpace(blank)` gave `b == null` true and `b!!` a `NullPointerException`, also through a local, a non-null parameter, a property or a function result.

- **Decision.** A read of a Go value (a call of a binding stub: a function, method, field or package variable getter) whose type is a non-null array, `List`, `Collection`, `Map`, `MutableMap`, `Set` or `MutableSet` is made non-nil at the read, `rt.OrEmpty(x)` (no allocation, `S{}` of the slice type for nil) or `rt.OrEmptyMap(m)` (a new empty map for nil), **when the value may reach a place where nil is `null`**. A `MutableList` (a Go slice field or variable, the address `&r.Env`, never nil) keeps its address; its slice is `rt.OrEmpty(*p)` where it is read as a list. `codegen/GoNilReads` decides it per read on the IR, conservatively: the read stays the plain Go call only when every use is known to be harmless (passed to Go, a `for` loop, `size`, an index, a stdlib intrinsic with a scalar, element or fresh-copy result, `asList()`, text, a local of the non-null type whose reads are harmless, a non-overridable function of the program whose parameter's reads are harmless, a private or local function whose calls are, a spread into a function with a body or a Go variadic). Anything else, a store in a property, a public function's `return`, `Any`, `!!`, `== null`, an element of a collection, a nullable target, converts.
- **What the paragraph above means now.** A Go nil is `null` where Go puts it into a nullable place itself (`json.Unmarshal` of an absent field into a `List<T>?`, a nullable parameter of a Go function, the nullable `[]byte` of an append-style function); a Go value that Kotlin types non-null is never `null`, also after a widening.
- **Why not the rejected alternative ("normalisation at the conversion of a non-null to a nullable collection").** That alternative converted at every widening of every value, the program's own included, which the invariant makes needless; here only reads of Go values convert, and only where a widening can be reached, so the common uses (a Go result passed on to Go, iterated, measured, decoded, printed, copied) stay the plain call. The conversion is at the read, not at the widening, because the widening may be far away (a parameter, a property, a function result) and the IR has no node for it.
- **Cost.** A converted nil is the empty value, not Go's value: a nil Go map read that way is a new map, and a write into it does not reach the Go field (a write into the nil map itself panics); a value that went through a nullable place reaches Go as an empty slice (`marshal` gives `[]`, not `null`). Not covered: a nil that Go passes into Kotlin other than by such a read (a parameter of a Kotlin lambda or interface method that Go calls, an element of a Go `[][]byte` or `map[K][]V`, a component of a Go `Pair`, the value of an `fResult` twin's `Result`, a non-null array or list property of a Kotlin class that `json.Unmarshal` sets to nil), and a `MutableList` Go field kept in a `MutableList` local or property before it is read as a list.
- **Tests.** Golden `go_nil_slice_into_nullable` (`bytes.TrimSpace`, `strings.Fields("")` (non-nil in Go), `slices.Sorted`, `maps.Clone`, a `[]byte`, a `map` and a `[]string` field of a zero Go struct, a package variable; each as a nullable local, property, argument, result and element, through a local, a parameter, a property, a public and a private function, a `try`, a branch, a default value and the initializers; the uses that stay the plain call), `rt` `TestOrEmpty` / `TestOrEmptyMap`. Updated goldens: `go_defined_map_type` (`fsys["a.txt"]?.data?.decodeToString()`: a nil `Data` was `null`), `inline_vararg_fresh_spread` (`.args` returned by public functions), `nil_slice_copies` (writes `marshal(none)` so that `none` stays the nil receiver it tests); the launcher's `gokt/` (four reads).
