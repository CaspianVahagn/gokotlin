# 0017 · Class model gaps (phase 1): enum entry bodies, lazy companions, `lateinit`, SAM conversion

## Status

Accepted (P-09, phase 1).

## Date

2026-12-02

## Context

Five class features were reported unsupported (Q13/Q89, Q92, Q85, Q87, Q107): enum entries with bodies, companion initialisers that run program code, a checked `lateinit`, the conversion of a lambda to a `fun interface`, and `toString` / `hashCode` of a class without an override. Each needs a representation choice; none changes the representation of an existing, working construct, except `lateinit` (a field before, accessors now) and a companion whose initialisers run program code (package variables before, accessors now).

## Decision

1. **Enum entry bodies** keep `type Op int` (ADR-0002 style subclasses are not used: an enum value is an `int`, `switch`, `==`, map keys and tables stay as they are). A member that an entry overrides (or an abstract member, or an interface member that the entries implement) is a method that switches on the receiver and calls the entry's function (`case OpAdd: return opAddApply(o, a, b)`); the last case of an abstract member is the `default`, a member with a body runs it after the switch for the entries that do not override it. The functions of an entry body are package functions with the entry first, `opAddApply(o Op, ...)`; `isUserClass` and `names.receiver` treat the entry class as the enum, so `this`, `name`, `ordinal`, properties and members of the enum read as in the enum's own methods, and a call of a function that only the entry declares is a call of its package function. An entry body may declare functions and override properties (`override val x = ...` or with a getter); its own properties, `init` blocks and nested classes are reported. `ExpressionToStatementLowering` also lowers the bodies of entries (it walked classes only).
2. **Enum constructors** that do more than store properties (`init { println(..) }`, a secondary constructor with a body) run per entry in a Go `func init()`, entry by entry, with the entry's argument values substituted for the constructor parameters (the secondary constructor's delegation chain is followed, primary first). Divergence from Kotlin, which runs them when the enum is first used: they run at program start, like Go package initialisation and top-level properties (S1-09). An enum constant is a Go `const` and cannot trigger anything.
3. **Lazy companion** (a property initialiser that calls code of the program or `println`; literals, constants and library calls stay eager package variables): the values are unexported package variables, `func initConfigCompanion()` assigns them in declaration order, a property is its accessors (`ConfigDefault()`, `SetConfigCount(v)`), and the accessors, the companion functions and the constructors of the class begin with `configClassInit.Run(initConfigCompanion)`. `rt.ClassInit` is not `sync.Once`: the goroutine that is running the initialiser and uses the class again returns at once (the JVM lets the initialising thread see the half-initialised class), other goroutines wait. `sync.Once` would deadlock for the common `val instance = Config()` (the constructor is a trigger). The goroutine id is read from `runtime.Stack` on the slow path only. A panicking initialiser leaves the class uninitialised (no `ExceptionInInitializerError`).
4. **Objects** (Q93) keep `sync.Once`; an initialiser that reads its own object is reported at the read (`.kt:line:col`) instead of deadlocking.
5. **`lateinit`** (members of classes): the field is `x_`, the getter `X()` checks and calls `rt.LateinitFailed("x")` (throws `UninitializedPropertyAccessException`, added to `rt`, the stdlib and `TypeMapper.EXCEPTIONS`), the setter `SetX(v)` marks it set. Unset is `x_ == nil` for a final class of the program (`*T`), else the flag field `xSet`. `::x.isInitialized` (declared in `stdlib/src/kotlin/Lateinit.kt`, replaced by the backend) is the flag or the nil test. A top-level `lateinit` is reported.
6. **SAM conversion**: the `fun interface` gets `type checkFunc func(...)` and one method that calls the func value; the conversion is `checkFunc(<func value>)` (`GoNaming.samFunc`, exported only in multi-package projects, like an object's type). Only a `fun interface` with one non-generic abstract method and no default member or superinterface; others are reported at the conversion.
7. **Default `toString` / `hashCode`** are `rt.ToString` / `rt.HashCode` on the receiver (`ClassName@hex`, the hex of the identity hash, which is the address); a string template and `println` of such a value call `rt.ToString` too.
8. **Exception members** (Q116): `Kind Message Cause Stack Unwrap Error String AddSuppressed Suppressed` are reserved in an exception subclass; a member with such a Go name gets the `_` suffix (`Kind_`). An override of `message`, `cause`, `toString` keeps its name.

## Consequences

- A `lateinit` property and a lazy companion property are accessor calls, not field selectors: Go code that used `h.Tag` now calls `h.Tag()` (`classes_ctor.go`).
- Enum init code and entry `init` order differ from Kotlin when the enum is not the first thing a program uses (Q89 residual, listed in `docs/dialect.md`).
- Dispatching members switch linearly over the entries (an enum is small); a table of functions would be faster for large enums and can replace the switch without changing the callers.
- A lazy companion is only chosen when an initialiser runs the program's own code; a program with a pure initialiser sees no change.
