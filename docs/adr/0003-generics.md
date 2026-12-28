# 0003 · Generics

## Status

Accepted

## Date

2026-12-01

## Context

S3-13 maps Kotlin generics to Go type parameters (Go 1.26 or newer, [ADR-0034](0034-go-version-range.md)) (spec `04-type-system.md#generics-s3-13-adr-0003`, plan D9, D11, D12). Go generics differ from
Kotlin's in ways that decide the mapping:

- a Go method cannot have type parameters, and neither can a method of a Go interface;
- Go has no wildcards: `Box[int]` and `Box[any]` are unrelated types, there is no `Box<*>` and no `out` at the use site;
- a Go constraint is an interface, and an interface with methods cannot be unioned with `int | string`, so `T : Comparable<T>` has no Go constraint
  that admits both `Int` and a class with a `CompareTo` method;
- a type parameter value has no `nil` and no type assertion, and `x == nil` does not compile for it;
- Go infers type arguments from the arguments of a call, but not from the result, not from an untyped constant whose default type is not the intended one,
  and not through an implicit conversion (a `*Circle` given to a `Source[T]`-typed parameter works only by luck).

## Decision

### When a Go type parameter is used, when the type is erased

| Kotlin | Go |
|---|---|
| `class Box<T>(val v: T)` (final class) | `type Box[T any] struct{ V T }`, `func NewBox[T any](v T) *Box[T]`, methods `func (b *Box[T]) Get() T` |
| `interface Source<T>` | `type Source[T any] interface{ Next() T }`; a default body is `func source_label[T any](self Source[T]) string` |
| `fun <T> id(x: T): T` | `func Id[T any](x T) T` |
| `Box<Int>`, `Box<Circle>` | `*Box[int]`, `*Box[*Circle]`; a nested use is printed the same everywhere (fields, parameters, results, literals, `rt.Is[...]`) |
| `Box<*>`, `Box<out Shape>` (use-site projection the class does not declare) | erased: `any` (see below) |
| a bound that is not an interface or an open class of the program | `any` |

A type parameter is the Go type parameter of the same name, escaped like a local (`GoNaming.typeParam`): a keyword, a predeclared name or a package-level name gets
a `_`; a type parameter that repeats the name of one around it (a `fun <T>` in `class Box<T>`) gets a `_` too, because a lifted member has both in one list.
`List<out Shape>` is `[]Shape`: the projection repeats the declared `out`, so it is no use-site variance. Declaration-site `out` / `in` is checked by
Kotlin only; `Source<Circle>` is not assignable to `Source<Shape>` in Go (the same Go limit as Q88). *Update (ADR-0021): a `List<Circle>` given as `List<Shape>` is copied (`rt.WidenList`), a function value is wrapped in an adapter closure; a user generic interface such as `Source<out T>` still is not.*

A generic class that is `open`, `abstract` or `sealed` is not supported (ticket S3-22): the scheme of ADR-0002 (struct `XBase` plus interface `X`) would need
the type parameters on both and on the `init` functions. A generic *sealed interface* works, since it is a plain Go interface (golden `generics_sealed`). A generic
`enum`, `object` and `value class` do not exist in Kotlin or are other tickets.

### Constraints

- no bound, `Any`, `Any?`: `any`. Go has no non-null constraint; Kotlin checked it.
- an interface or an open class of the program: that Go interface (`T : Shape` is `[T Shape]`); several bounds (`where T : A, T : B`) are an interface that embeds all of them.
- an interface of a Go package (P-570, 2026-12-25): that interface (`T : go.io.Reader` is `[T io.Reader]`); a bound that is another type parameter (`R : Reader, T : R`) has the bounds of that one. A Go type that is no interface is reported.
  The members of the bound are methods on `T` in the body (`x.Area()`).
- `Comparable<T>`: **`any`, and the order is `rt.Compare[T any](a, b T) int`**. `a > b`, `a.compareTo(b)` and `a < b` on a value of a type parameter become `rt.Compare(a, b) > 0`.
  `Compare` returns the order of the primitive types (the Kotlin order of a Double: NaN last, `-0.0 < 0.0`), of `String`, `Char`, `Boolean` and of an enum (the integer behind it), and for
  anything else calls the `CompareTo` method that S3-11 generates (`rt.Comparer[T]`); another value panics with a ClassCastException message.
- a collection (`List<Int>`, `Collection<E>`, `Map<K, V>`, mutable ones; P-775, 2026-12-27): `any`. A constraint `~[]int | ~*[]int` has no `len` and no `range`, and one per representation would make two functions of one. `CollectionBounds` casts the value to the bound where the body
  uses it as the collection (`rt.AsList[int](rt.Erase(x), ..)`), about 40 to 120 ns per use, with an allocation for a read-only list; a `T` that is handed on stays the value that the caller gave. A type argument whose Go type is another one than the bound's cannot be cast: a function that has `T` only as the type of its
  parameters is called with the bound as the type argument, any other use is reported at the call. The header of a library records the parameters that its bodies cast (`casts=T`).
- anything else (`Number`, `CharSequence`, ...): `any`; the body reports each member of the bound that has no Go mapping, with its position.
- a final class as a bound is reported: `[T interface{ *Fixed }]` would be a Go constraint, but a type parameter has no methods of its core type, so the body could not call a member.

### Why `rt.Compare` and not a constraint

A Go constraint `cmp.Ordered | interface{ CompareTo(T) int }` is not allowed (a union may not contain an interface with methods), and the two halves cannot be one interface because `int` has
no method. A constraint of the methods alone (`interface{ CompareTo(T) int }`) would make `max(3, 9)` impossible without wrapper types for every primitive. The helper costs a type switch
and an interface conversion per comparison (the Go compiler removes it for the shapes it can see) and moves the check to Kotlin, which already proved `T : Comparable<T>`. It keeps one
generated function per Kotlin function and call sites that read like Kotlin (`Max(3, 9)`, `Max(NewVersion(1, 2), NewVersion(1, 10))`).

### Generic methods are lifted to package functions

Go methods cannot be generic, so a generic member of a final class is a package function with the receiver first and the type parameters of the class before its own:

```go
func Box_map[T, R any](b *Box[T], f func(T) R) *Box[R] { return NewBox(f(b.V)) }
```

The name is `<Class>_<member>` (`Box_map`), the extension rule of S3-10 (since P-17 the receiver's type arguments are no part of an extension's name, ADR-0021); it is exported when the class and the member are public, and gets the usual `_2` suffix on a clash. A call `b.map { }` is `Box_map(b, f)`.
Non-generic members stay methods and are called as before. A generic member cannot dispatch virtually, so these are reported (golden `generics_unsupported`):

- a generic member of an interface (a Go interface method cannot be generic), of an open or abstract class, an `abstract` / `open` / `override` generic member;
- a generic local function or lambda (a Go function literal cannot have type parameters).

This is the answer to the S3-06 acceptance question: generic overriding is not supported; the diagnostic names the reason and carries the `.kt` position. Q12 is closed by this.

### Explicit type arguments

A call is printed without type arguments when Go infers every one from the arguments: for each type parameter there is an argument whose Go type is exactly the instantiated parameter type and which
is typed (not an untyped constant whose default type is another type: `show(3L)` is `Show[int64](3)`). Otherwise all type arguments are written: no parameter mentions the type parameter
(`emptyBox<Int?>()` is `EmptyBox[*int]()`), the argument is converted on the way (`drain(counter, 3)` is `Drain[int](c, 3)`), or a type argument is `Unit`.
Constructors follow the same rule (`NewBox(41)`, `NewStack[string]()`). A default body of a generic interface is always called with its arguments (`source_label[int](c)`).
The parameters of a call are instantiated before they are used (`Box<Int?>(5)` boxes the `5`: `NewBox[*int](rt.Ptr(5))`).

### Nullable `T?`

A type parameter is the same Go type whether it is written `T` or `T?`; an instantiation by a nullable type makes it nullable: `Box<Int?>` is `Box[*int]`, `Box<Shape?>` is `Box[Shape]`.
`null` where `T?` is expected is `rt.Zero[T]()` (`var zero T`), `x == null` is `rt.IsNil(x)` and `x!!` is `rt.NotNil(x)`; all three work for every nilable Go type.
The consequence is a rule that Kotlin does not have: **a declaration that uses `T?` can only be instantiated with a type argument whose Go type has `nil`** (a class, an interface, `Any`, a type argument that is
itself nullable, a type parameter). `Opt<Int>` where `class Opt<T>(val v: T?)` has no Go type (`*int` is not `int`) and is reported at the use with a hint to write `Opt<Int?>`. The check scans the
declaration once for a `T?` and is applied to every type (`TypeMapper.genericProblem`), constructor call and call of a generic function (`TypeMapper.argumentProblem`). A `T?` of a bound `T : Any`
has the same limit. The alternative (`*T` for `T?`) would make `Box<Point>` hold a `**Point` while Kotlin's `Point?` is `*Point`; it is Q112 (implemented in [ADR-0021](0021-generics-representation-p17.md): `rt.Opt[T]` for a whole-type `T?`).

### `Unit`

`Unit` as a type argument is `struct{}` (D9): `Box<Unit>` is `*Box[struct{}]`, the value `Unit` is `struct{}{}`, and `rt.ToString` prints it as `kotlin.Unit`. `() -> Unit` has no Go result, `() -> R` of `R = Unit` has `struct{}`:
a lambda or function value goes from one to the other where the declaration asks for it (`fun <R> run(f: () -> R)` with `run { println() }`; reported until the [addendum P-662](#addendum-p-662-unit-as-a-result-and-as-a-value)).

### Erasure: star projection and use-site variance

`Box<*>` and `Box<out Shape>` of an invariant `Box<T>` have no Go instantiation. They are **`any`** (nilable: `nil` is null). What works, and is tested (`generics`, `generics_unsupported`):

- passing a `Box<Int>` where a `Box<*>` is expected (the pointer is stored in the `any`) and returning it (`fun erase(b: Box<Int>): Box<*> = b`);
- the unchecked cast back to a concrete instantiation: `b as Box<Int>` is `rt.As[*Box[int]](b, "Box")`. The Go type carries the type argument, so the cast is checked
  more strictly than on the JVM: `*Box[string]` is not a `*Box[int]` and the assertion fails with the ClassCastException message.

What does not work is reported at the position: a member access on an erased value (`b.get()`), `is Box<*>` and `as Box<*>`: Go cannot test for "any instantiation of Box". A real star projection needs
a non-generic interface per class, which is not worth its cost for the POC (Q113). *Update (P-17, [ADR-0021](0021-generics-representation-p17.md)): `Box<*>` of a generic final class is the generated interface `BoxAny`; member access and `is Box<*>` work. `Box<out X>` and open or sealed classes stay as written here.*

### Other types

- `Map<K, V>` / `Set<K>` with a type-parameter key are reported (a Go map needs `comparable`, and the Kotlin `equals` is the Q11 problem).
- a type parameter as the operand of `is` / `as` is converted to `any` first (`any(x).(int)`); `x as T` is `rt.As[T]`.
- `==` of two values of a type parameter is `rt.Equals` (S3-12); `"$x"` and `println(x)` of one are `rt.ToString`.
- `reified` is handled by the inliner (S2-01): a call of an inline function leaves no Go function behind.
- the standard library's `inline` functions have plain type parameters since S3-23: `InlinePhase` marks the type parameters of every `inline` function reified in the IR before the inliner runs, so the inliner substitutes the call's type argument (a type parameter of the caller included) instead of the upper bound `Any?`; a generic user function can call `xs.map { }` on a `List<T>`.

## Consequences

- `TypeMapper` maps a type parameter and an instantiated class; `IrToGo` / `ClassCodegen` print type parameters, lifted members and explicit type arguments; `GoNaming` names type parameters and lifted members.
- `rt` gets `Compare`, `Comparer`, `Zero`, `IsNil`; `NotNil` accepts any type, `Equals` and `ToString` handle the box of a nullable value (`*int`) and `struct{}`.
- `docs/dialect.md` has a "Generics" section. Q12 is resolved; Q111-Q115 record what is left; S3-22 (generic open classes) and S3-23 (generic code over the stdlib) are new tickets.

## Alternatives rejected

- **A constraint for Comparable** (`cmp.Ordered`, or the methods alone): see above; each makes `Int` or a user class unusable.
- **Boxing every type argument into `any`** (full erasure): no static types in the output, a cast per use, and slices of `any` instead of `[]int`; the plan asks for idiomatic Go.
- **A struct of function values per generic interface method** to dispatch generic members virtually: invented types for something that is rare; the diagnostic says what to do instead (a non-generic member, or a top-level generic function).
- **`*T` for `T?`**: the type of a call result would differ from `T?` as the caller sees it (`**Point` against `*Point`).
- **Explicit type arguments at every call**: `Max[int](3, 9)` where Go infers it is noise.

## Addendum (S3-22): generic open, abstract and sealed classes

The scheme of ADR-0002 is unchanged; it only carries the type parameters of the class (spec as written above, the sentence "a generic class that is `open`, `abstract` or `sealed` is not supported" no longer holds):

```go
type Wrapper[T any] interface { isWrapper(); V() T; Get() T; ... }
type WrapperBase[T any] struct { self Wrapper[T]; v_ T }
func initWrapper[T any](w *WrapperBase[T], v T)
func NewWrapper[T any](v T) Wrapper[T]                 // not for an abstract or sealed class
type IntWrapper struct { WrapperBase[int] }            // class IntWrapper : Wrapper<Int>()
type Sub[T any] struct { WrapperBase[T]; Tag string }  // class Sub<T> : Wrapper<T>()
```
A subclass embeds the instantiated base struct (Go allows `WrapperBase[int]` and `WrapperBase[T]` as embedded fields, and the field name is `WrapperBase`), so the selves (`i.WrapperBase.self = i`), `super.f()` (`i.WrapperBase.Describe()`)
and the base `init` call (`initWrapper(&i.WrapperBase, n)`, the type arguments are inferred from the first argument) are the non-generic forms. The marker method is declared on the generic base (`func (w *WrapperBase[T]) isWrapper()`)
and promoted. `x is IntWrapper` / `x as Wrapper<Int>` are `rt.Is[*IntWrapper]` / `rt.As[Wrapper[int]]`; the Go type carries the type argument, so `Sub<String>` is not a `Wrapper<Int>` (stricter than the JVM, as for `Box`).
`is Wrapper<*>` stays reported (Q113). Generic members of open classes stay reported (Q12).

## Addendum (P-662): `Unit` as a result and as a value

Accepted by the owner on 2026-12-27. P-648 made a list of `Unit` a `[]struct{}`; this settles what else of `Unit` compiles.

Built:

- **A lambda without a value where a function type with a type parameter as its result is expected.** With `fun <T> run2(f: () -> T): T`, `run2 { println() }` has `T = Unit`: the lambda is a `func() struct{}` that ends with
  `return struct{}{}`. A function value of type `() -> Unit` (a `func()`) in such a place gets an adapter, as for `() -> Any`. A lambda in any other place stays a `func()` without a result, and so does an inlined one.
  A result that nobody reads makes no variable.
- **The small gaps of `Unit` as a value:** `==` and `!=`, `toString()` and `hashCode()`, `arrayOf(Unit)`.

Not built; each stays a diagnostic (Won't fix list):

- **`Unit?`.** The box `*struct{}` would fit the rule for `T?`, but Go does not say whether two pointers to a `struct{}` are equal, so every comparison would go through the value, and a `x?.let { println(it) }` that nobody reads has to
  stay a statement. About 70 places of the compiler ask for `Unit`; code that works today would be at risk for a type that hardly anybody writes on purpose.
- **A map with `Unit` values.** `map[string]struct{}` is the Go type of a set, and `rt` prints and compares it as one.

## Addendum (P-696): a class that fills in `Unit`

`class C : Cmd<Unit>` with `override fun exec()` for `fun exec(): T` must have `Exec() struct{}`, since `Cmd[struct{}]` asks for it and Go has one method of a name per type.

- The members that override one another are one group (also through a fake override, `class D : B(), Cmd<Unit>`). Where one declaration of a group has a type parameter as its result, each `Unit` one has the result `struct{}`
  (`UnitMembers`). No bridge method: a second method would need another name, and Go drops a result that a caller does not read, so calls are unchanged.
- A `() -> T` of an overridden parameter, result or property is a `func() struct{}` in the override too.
- The other way (a bridge that keeps `Exec()` for direct calls and renames the interface method) is not possible: the name of the interface method is fixed.

A group without a type parameter as a result is unchanged.

## Addendum (2026-12-27, P-781): variance of the program's own generic classes

- **Before.** `Box<Sq>` given as a `Box<Shape>` of a `class Box<out T>` was Go that does not type-check (an internal error), and in a list, a tuple or a sealed hierarchy it could compile and be wrong: a `Res[*Sq]` is a `Res[Shape]` for Go when no method names `T`, but the `*Ok[*Sq]` in it is no `*Ok[Shape]`, so `r is Ok` was false.
- **Decision.** A value of the static type `Box<Shape>` is a Go `*Box[Shape]`, always. A constructor or generic function call at a place that expects the wider type gets the type arguments of that place, before the inliners run (`WiderClassArguments`). An object that exists with other type arguments is reported with a way out (`WidenedClasses`); it is taken as it is only where Go takes it and no test in the program could tell. For a library, tests in files that are not compiled here count as present.
- **Smart casts.** The narrower type that Kotlin gives a variable after an assignment has the type arguments of the declared type; what is read from the object has the cast. Where a use needs the narrower type arguments themselves, the smart cast is reported.
- **Rejected.** A copy of the object at the widening point, as for lists ([ADR-0021](0021-generics-representation-p17.md)): identity (`===`), a `var` and state set in the body would be observed differently. A generated non-generic interface per class (`BoxAny` used for every variance) would let existing objects be used as they are, but changes the Go type of every such parameter; it needs a decision of its own.

## Addendum (2026-12-28, P-784 and P-785): arrays, and a class that fixes the argument

- **Arrays.** An `Array<out Shape>` is a `[]Shape` wherever a declaration writes its type (parameter, result, field, element), so the decision of P-781 holds for `Array` as for a class of the program: an array made at the place is made with the wider element type, by the same pass (`WiderClassArguments`), and one that exists is reported.
- **A local or a top-level property has no written type in Go.** `a := squares` was right before and stays so: such a variable that is another name of an existing array takes over the type of that array in the IR (`ArrayVariables`), and with it what is read from it. Without that a `*Sq` was treated as a `Shape`, and a null element was a typed nil.
- **Arrays of functions with the result `Unit`.** The `[]func() struct{}` of a declaration with `Array<() -> T>` (addendum P-662) is another Go type than the `[]func()` of an `Array<() -> Unit>`, although Kotlin has one type. The IR gets the Go type before the loops are lowered (`UnitMembers`, `ArrayVariables`), so the elements are converted where they are used. An array that is made where it goes to such a declaration (`arrayOf({ .. })`, `Array(n) { .. }`) is made as a `[]func() struct{}` (`WiderClassArguments`, whose places have the marked type), a lambda in it as a `func() struct{}` literal; an array that exists is reported as any other. Lists, maps, `Lazy`, `ArrayDeque` and classes of the program that hold such functions follow the same rule (P-789): `ArrayVariables` gives each parameter, variable and call the type of what it holds, through the declaration of the member that is read; a sequence keeps Kotlin's type, because it is converted lazily. All this is needed only where a value of the class becomes one of the interface: for a generic interface of a program that is nowhere a type but in supertype lists, the first pass (`InterfaceUses`) says so, and its overrides keep Kotlin's types for the functions inside other types. The rule counts everything as a use that it does not know to be none; a miss would be Go that does not type-check. It is off for libraries, exports and modules without a `main`, whose signatures must not depend on other code, and is one answer for main and test sources and for all `@file:GoBuild` selections. A test that uses the interface changes the signature in the Go of `gokt test`, not in that of `gokt build`.
- **Rejected for arrays.** A copy at the widening point as for lists ([ADR-0021](0021-generics-representation-p17.md)): Kotlin sees a later write through both names, so a program that writes would be silently wrong. An index view (an interface with `Get` / `Set`) for every `Array<out T>` parameter would change `vararg` and every Go-facing signature.
- **Tests for a class that fixes the argument (P-785).** `c is IntCell` of a `Cell<Any>` with `class IntCell : Cell<Int>` is an impossible type assertion for Go when a method names the parameter. No such object can be behind the value since P-781, so false is the answer Kotlin gives for every program that compiles; the assertion goes through `any(c)`, as for the tests that `go vet` rejects (P-386). A diagnostic would refuse programs that are right.
