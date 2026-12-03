# 0021 · Generics representation (P-17)

## Status

Accepted (owner decisions of 2026-12-03). Implemented in part 1: Q47, Q88, Q113 (final classes, star projections), Q115, Q124, Q128. Decided, not yet implemented: Q112 (below).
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

### Q113 · A non-generic erased interface per generic final class

`Box<*>` of a generic final class is the generated non-generic interface `BoxAny`, implemented by the generic struct, and generated only for a class whose star projection
the program uses (`codegen/ErasedClasses` reads every type of the user's files). Its members are the ones Kotlin lets through a star projection: no type parameter in a parameter,
a result that is `T` or does not mention it. Each is the method `<Name>Any` (`GetAny() any`, `LabelAny() string`, a property is `VAny() any`); a `T` result is `rt.Erase(x)` (a nil pointer or
interface is nil, the box of an `Int?` is its value). A member call through `Box<*>` is the call of that method, `x is Box<*>` is `x.(BoxAny)`, a `Box<Int>` is assignable to a `Box<*>` and
`b as Box<Int>` is the checked assertion of ADR-0003. `Box<out Any?>`, which Kotlin infers for a mix of instantiations, is the same type. `is Box<Int>` is impossible (the frontend reports
the erased type, as on the JVM), and so is `Box<out X>` with another `X`, an open or sealed generic class and a generic interface: they stay `any` with the diagnostics of ADR-0003.

### Q115 · Names of generic extensions

An extension is named after the receiver's class only: `fun <T> List<T>.second()` is `List_second` (was `ListAny_second`), `fun <T> Wrap<T>.dup()` is `Wrap_dup`.
Only when two extensions get the same Go name are the parameter types mangled in, by the overload rule of S1-10: `List<Int>.pick()` and `List<String>.pick()` are
`List_pick_ListInt` and `List_pick_ListString`.

### Q128 · Constructor overloads: arity first

The overloads of a constructor (and of the `initX` function of an open class) are told apart by their parameter count: `NewMid_2` / `NewMid_1`, `initMid_2` (was `NewMid_Any_Any`).
Only constructors of the same count are mangled by their types (`NewCell_Any_Int`, `NewCell_Any_String`); a count that is unique needs no type. Plain functions keep the type mangling of S1-10.

### Q112 · `rt.Opt[T]` for `T?` inside generic declarations (open)

A field, parameter, result or local of type `T?` (`T` a type parameter) is `rt.Opt[T]` (value plus a present flag; the zero value is null) so that `Box<Int>` can hold a
`T?` (today: reported, write `Box<Int?>`). Non-generic nullable types (`Int?` is `*int`, `Shape?` is `Shape`) are unchanged. Conversions happen at the boundary of the generic
declaration (`Int?` to `Opt[int]` and back). `Opt` is visible to Go callers of a generic declaration.

Why it is open: the representation touches every place that handles a `T?` (`IsNil`, `Zero`, `NotNil`, elvis, safe call, smart cast, `rt.ToString` / `rt.Equals`, the inlined stdlib bodies of a generic
user function) and both directions of every member access of a generic class from outside (`b.v`, `b.get()`, constructor arguments: `Int?` is `*int` there, `Opt[int]` inside). It is a ticket of its own (P-17 part 2).

## Consequences

- A widened list is a snapshot: a later change of the `MutableList` it was taken from is not seen by the copy (`val snap: List<Shape> = m; m.add(..)` leaves `snap` as it was). Kotlin's `List` is a view, so this differs from the JVM; document, not fixed.
- A widened function value is a new closure: `f` and `g` as `() -> Shape` are not the same value (function values have no identity in Kotlin either).
- Every widening boundary costs a copy or a closure; code that stays within one element type pays nothing.
- `Iterable<T>` changes from `[]T` to an interface: a value of that static type is called through the interface; a `withIndex()` loop is still a Go `range`.
- Names changed: extension functions of generic receivers (`ListAny_second` -> `List_second`), constructor overloads (`NewCounter_Int` -> `NewCounter_1`); five existing goldens were regenerated.
- The erased interface adds one wrapper method per reachable member to the generic struct (`GetAny`), only for classes that are star-projected.
- When Q112 lands, `rt.Opt[T]` is visible to Go callers of generic declarations that use `T?`.

## Alternatives rejected

- **A uniform `any` representation** (every type argument boxed): no static types in the output and slices of `any` instead of `[]int`; rejected already in ADR-0003, and against the owner's principle.
- **`*T` for `T?`** (Q112): `Box<Point>` would hold a `**Point` while Kotlin's `Point?` is `*Point`.
- **Keeping the limits** (a diagnostic for every widening, `Opt<Int>`, star projections): each is a plain Kotlin program that the dialect should compile.
- **A wrapper struct per instantiation for `Box<*>`** (instead of methods on the generic struct): an allocation per conversion and two identities for one object.
- **A view type for the widened list** (a wrapper that converts per element on access): no copy, but `List<Shape>` would no longer be a `[]Shape` and every list function would need two forms.
- **Reflection on functions** (`f.name`, `KFunction`): not a goal.
- **Mangling every extension by its receiver's type arguments** (the old rule): unreadable names for the common generic case; a real clash is mangled instead.
