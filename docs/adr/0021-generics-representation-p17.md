# 0021 · Generics representation (P-17)

## Status

Accepted (owner decisions of 2026-12-03). Implemented in part 1: Q47, Q88, Q113 (final classes, star projections), Q115, Q124, Q128. Implemented in part 2: Q112, Q113 (open, abstract and sealed classes, `Box<out X>`).
Extends [ADR-0003](0003-generics.md) and [ADR-0004](0004-mutablelist-representation.md); where they state the old limits, this ADR replaces the limit.

## Date

2026-12-03

## Context

ADR-0003 and ADR-0004 left a list of gaps because Go has no variance, no wildcards and no `T?` apart from a nilable type (Q47, Q88, Q112, Q113, Q115, Q124, Q128).
The owner's guiding principle for all of them: **convert at the boundary**. Go types stay concrete and idiomatic (`[]int`, `[]*Circle`, `func() Shape`); there is no uniform `any`
representation. Where Kotlin widens a type implicitly, the generated Go converts the value at that point.

## Decision

### Q88 · `List<Circle>` as `List<Shape>`: a copy at the widening point

Kotlin's `List<out E>` is covariant, the Go slices `[]*Circle` and `[]Shape` are unrelated types. The frontend leaves no cast node in the IR (the argument simply has the other
type), so `IrToGo.exprAs`, which already knows the expected type of every argument, initializer, assignment and `return`, emits the copy:

```go
func AsShapes(cs []*Circle) []Shape { return rt.WidenList[Shape](cs) }
total(rt.WidenList[Shape](cs))
```

`rt.WidenList[S, T any](xs []T) []S` asserts each element to `S` (`rt.Widen`: a nil element, also a typed nil pointer, is the nil interface). It is emitted only when the Go
slice types differ (`List<Shape>` given to `List<Shape>` is not copied); a `MutableList` source is its slice; a nullable list stays nil. Literals with a target type
(`listOf(Circle(3), Sq(2))` for `List<Shape>`) are built with the target element type already and are not copied.
Not supported (reported): a list of boxed nullable values (`List<Int?>`) or of tuples as another element type; `Set` and `Map` widening (a set is a Go map).

### Q47 · Function types: an adapter closure at the boundary

`(() -> Circle)` given where `() -> Shape` is expected is `func() Shape { return f() }`: the parameters (contravariant) and the result (covariant) are converted at the
boundary with the same rules as a value (a nil pointer into an interface is `rt.IfaceOrNil`, a nullable value type into `Any` is `rt.AnyOrNil`, a list is `rt.WidenList`).
A function that is not a plain variable is evaluated once, as the argument of the closure that returns the adapter. A nullable function type `(() -> Unit)?` is the same
nilable Go `func` as `() -> Unit` (`nil` is null): `f?.invoke()`, `f == null`, `f ?: g` and `f!!()` work. An adapted callable reference (`::log` as `(Int) -> Unit`,
`::withDefault` with a default argument) was already a func literal (S1-07) and stays one.
Reflection on functions (`KFunction.name` and friends) is **not a goal** (owner: it brings a load of other problems): the frontend reports `Unresolved reference 'name'` with its position (golden `function_type_unsupported`).

### Q124 · `Iterable<T>` is a Go interface

`Iterable<T>` is `rt.Iterable[T]` (`Iterator() rt.Iterator[T]`, rt/iterator.go). A class of the user's code that implements `Iterable<T>` has the method `Iterator()` (S3-19) and so is
a value of that type. A `List` / `Collection` / `MutableList` given where an `Iterable` is expected is wrapped: `rt.SliceIterable[int](xs)`, a named slice type with the method (a view, no copy;
`rt.IterableOrNil` for a nullable list). `for (x in it)` over an `Iterable` value calls `Iterator()`, `HasNext()`, `Next()`. Everything typed `List` / `Collection` is unchanged
(no wrapping when the static type is `List`). `List<Circle>` as `Iterable<Shape>` is widened first (Q88), then wrapped. A `Set` as `Iterable` stays reported.
*P-215: a `MutableList` is not wrapped by its slice (`rt.SliceIterable[int](*ml)` kept the header of the moment and missed a later `add`) but viewed through its box: `rt.PtrIterable[int](ml)`,
nil for null, its elements widened as they are read (`rt.WidenIterable[Shape, *Sq](rt.PtrIterable[*Sq](ml))`); equals, hashCode and toString are the list's.*

### Q113 · A non-generic erased interface per generic class

`Box<*>` of a generic final, open, abstract or sealed class is the generated non-generic interface `BoxAny`, implemented by the generic struct, and generated only for a class whose star projection
the program uses (`codegen/ErasedClasses` reads every type of the user's files). Its members are the ones Kotlin lets through a star projection: no type parameter in a parameter,
a result that is `T` or does not mention it. Each is the method `<Name>Any` (`GetAny() any`, `LabelAny() string`, a property is `VAny() any`); a `T` result is `rt.Erase(x)` (a nil pointer or
interface is nil, the box of an `Int?` is its value). A member call through `Box<*>` is the call of that method, `x is Box<*>` is `x.(BoxAny)`, a `Box<Int>` is assignable to a `Box<*>` and
`b as Box<Int>` is the checked assertion of ADR-0003. `Box<out Any?>`, which Kotlin infers for a mix of instantiations, is the same type. `is Box<Int>` is impossible (the frontend reports
the erased type, as on the JVM). For an open, abstract or sealed class the `<Member>Any` methods are on the struct (`BoxBase[T]`, promoted to every subclass) and on its interface, and call the member on `self`, so an override runs.
`Box<out X>` is the same interface: a member that returns `T` is read back as `X` at the call site (`rt.Widen[X](b.GetAny())`; a result that is a nullable value type is reported). `Box<in X>` and a generic interface stay `any` with the diagnostics of ADR-0003: an interface is implemented by arbitrary classes of the program, each of which would need the `<Member>Any` methods.

### Q115 · Names of generic extensions

An extension is named after the receiver's class only: `fun <T> List<T>.second()` is `List_second` (was `ListAny_second`), `fun <T> Wrap<T>.dup()` is `Wrap_dup`.
Only when two extensions get the same Go name are the parameter types mangled in, by the overload rule of S1-10: `List<Int>.pick()` and `List<String>.pick()` are
`List_pick_ListInt` and `List_pick_ListString`.

### Q128 · Constructor overloads: arity first

The overloads of a constructor (and of the `initX` function of an open class) are told apart by their parameter count: `NewMid_2` / `NewMid_1`, `initMid_2` (was `NewMid_Any_Any`).
Only constructors of the same count are mangled by their types (`NewCell_Any_Int`, `NewCell_Any_String`); a count that is unique needs no type. Plain functions keep the type mangling of S1-10.

### Q112 · `rt.Opt[T]` for `T?` inside generic declarations

A `T?` (`T` a type parameter) is `rt.Opt[T]` (`rt/opt.go`: the value and a present flag, the zero value is null) wherever it is the whole type of a field, property, parameter, result, local
or temporary of a generic declaration. `Cache<Int>` can hold a `var last: T? = null`; `Opt<Point>`, `Cache<String?>` and `fun <T> firstOr(xs: List<T>, d: T?): T?` work. Nothing else changes:
`Int?` is `*int`, `Shape?` is `Shape`.

- **Inside the declaration:** `null` is `rt.None[T]()`, a `T` stored into a `T?` is `rt.Some`, `x == null` is `rt.IsNil(x)` (which sees through an Opt), `x!!` is `x.Get()`,
  the smart cast of a `T?` to `T` (the else branch of an elvis, after a null check) is `x.Value()`, a template, `rt.ToString`, `rt.Equals` and `rt.HashCode` see the value or null,
  an Opt given to an `Any?` is `x.Any()`.
- **At the boundary:** the *declared* type of the callee decides. An argument for a declared `T?` (constructor, function, member, property write) is converted to `Opt[U]` for the instantiated
  `U`: `OptNil` where `U` has a nil (a class, interface, `Any`, collection or nullable type), `OptBox` for the box of a value type (`Int?` for `U = Int`), `Some` for a plain value, `None` for `null`.
  A result or field read declared `T?` is read back as the Kotlin type of the call: `Value()` where `U` has a nil, `Ptr()` for a value type. So `b.v` of a `Box<Int>` is `b.V.Ptr()` and a Go caller of the
  generic declaration sees `rt.Opt`. Only functions and members of the user's code are converted; an intrinsic or library function keeps its own types.
- **Inlined stdlib bodies need no Opt of their own:** the inliner substitutes `T` before codegen, so `xs.lastOrNull()` inside a generic function is code over the user's `T` and `T?` there is an Opt like any other
  (the inliner's cast of a `T` to the `T?` result is `Some`). Golden `generics_stdlib` is unchanged apart from that.
- **What stays old (the legacy form):** a type parameter that its declaration also uses as a `T?` *inside another type* (`List<T?>`, `Box<T?>`, `(T?) -> R`) keeps the Go type `T` for every `T?` of that declaration,
  and the rule of ADR-0003: the instantiation needs a nullable type argument (`Nest<Int?>`), reported otherwise. Mixing an Opt with a collection element of the same declaration would need a conversion at every access, so the declaration chooses one form.

## Consequences

- A widened list is a snapshot: a later change of the `MutableList` it was taken from is not seen by the copy (`val snap: List<Shape> = m; m.add(..)` leaves `snap` as it was). Kotlin's `List` is a view, so this differs from the JVM; document, not fixed.
- A widened function value is a new closure: `f` and `g` as `() -> Shape` are not the same value (function values have no identity in Kotlin either).
- Every widening boundary costs a copy or a closure; code that stays within one element type pays nothing.
- `Iterable<T>` changes from `[]T` to an interface: a value of that static type is called through the interface; a `withIndex()` loop is still a Go `range`.
- Names changed: extension functions of generic receivers (`ListAny_second` -> `List_second`), constructor overloads (`NewCounter_Int` -> `NewCounter_1`); five existing goldens were regenerated.
- The erased interface adds one wrapper method per reachable member to the generic struct (`GetAny`), only for classes that are star-projected.
- `rt.Opt[T]` is visible to Go callers of generic declarations that use `T?` (`Cache[int].Last` is an `rt.Opt[int]`); a `T?` inside another type keeps the legacy form.
- The existing goldens `generics_more` (`FirstNonNull` takes and returns `rt.Opt[T]`), `nullability` and `nullable_collections*` changed: the safe-call `if x == nil { } else { f() }` is now `if x != nil { f() }`.

## Alternatives rejected

- **A uniform `any` representation** (every type argument boxed): no static types in the output and slices of `any` instead of `[]int`; rejected already in ADR-0003, and against the owner's principle.
- **`*T` for `T?`** (Q112): `Box<Point>` would hold a `**Point` while Kotlin's `Point?` is `*Point`.
- **Keeping the limits** (a diagnostic for every widening, `Opt<Int>`, star projections): each is a plain Kotlin program that the dialect should compile.
- **A wrapper struct per instantiation for `Box<*>`** (instead of methods on the generic struct): an allocation per conversion and two identities for one object.
- **A view type for the widened list** (a wrapper that converts per element on access): no copy, but `List<Shape>` would no longer be a `[]Shape` and every list function would need two forms.
- **Reflection on functions** (`f.name`, `KFunction`): not a goal.
- **Mangling every extension by its receiver's type arguments** (the old rule): unreadable names for the common generic case; a real clash is mangled instead.

## Amendments (owner decision 2026-12-25)

Research: `docs/research/2026-12-stdlib-audit/adr-collections.md` A1, A4. Implemented by P-497.

- **A `Set` as an `Iterable` (Q124).** Replaces "A `Set` as `Iterable` stays reported": a `Set` given where an `Iterable` is expected is a view, `rt.SetIterable[T](s)`; its order is Go's, and each walk copies the elements once. The same for a hashed set and for key structs (ADR-0024). A `Set` or a `Map` is still never a `Collection` (ADR-0004).
- **Ranges as receivers (extends P-440).** All `Iterable` functions, `contains`, `==` and `toString()` work on a range written at the call and on one kept in a local `val`. A range as a parameter, a property or a `var` stays a diagnostic: a range is no Go value.
- **`A?` as the type argument of a supertype (P-510).** `class Z<A> : P<A?>` counts as a nested use of `A?`, like `List<A?>`: the instantiation must be nullable (`Z<Int?>`), `Z<Int>` is the diagnostic of this ADR. Rejected: a wrapper at each conversion (`===`, casts), and an error only where the value is used as a `P` (hard to predict). A program that uses `Z<Int>` only as itself has to add the `?`.
  Implemented by P-510, with what follows from the rule: a type parameter that is only handed on to such a declaration (`class Y<B> : Z<B>`, `fun <B> use(xs: List<B>) = Z(xs).next()`, the same with a class that has a `List<T?>`) needs a nullable argument too. Before, `use(1)` compiled and read the null as `0`. The header of a library records the parameters (`nullable=A`, ADR-0045).

## Amendment (2026-12-27, P-767): the entries of a map have a Go type of their own in every position

- **Before.** The type of `m.entries` was `List<Map.Entry<K, V>>`, `[]rt.Entry[K, V]` in Go, and only the expression was an `rt.EntrySet[K, V]`. Type arguments that Go inferred from it did not match the written ones, and a variable, parameter, result or property of the Kotlin type lost the equality of a set: two equal sets of entries were compared in the random order of a Go map.
- **Decision.** The stdlib declares `EntrySet<E> : List<E>`, the type of `Map.entries`, as `LinkedHashMap.entries` and `Color.entries` have types of their own. It is `rt.EntrySet[K, V]` in Go wherever it stands. `Collection<Map.Entry<K, V>>` is the same Go type: it is the type that a program writes for the entries (`Set<Map.Entry<K, V>>` does not exist in the dialect, an entry is no Go map key).
- **Cost.** None at run time: the same slice, assigned without a copy between `[]rt.Entry` and `rt.EntrySet`. A list of entries that is given as a `Collection` of them is compared as a set there (Q1475); declared as a `List` it stays a list.
- **Rejected.** The type argument `[]rt.Entry[K, V]` written at the call (it compiles, and `Box(m.entries) == Box(n.entries)` depends on the order of the map); a diagnostic for entries in a generic position (it refuses programs that are right); a struct that knows whether it holds a set or a list (each walk and index through a method, for every `Collection` of entries).
- **Set operations (P-772, 2026-12-27).** What Kotlin declares for a `Set`, and `union` / `intersect` / `subtract` of an `Iterable`, have overloads for `EntrySet<E>` and for the entries of a `LinkedHashMap` (`LinkedEntries<E>`, a `LinkedValues<E>` with no members of its own, the same Go type). They give an `EntrySet`: each entry once, equal by key and value. An `EntrySet` may therefore hold one key with two values, and its `==` compares the entries as a whole then.

## Amendment (2026-12-27, P-771): a `val` that takes the result of an inlined call has the Go type of its own Kotlin type

- **Before.** The `val` in `val q: B = <inlined call that gives an A>` is the result variable of the inlined body (P-138). It kept that variable's Go type also where `A` and `B` differ in Go, so what read `q` as a `B` did not type-check, or took a typed nil for a value (**silently wrong**).
- **Decision.** The two are one Go variable only where their Go types are the same. Otherwise the value is converted as `val q: B = a` is: a copy, a boxed value, an interface, or the diagnostic.
- **Rejected.** Keeping the narrower variable where every read of it fits: each use (a call, a loop, a closure, a further inlined call) would have to answer whether the narrower Go type is right there, in both builds. The copy that this costs goes away where it arises, in the list that the inlined body fills (P-777).

## Amendment (2026-12-27, P-777, P-778): a fresh collection is made at the type of its place; a variable is read at the type it is declared with

- **Before.** `val a: List<Shape> = xs.map { Circle(it) }` filled a `[]*Circle` and copied it (P-771), and the same with a map was a diagnostic. A nullable `Map.Entry` had no conversion. The smart cast after an assignment and the parameter of an inline function read a value of one Go type as the other.
- **Decision (P-777).** A pass on the IR (`FreshCollectionTypes`) gives the collection that an inlined body creates the type of the place its value goes to, when every use of the local is a store or the one read of the result. The elements are converted where they are stored (P-768). It is all or nothing for each collection, and names no stdlib function: a function of the program counts too.
- **Decision (P-778).** A local has one Go type, the declared one. A smart cast to a narrower type of the same class is read off it: a component or an element is converted when it is read, a tuple or an entry is made again, a list copied. What has no such reading is a diagnostic with the declaration that reads the variable as it is. A parameter of an inlined function has its own type when the body needs a component that differs.
- **Rejected.** Changing the type arguments of the call (`map<Int, Shape>`) before the inliner: it is right only where the type parameter appears in nothing but the result, and the lambda's own type would change with it. A variable of `any` for the smart cast.
