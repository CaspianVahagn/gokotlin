# 0002 · Inheritance: struct embedding, a `self` field per open class, an interface of the virtual methods

## Status

Accepted

## Date

2026-12-01

## Context

Kotlin classes are final unless declared `open` or `abstract`, and an `open` member of a class can be overridden. Go has struct embedding, which
promotes the fields and methods of the embedded struct, but a promoted method is **not virtual**: a method of the base struct that calls `b.F()`
runs the base `F`, never the override of the embedding struct. Kotlin semantics need dynamic dispatch from base-class bodies, from base-class
constructors and initialisers, and `x is Shape` / `x as Shape` against the class.

Constraints: spec `04-type-system.md#inheritance-s3-06-adr-0002-candidate`, plan D11 (a reference to an open class is a Go interface value, `nil` is
`null`), D22 (naming), S3-01 (final classes are plain structs and stay so: no `self`, no interface, zero overhead).

The ticket asks this ADR to decide four things: the interface naming, how `is Shape` is checked, how abstract members are represented, and how a
base constructor reaches an override.

## Decision

A class that is `open` or `abstract` becomes **two Go types**; a `final` class (also a subclass of an open one) stays one struct.

```kotlin
abstract class Shape(val name: String) { abstract fun area(): Double; open fun describe() = name + " area=" + area(); fun twice() = describe() + describe() }
open class Square(val side: Double) : Shape("square") { override fun area() = side * side }
class Cube(side: Double) : Square(side) { override fun describe() = "cube " + super.describe() }
```
```go
type Shape interface { isShape(); Name() string; Area() float64; Describe() string; Twice() string }   // the virtual-method set
type ShapeBase struct { self Shape; name_ string }                                                   // data + non-virtual part
type Square interface { isSquare(); Side() float64; Area() float64; Shape }
type SquareBase struct { ShapeBase; self Square; side_ float64 }
type Cube struct { SquareBase }                                                                      // final: one struct, no self, no interface
```

1. **Naming (`_vt` interface).** The Kotlin class name is the Go **interface**, so every Kotlin value of type `Shape` is a Go `Shape` (parameters, fields,
   locals, `[]Shape`, `nil` for `null`). The struct is `ShapeBase` (`shapeBase` for a class that is not public). The spec's `Shape_vt` is not used: it would
   put a non-idiomatic name in every signature the Go programmer reads. The struct name is a package-level name resolved like any other (`GoNaming`).
2. **Dispatch.** Every open class has a field `self` of **its own** interface type; the field of a subclass level shadows the one of the base level, so
   the body of `ShapeBase` calls `s.self.Area()` and the body of `SquareBase` can call members that `Square` itself introduced. A member is called
   through `self` when it is not `final` and the receiver is `this` of an open class (a call on another value is an ordinary interface call). `this`
   used as a value inside an open class is `recv.self` (the most-derived object; `*ShapeBase` of a `Circle` does not implement `Shape`). A `final` member, a
   `private` member and any call inside a final class are static Go calls (Go's promotion resolves them to the right implementation).
3. **`super.f()`** is a static call on the embedded base struct: `c.ShapeBase.Describe()`. `super<I>.f()` of an interface default is the package function of the default
   body, `i_f(c)` (S3-05). Neither goes through `self`, so there is no recursion into the override.
4. **Abstract members** are only methods of the interface (no body, no method on the struct); an abstract class has no `NewShape` function, so it cannot be instantiated
   (Kotlin rejects `Shape()` in the frontend anyway).
5. **Constructors in two steps.** For every constructor the most-derived class does: allocate the struct, **set `self` of every open level**, then run the
   constructors from the base class down. The part that is shared with subclasses is a function `initShape(s *ShapeBase, ...)`; `NewShape(...) Shape`
   (open, not abstract) allocates, sets `self` and calls it. A final subclass does the same inside its own `NewCircle(...) *Circle`:
   `c := &Circle{}; c.ShapeBase.self = c; initShape(&c.ShapeBase, "circle"); c.R = r; return c`. Because `self` is set before any `init` function runs, a
   base initialiser or `init` block that calls an open method reaches the **override**, as in Kotlin; the fields of the subclass hold their Go zero value at
   that moment (Kotlin: `0` / `null` / `false`; a `String` reads `""`, not `null`).
6. **`is` / `as`.** `x is T` is `rt.Is[T](x)` (a Go type assertion `_, ok := x.(T)`), `x as T` is the assertion `x.(T)` (panics on failure; ClassCastException from S4-03),
   `x as? T` is `rt.AsOrNil[T](x)`, and the implicit cast of a smart cast (`if (s is Circle) s.r`) is `s.(*Circle).R`. For an open class `T` the check is against the **interface**;
   to keep it sound the interface has an unexported **marker method** `isShape()` that only `ShapeBase` defines, so a type that has the same methods by accident is not a `Shape`.
7. **Properties of an open class** are reached through the interface value, so a non-private property has accessor methods (`Name()` / `SetName(v)`) and the field is `name_`;
   inside its own class a `final` property with default accessors is read and written as the field. A derived field whose name is already used by a base member is
   mangled (`sound_2`); the names a superclass took are taken in the scope of its subclasses.
8. **`protected`** is unexported like `private` (D22): a member of an open class that is not public is a method of the interface with an unexported name, which is callable inside the package.
9. **Go has no covariance**: an override whose Go signature differs from the member it overrides (a narrower result type) is reported `unsupported`. `toString` / `equals` / `hashCode`
   overrides stay S3-12, exceptions as superclasses S4-01, sealed S3-07, an `object` or an inner class that extends a class are reported.

The scheme lives in `ClassCodegen` and `GoNaming` (naming of the extra types, `initX`, the scope of inherited member names) and in the `IrToGo` handling of `this`, calls and type operators.
No IR lowering of its own was needed (the ticket proposed an `InheritanceLowering`): `ClassLowering` already leaves the delegation to the superclass and the initialiser statements in the
constructor body in the right order, and every decision above is a printing decision.

## Consequences

- Final classes are untouched (the existing goldens did not change); a final subclass costs one embedded struct and one pointer-sized `self` per open ancestor.
- A virtual call inside a base class is one interface method call; a call from outside through the interface is the same. A call on a `*Circle` is static.
- Every open class puts one more word (`self`) in the object per open level, and a subclass of an open subclass has several `self` fields that all point to the same object.
- A Go program that wants to embed or extend these types has the interface `Shape` and the unexported marker: it cannot implement `Shape` outside of the generated package. Exported API stability of the base/derived types is S6.
- `docs/dialect.md` gets the section "Inheritance and its cost". Open points: Q95 (a subclass field reads zero, not null, during base initialisation), Q96 (`is` / `as` only between classes of the user's code).

## Alternatives rejected

- **Composition with an explicit vtable struct** (`type ShapeVT struct { Area func(*Shape) float64 }`): the cost of one indirection per call and a handwritten table, unreadable Go, and it does not make
  `is Shape` or interface assignment natural. Rejected for readability and because Go interfaces already are vtables.
- **Embedding without `self`, relying on promotion**: base bodies call `b.Area()` statically, so overrides are not seen from the base. This is exactly the trap the ticket names; it breaks the first
  example (`open fun f(); fun g() = f()`).
- **One `self` at the root typed with the root interface, type assertions at use**: it makes every virtual call introduced below the root a runtime assertion. A `self` per level costs a word but no checks.
- **Names `Shape_vt` (interface) and `Shape` (struct)**: matches the spec sketch, but then the Kotlin type `Shape` is a Go `*Shape` for a final class and `Shape_vt` for an open one; the same Kotlin name would map to
  two different Go names depending on a modality. Rejected: the Kotlin name is always the type a user of the value writes.
- **Passing the embedded struct pointer around (`*ShapeBase`) as the value of `this`**: loses the most-derived identity (`Attach` returning `this` would return the base). `self` is the identity.
