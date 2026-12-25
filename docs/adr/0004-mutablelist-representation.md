# 0004 · `MutableList<T>` representation: `*[]T` where it is shared, `[]T` where it is private

## Status

Accepted

## Date

2026-12-01

## Context

Plan D13 maps `List<T>` and `MutableList<T>` to `[]T`. A Go slice is a header (pointer, length, capacity) passed by value, and `append` returns a new header. So `add` on a `MutableList` is an assignment of the list variable, and it is lost for every other holder of the same Kotlin list. Open question Q4 asked whether `MutableList<T>` is `[]T` or `*[]T` when passed to non-inline functions or stored.

The failing example, with the naive `[]T`:

```kotlin
fun fill(l: MutableList<Int>) { l.add(1) }

fun main() {
    val xs = mutableListOf<Int>()
    fill(xs)
    println(xs.size)   // Kotlin: 1
}
```

```go
func Fill(l []int) { l = append(l, 1) }   // appends to the callee's copy of the header
func main() {
    xs := []int{}
    Fill(xs)
    fmt.Println(len(xs))                  // Go: 0
}
```

The same loss happens for `val ys = xs; ys.add(2)` (two variables, two headers), for a property read through two paths and for a list stored inside another collection. Whatever is chosen must keep Kotlin's reference semantics for all of these, keep the common case (`val xs = mutableListOf(1, 2); xs.add(3)`) as plain idiomatic Go, and keep `[]T` at Go API boundaries (S5 interop consumes Go `[]T`; S5-04 stubs).

## Decision

**A `MutableList<E>` is `*[]E`. A local variable that nobody else can reach is the bare slice `[]E`.**

1. **Type mapping** (`TypeMapper`): `List<E>`, `Collection<E>`, `Iterable<E>` are `[]E` (*P-17, ADR-0021: `Iterable<E>` is now the Go interface `rt.Iterable[E]`; a list given to an `Iterable` is wrapped in `rt.SliceIterable`; a `List<Circle>` given as `List<Shape>` is a copy*); `MutableList<E>` is `*[]E`; `Set<E>` / `MutableSet<E>` are `map[E]struct{}`; `Map<K, V>` / `MutableMap<K, V>` are `map[K]V`. Maps and sets are Go reference types, only `MutableList` has the header problem. A parameter, result, property, closure parameter or collection element of type `MutableList<E>` is therefore `*[]E`, and `fill` above compiles to `func Fill(l *[]int) { *l = append(*l, 1) }` with the call `Fill(xs)`.
2. **Private locals are bare slices.** A local `MutableList` variable is a *private list* (analysis in `codegen/MutableLists`, run on the final IR) when every value stored into it is a fresh list (`mutableListOf(...)`, a `@GoIntrinsic` returning `&[]T{...}`) and every read of it is a *borrow*: the receiver or an argument of an intrinsic (`xs.add(1)`, `xs.size`, `xs[i]`, `x in xs`, the source of a `for` loop), an argument for a read-only `List` / `Collection` / `Iterable` parameter (of a function or a constructor, P-147), or the value of something typed read-only, nullable or not (`val l: List<Int>? = xs`, `return xs` from a function returning `List`, a read-only property initialiser `val l: List<Int> = xs` stored by the constructor). Everything else (`val ys = xs`, `fill(xs)`, storing it in another collection, a branch value typed `MutableList`) makes the variable *shared* and it is boxed: `xs := &[]int{}`, `*xs = append(*xs, 3)`, `len(*xs)`, `(*xs)[i]`. Closures capture Go variables by reference, so a private list used and grown inside a lambda or local function stays a bare slice.
3. **`List` interop.** A `MutableList` given where a `List` is expected is dereferenced (`Total(*xs)`): the read-only view is the slice at that moment. Element writes made later through the `MutableList` are seen (shared backing array) until an `append` reallocates; elements appended later are not. A callee that only reads during the call, the usual use of a `List` parameter, cannot tell the difference. A `List` that is *kept* (a property, another collection) and expected to follow later `add`s of its source is not supported by this scheme; keep the `MutableList` instead. A `Set` or `Map` is never a `Collection` argument (`Collection` is a slice): reported as a diagnostic.
4. **Templates are written for the slice.** Intrinsics (`@GoIntrinsic`, S2-06) for list members use `$0` as the slice (`$0 = append($0, $1)`); the compiler passes `xs` for a private list and `*l` for a boxed one, which is also an assignable place.
5. **`x in xs`** is `slices.Contains(xs, x)` (needs `comparable` elements, which the Go type checker enforces); a hand-written loop would add a statement block to every use.
6. **Go boundary (S5).** A Go `[]T` result is a `List<T>` or, when Kotlin may modify it, a `MutableList<T>` boxed at the boundary (`p := &s`); a `MutableList` passed to a Go function that takes `[]T` is dereferenced (`f(*xs)`), element writes the Go function makes are visible. The generated *exported* Go API of S6 should take and return `[]T` for `List` and `*[]T` for `MutableList`; the S6 export ticket may decide to expose `MutableList` parameters as `[]T` plus a result when the function is the only mutator.

*Amended by [ADR-0060](0060-ordered-map-and-arraydeque-types.md) (2026-12-25): an `ArrayDeque` is a type of its own, not a `MutableList`.*

## Consequences

- The common case reads like Go: `xs := []int{1, 2}`, `xs = append(xs, 3)`, `for _, x := range xs`. Pointers appear exactly where Kotlin semantics need them, and `go vet` stays clean.
- `fill(xs)` style programs, aliases, properties, nested lists and closures keep Kotlin's reference semantics (golden `collections_alias`).
- Not covered: a `List` view that follows its source (see 3); `ConcurrentModificationException` (Go ranges over the slice header it saw at loop entry); modifying a list while iterating it is a bug in Kotlin and silently allowed in Go.
- Every consumer of `MutableList` types must go through `listValue` / `exprAs` in `IrToGo`; a use that the analysis did not recognise as a borrow boxes the variable, so a mistake there costs readability, not correctness.
- `docs/dialect.md` documents the representation, the aliasing rules and the `List` view; spec `03-core-language.md#collections-d13d15` is updated (the former ASSUMED `*[]T` bullet).
- Plan D13 is refined by this ADR: `MutableList<T>` is `*[]T`, with the bare slice as an optimisation for private locals.

## Alternatives rejected

- **`[]T` everywhere.** Idiomatic and fast, but `add` in a callee, through an alias or through a property is silently lost (the example above). Making it correct would need escape analysis that rejects programs, which Kotlin does not.
- **`*[]T` everywhere.** Always correct, but every list is `&[]int{...}`, `len(*xs)` and `(*xs)[i]` even in `val xs = mutableListOf(1, 2)` where nothing is shared; the acceptance form `xs := []int{1, 2}; xs = append(xs, 3)` would be impossible. It also puts pointers into every S5 signature.
- **A named struct `type MutableList[T any] struct{ items []T }` (or a defined slice type with methods).** A real object gives reference semantics and a Go method set, but a receiver pointer is needed anyway for `Add`, element access becomes `xs.items[i]` or a method call, `for range` needs `.items`, and S5 interop converts at every boundary. More machinery than a pointer for the same effect; it is the natural step if `MutableList` ever needs real methods (`ArrayList` subclassing), which is out of the POC.
- **Copy-in/copy-out of the slice header around calls** (`xs = Fill(xs)` returning the new slice). Cannot express aliases or properties and changes every signature.
