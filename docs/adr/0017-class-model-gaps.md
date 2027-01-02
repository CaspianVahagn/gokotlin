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

## Amendment (P-21, 2026-12-03): phase 2

Supersedes points 3, 4, 5 and 6 where they say "reported", and extends point 1 and 7. The owner decisions of 2026-12-03 are binding: the enum `init` code stays at program start (Q191, only documented), and a failed class initialiser is `ExceptionInInitializerError` once, then `NoClassDefFoundError` (Q192).

1. **`rt.ClassInit`** (companions and objects) has a state (pending, done, failed) and a name (`rt.ClassInit{Name: "Config"}`). After the initialisation `Run` is one atomic load; the goroutine id (`runtime.Stack`) is read only while the state is pending. An initialiser that panics with an Exception makes the first use throw `ExceptionInInitializerError` (the exception is its `cause`, no message); an `Error` (`TODO()`, an assertion) is rethrown as it is; the state is then failed and every later use, also from another goroutine that waited, throws `NoClassDefFoundError("Could not initialize class Config")`. The initialiser is never run again. `LinkageError`, `ExceptionInInitializerError` and `NoClassDefFoundError` are in `rt/throwable.go`, `stdlib/src/kotlin/Exceptions.kt` and `TypeMapper.EXCEPTIONS`.
2. **Objects** (point 4) use `rt.ClassInit` instead of `sync.Once`: `func Counter() *counter { counterClassInit.Run(func() { newCounter() }); return counterValue }`. The constructor of a lazy object stores the new object into `counterValue` right after the allocation, before the initialisers run, as the JVM sets `INSTANCE` first: an initialiser that reads its own object is the re-entrant `Run` that returns at once and gets the half-initialised instance. The diagnostic of point 4 is gone.
3. **Companion `init { }` blocks**: a companion with an `init` block is lazy (point 3). `ClassLowering` turns the blocks of a companion (and of an enum entry body) into private functions of origin `GoktOrigins.INIT_BLOCK` in place, so that every lowering that handles function bodies handles their statements, and `ClassCodegen` prints their statements into `initConfigCompanion` between the property initialisers, in declaration order. A property without an initialiser that a block assigns is the variable only; its field (`IrGetField` / `IrSetField` inside the blocks) is the unexported variable, not the accessor.
4. **`lateinit` outside a class** (point 5): a top-level or local `lateinit var` is `rt.Lateinit[T]` (`Get(name)`, `Set(v)`, `IsSet()`); there is no accessor to put the check in, so the variable is the holder. Members keep the field and accessors.
5. **SAM** (point 6): the `fun interface` may have default members and superinterfaces of the program; `T<Func>` has the abstract method that calls the func value and a forwarder (`forwarder`, as in a class) for every other member of the method set. A generic abstract method is a Kotlin error; a generic default member is the generic-member diagnostic of the interface.
6. **Enum entry bodies** (point 1): a property with a backing field that is the entry's own or overrides a `var` is a package variable of the entry (`opAddExtra`, set in the Go `func init()` after the entry's constructor statements, in order with its `init` blocks, `this` is the entry); the overridden getter and setter return and assign it. A member without a result returns from its case. A delegated or `lateinit` property and an inner class stay reported. The enum `init` code runs at program start (Q191, owner decision).
7. **Companion implementing interfaces**: the members stay package-level; the empty struct `pCompanionType` has methods that call them and forwarders for the interface defaults, `var PCompanion = pCompanionType{}` is the value, `IrGetObjectValue` of the companion reads it, and `P.describe()` of an inherited default is a method call on it. A class or non-program supertype of a companion is reported.
8. **Default `toString`** (point 7, Q194): `rt.RegisterClassName(new(AnimalBase), "Animal")` in a generated `func init()` for a class without `toString` whose struct is named differently; `rt.ToString` looks the name up (a `sync.Map` keyed by the struct type) only when it prints such an instance. A generated method was rejected: it would add a method to every method set (open classes' interfaces included) and a name to every class; the registry costs nothing for a class whose Go name is its Kotlin name.

Consequences: the generated `sync` import of lazy objects is gone (goldens of lazy objects and companions changed); programs that relied on the old diagnostics compile. Left over: Q216.

## Amendment (P-645, 2026-12-26)

A companion property that constructs an object from constants (`val UP = Vec(0.0, 1.0)`) no longer makes its companion lazy, when nobody can see the constructor run: a class of the program with no `init` block and no superclass whose constructors only store parameters and constants, with constants or such constructions as arguments, and whose own companion (if it has one) is eager by the same rule. The property is the package variable `var VecUp = NewVec(0.0, 1.0)`, not the accessor `VecUp()`. Everything else of point 3 is unchanged: any other constructor or function of the program, `println` or an `init` block keeps the whole companion lazy.

## Amendment (P-875, 2027-01-01)

Point 3 kept a companion eager when its initialisers only call the library. An initialiser that throws (`val z: Int = error("no")`, `"x".toInt()`, `xs[3]`) then ended the program before `main`, and a `catch` at the first use never saw it. The rule is now: a companion is lazy when an initialiser runs code of the program, prints, **or may throw**, or when there is an `init` block. What is not known to be harmless counts as what may throw.

- There is one predicate, `companionRunsAtFirstUse`; the question whether an initialiser may throw is `InitialiserFailures`. It walks the initialiser after the inliners, so the body of an inlined stdlib function is looked at. For an intrinsic it reads the Go template (`IntrinsicSpec.neverFails`): functions of `rt` and Go that never panic are in a list, and a function missing there makes a companion lazy, never wrong.
- An index is harmless when it is always inside an array of a constant size (`BooleanArray(256).also { t -> for (c in 'a'..'z') t[c.code] = true }`): lookup tables stay package variables, which Go reads without a check.
- `CompanionStarts` decides once, before the first pass that asks, and keeps the answer at the class: later passes change the form of the initialisers (a loop over a range becomes a counting loop).
- No companion in the existing goldens or in nine projects of the showcase changed.

## Amendment (P-880, 2027-01-01)

The JVM initialises the superclass of a class before the class. A companion is therefore also lazy when that of a superclass is (`startedSuperclass` in `Evaluation.kt`, asked by the one predicate `companionRunsAtFirstUse`) and it has something that Kotlin uses through the class: a property that is no constant, a function, or an interface. `initSubCompanion` begins with the start of the nearest such superclass, which starts those above it, so the order costs nothing after the first use.

- A class whose companion has nothing to use, or that has none, gets no `rt.ClassInit`: the constructor of the superclass starts it. Only where the arguments of that constructor have an effect does the constructor of the subclass start it first. The price is the name in the later `NoClassDefFoundError`, which is that of the superclass.
- The header of a library keeps the private companion of a class that can have subclasses, without its members, because it records the Go names of the start.
- Not taken: the `NullPointerException` of the JVM for a superclass that uses the companion of a subclass while that one starts. The JVM gives it only outside of the subclass's own code, so `rt.ClassInit` could not tell.

## Amendment (P-884, 2027-01-01)

`new` starts the class before the arguments of the constructor are evaluated; the Go constructor starts it after them. The trigger therefore also stands in front of a constructor call, as the statement that a companion used as a value has (P-675), where the program can tell: an argument (or a default) writes, prints or may fail, or reads what the start writes (`startIsSeen` in `ConstructorStarts.kt`, asked by the pass and by the constructors for `this(..)` and `super(..)`). The constructor keeps its own trigger, which then costs one atomic load. `CalleeEffects` counts the start as part of the constructor call, so a read in front of it gets a temporary.

- Kotlin's compiler moves the `new` behind the arguments where code in them cannot run above an unfinished object: a `try`, a loop, a jump, a `suspend` call, an inlined lambda. `LateStarts` marks these calls before the inliners run. The rule was found by comparing 134 forms of an argument with the JVM; it is that of the compiler 2.5.0, no part of the language. Seven functions of gokt's stdlib are `inline` and not in Kotlin's (`joinToString`, `chunked`, ...), they are named in the pass.
- The header of a library keeps the private companion of a final class too when a constructor with parameters is visible, for the Go name of its start.
- Not taken: a trigger in front of every call. It would be right as well, but a program in which nobody can see the difference keeps its Go.

## Amendment (P-886, 2027-01-01)

The JVM starts an enum class at the first read of an entry and a value class at the first constructor call. An entry is a Go constant and a value class its value, so neither can start anything itself, and a check at each use would be paid by every enum with a lookup table in its companion. So a second question is asked of these companions only: can the program notice when it starts (`NoticedStarts`: it prints, writes something that is not its own, may fail, or reads what may change)? What is not known counts as yes. A "no" keeps the Go of before.

- Enum: the pass `EntryStarts` puts the trigger (the companion as a statement, as for a constructor call, P-884) in front of the first read on each path. A value of the type is proof that the class has started. The pass runs before the inliners, which write an entry where the parameter is read. `valueOf` starts the class itself.
- Value class: the constructor starts it, which is the order of the JVM for `@JvmInline`; one without the annotation has the trigger in front of the call as well, like `new`.
- The tables of such an enum may be set in a Go `init()` (`StartOrder`): the start reads them, and a lambda in an entry may lead back to an entry.
- The header of a library has the role `quiet` for a companion whose start nobody can notice, and keeps the private companion of an enum.
- Not taken: entries as variables or functions (the Go of every enum would change), a check in `String()` and the members (the value exists already there), and the JVM's class with the tables of all `when`s of a file, which starts enums together that have nothing to do with each other. The last one and an entry argument that starts another enum at program start (Q89) are warnings.

## Amendment (P-887, 2027-01-02)

A call of a companion's member reads the companion first on the JVM, which starts the class, and then evaluates the arguments; the Go function of the member starts it after them. The pass `ConstructorStarts` therefore puts the same trigger in front of such a call, where the program can tell. The Go function keeps its own trigger.

- No trigger when the first thing that the arguments run is a use of the companion itself (`startsFirst`: `E.v += f()` reads `E.v` first), in the class and its subclasses, and for what the inliners replaced. Unlike `new`, nothing in an argument moves the start behind it.
- The question is asked more closely than for a constructor (`memberStartIsSeen`), since these calls stand in hot loops: it looks into the functions of the program for what may fail (`InitialiserFailures(program = true)`), and knows the loops and the `return`s of inlined stdlib functions, so `E.g(xs.map { it + 1 })` gets no trigger and `E.g(parse(s))` gets one. A start that only fills a table (`val table = IntArray(256) { .. }`) needs none in front of `E.g(xs[i])`. Constructor calls keep the older rule (P-894).
- A companion is never kept in a temporary, since it is no value in Go (it was refused): where a pass would make one, the start stands in its place and the companion is named again. `CompanionReceivers` does this for the temporaries of fir2ir (named arguments in another order, `E?.g()`, `E[i] += x`, destructuring), `companionOperand` for the passes that move operands out of an expression. A pass that makes temporaries of operands has to ask it.
- The price is a second check in front of the one in the function. `rt.ClassInit.Run` is small enough for Go to inline since then, so that a loop with both is faster than one with the single call was.
