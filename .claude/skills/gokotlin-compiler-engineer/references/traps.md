# Traps

Each of these produced a real bug here, most of them silently wrong. The ids lead to the ticket and the CHANGELOG entry.

## Null and typed nil

- A nil `*C`, nil slice, nil map, nil func or nil box that goes into an interface or `Any?` is **not** `== nil` (P-771, P-737, P-462, P-512, P-489). Every new path into an interface type goes through the conversion functions, never a plain Go assignment.
- Null and the empty collection are different values, also inside a list, a `Result` or a type parameter (P-405, P-731).
- `a == null` with the literal calls no `equals`; `a == b` with `b` null does (P-704, P-712).
- `T` may stand for a nullable type: `T = String?`, `Int?`. Test every generic change with such an argument (P-582, P-510).

## Static type against Go type

- The type of an IR expression is Kotlin's; the Go value may be narrower. After inlining, a `val` of a wider type often holds the narrower type of the inlined result (P-771, P-777). Ask `goValueType`, not `e.type`, when you decide on a conversion.
- `IMPLICIT_CAST` and upcasts often emit nothing. Seeing through **all** of them makes temporaries declare types they do not need: in P-776 this changed four unrelated goldens. Restrict to the casts that your change records.
- Smart casts give the read a narrower type than the variable (`var b: Box<Shape>` after `b = Box(Sq(3))`), and the Go variable keeps the declared one (P-778, P-781).
- Elements with different static types may still be equal: `List<Int>` and `List<Int?>`, `Box<Int>` and `Box<Any>` (P-481).
- `is` / `as` in a `when` uses a different path (a Go type switch) from `x is T` alone. Fix and probe both, with and without a `null ->` branch (P-742, P-743).
- `case any:` is true for everything: a type test whose target maps to `any` must be refused (P-742).

## Conversions and smart casts (from P-777, P-778)

- Whether two types need a conversion is a question about Go: `TypeMapper.map(a) == TypeMapper.map(b)`, not `a == b`. Inside a lowering wrap it in `TypeMapper.withIdentityNames { }`; without it classes of the program map to null.
- `exprAs` and `convertGo` in `IrToGo.kt` are ordered `when` chains: an earlier general branch (box, nil interface) wins over your later special one. A new conversion usually needs a guard there, and changes in `elementWidenProblem`, `ownConversion` and `widenPart`.
- `rt.Widen` panics on `*int` to `int`, but asserts `Shape` to `*Sq`. Ask `elementWidenProblem` before you emit it.
- An `Iterable` value is a view (`SliceIterable`, `PtrIterable`, `SetIterable`, `WidenIterable`): a type assertion must see through it (`unviews` in `IrToGo.kt`, `listOf` in `rt/cast.go`).
- `ReturnableBlocks.StripCasts` removes an `IMPLICIT_CAST` within one class (`List<Shape>` to `List<Sq>`); a cast that matters is kept in `narrowedVariable`.
- An inlined parameter is an alias of its argument, with the argument's type; `narrowedElsewhere` and `keepsType` decide which parameters stay variables.
- After `ReturnableBlocks` an inlined call is `BLOCK { VAR result; writes; GET result }`; before it, a returnable block with `tmp0` temporaries. Choose the one you need, then the place in `Phases.kt`.
- Changing the type of a variable is not enough: every `IrGetValue` has a type of its own, and `intrinsicArg` converts by the receiver's type arguments. Retype the reads too.
- `smart cast to X` in a message is an `IMPLICIT_CAST` of fir2ir, which also puts it into the temporaries of `?.` and of destructuring.

- A conversion rule in one entry point leaves holes: `exprAs` (expressions), `convertGo` (Go values already made), `intrinsicArg` (stdlib arguments), and inside containers `resultValueProblem`, `elementWidenProblem`, `tuplePartProblem`.
- An `IMPLICIT_CAST` that narrows has two causes: an assignment (`Box<Shape>` to `Box<Sq>`, the Go types differ) and a type test (`Res<T>` to `Err`, right). Only the first is a problem: `IrToGo.castsArgumentDown`.

## Classes of the program with type arguments (P-781)

- A value of the static type `Box<Shape>` is always a Go `*Box[Shape]`: `WiderClassArguments` makes it so where the object is written, and one that exists is a diagnostic. Keep this invariant in every new path.
- Go interfaces are structural: a `Res[*Sq]` passes as a `Res[Shape]` when no method names `T`, and then `is Ok` is silently false. Ask `WidenedClasses.inSignatures` and `hidden`. Go cannot infer `T` from such an argument either (`namedInGo`).
- For a `MutableCollection<in T>` receiver Kotlin infers the narrower `T` (`boxes += Box(Sq(2))`): the receiver decides, not the argument.
- Mapping a type during code generation registers imports. A scan before the declarations changes the import aliases of the file.
- A name in a message may come from an inlined body (`accumulator_1`): a read is the program's own only if its source length is the length of the name (`classWayOut`).

## A box given to a `T?` (P-788)

- After `exprAs(a, u)` the Go value already has the type of `u`. Choose what is done with it (`OptBox`, `OptNil`, `Some`) from `u` (`TypeMapper.hasNil(u)`), not from `a.type`. The same mistake is possible wherever a conversion is followed by a decision on the type before it.

## Super constructor calls (P-786)

- Go infers the type arguments of `init<Base>(&x.Base, ..)` from the embedded base. Write them only where an argument contradicts it (`baseTypeArguments`), never through `typeArguments` without a receiver.
- `contradictsInference` counts a `T?` parameter although its argument is already `rt.Some[any](k)`; ordinary calls hide that. Hence the flag `ofBase`.

## Arrays and loop variables (P-784, P-785)

- A Kotlin variable's type is not always its Go type: `val a: Array<out Shape> = cs` is `a := cs`, a `[]*Sq`. A rule in `exprAs` that compares IR types misses it. `ArrayVariables` corrects the IR type; do that first.
- `ForLoopsLowering` keeps the element as it is under a wider loop variable. With the wide IR type a nil pointer goes into an interface as a typed nil, silently (`ForLoopsLowering.narrowed`).
- Do not narrow the type arguments of a stdlib call before it is inlined: its result type changes with it. Do it after `ReturnableBlocks`.
- The body of a default setter is an `IrSetField` of its own parameter: a collector of assignments skips `DEFAULT_PROPERTY_ACCESSOR`.
- Variables that swap their values need their type as a group; one at a time finds nothing.
- `TypeMapper.fqName` is null for a nullable type.
- A class that fixes the type argument of its supertype (`IntCell : Cell<Int>`) is no `Cell[any]`: Go refuses the assertion on the value and takes it on `any(c)` (`fixesArgument`, `vetOperand`).

## `() -> T` with `T` = `Unit` (P-784, P-789)

- `func()` and `func() struct{}` are one Kotlin type. The IR says which one a value is with `TypeMapper.unitResult`; mark a type before the loops are lowered (`ArrayVariables`), or what is read from it keeps Kotlin's type.
- A signature rule has two readers: the pass that sets the type (`UnitMembers`) and the override check (`ClassCodegen.agrees`). A `vararg` element needs a case of its own in both.
- A call on `h: H` with `H : B<Unit>` has no class in `supertypeAs`: ask `receiverAs`, which looks at the bounds.
- A lambda of a stdlib function that stays a Go call (`sortStableInPlace { a, b -> .. }`) has parameters of its own type: when the element type of the receiver changes, change them and their reads too (`ArrayVariables.narrowed`).

## Evaluation order

- Kotlin evaluates operands left to right; Go leaves the order of variable reads and calls open. `f(e(a), a.x, g(a))` needs temporaries (P-476).
- A template, `==`, a collection literal may run the program's `toString` / `equals` / `hashCode`, also behind an interface or in a list (P-692, P-693). Use `Effects` / `CalleeEffects`; unknown means "runs code".
- Moving or repeating a read is only right if nothing in between can change it: a `var` captured by a lambda or an object, a `ptr(x)`, a `val` with a custom getter, a lazy companion (P-473, P-586).
- Lazy Go forms (views, closures over a `var`) hold what the variable has later, not what it had then (P-508, P-507, P-521).
- Map literals: constant keys first in Go, last one wins in Kotlin (P-572).

## Equality, hashing, order

- Go's map order is random: nothing that is compared, hashed or printed may depend on it (P-767). A test that is green once proves nothing; compare sorted, or run it several times.
- A set-like value behind `Collection` / `Iterable` must keep set equality (P-767, P-772).
- `T` as a map key or set element: `T` is not enough to know its equality. Generic declarations are refused for `Any`, `Number`, `MutableList`, sets, maps, functions (P-741, P-755, P-756).
- `Double` / `Float`: `==` on the static type is IEEE; in `equals`, `compareTo`, collections and data classes NaN equals NaN and `0.0` is not `-0.0` (P-408, P-475).
- Two instances of a struct without fields can be one address in Go (P-728).

## Inlining and lowerings

- A lambda of an inline call is copied to every call site: classes, labels, temporaries and `return` targets inside it need care (P-317, P-580). Declarations inside a copied expression need `deepCopyWithSymbols`.
- `return` in an inlined lambda leaves the outer function; `break` / `continue` may cross a `try` (ADR-0008) or a Go `switch` (`codegen/Labels.kt`).
- An inline function of the program is itself lowered and then copied. A default argument may contain inlined calls (P-390).
- A flag or IR attribute set by one pass can be lost by a later copy: decide `copyByDefault` of an `irAttribute` on purpose.
- Ranges ending at `Long.MAX_VALUE` / `MIN_VALUE` overflow the loop counter (P-700); a `step` must be positive.

## Names

- A member called `string`, `error`, `goString`, `is`, `as`, `unwrap`, `marshalText`, `equals` can become a method that Go's packages call by themselves (P-445, P-751). `fmt` prefers `Error()` to `String()` (P-750).
- Two Kotlin names can become one Go name (overloads, `foo` / `Foo`, a type and its companion): `GoNames` decides, never build a Go name yourself.

## Go libraries

- A Go function may return data together with an error (`Read` with `io.EOF`, P-746, ADR-0054), a nil slice for a non-null list (P-340), or a typed nil error.
- The nullability of a stub depends on what else the program imports (transitive binding). Test an interop change with and without the second import.
- Go structs read from a slice or map are copies: comparing them by identity can never be true (P-460).

## Libraries and `--prod`

- `--prod` sees the whole program and removes, renames or devirtualises; a library build sees less than the whole program. A decision like "no class overrides this" must be right in both. If a fact about a library's declaration matters to its user, it goes into the header (`GoktContext.boundCasts`, `nullEqualsClasses` are examples), and headers without it must still work.
- A new **public stdlib overload** can break type inference of programs that never call it (P-337: `addAll(Array<E>)` broke `buildList`). Prefer none; build a sample project if you add one.
- A changed `rt` API is seen by projects that pin a released `rt`.

## Differences that are known and accepted

Do not chase these in a probe: `Int` has 64 bits; order of sets and maps; exception text without package or outer class; `linkedMapOf` is no `Map`; `Map<*, *>` smart cast; a data class as the type argument of a generic key; `is List<*>` of an `Any`; `===` of collections; live `asReversed`; `hashCode()` of a range; `StringBuilder` is no `CharSequence`; arrays in an `Any` compare by content. The full list is in `CHANGELOG.md` (Won't fix) and `docs/open-questions.md`.

## Kotlin upgrades (P-514)

- A checker can move out of Kotlin's common set without a compile error (`FirTailrecFunctionChecker` in 2.5). Compare the checker lists at every upgrade; `UserCheckers` runs those we need.
- A pass that matches FIR and IR by source offset must keep a member and its implicit `this` apart: both have the same range (`SmartCastReceivers`).
- Take `.warn` files from the output of the golden runner: a second incremental build prints no warnings.
- The language switches of `Session.kt` are repeated in the Gradle plugin (`ANALYSIS_ARGUMENTS`) and the IntelliJ plugin (`GoktWorkspaceModule.ARGUMENTS`).
- A check of annotations belongs in `ExpressionCheckers.annotationCheckers`: it reaches files, accessors and local declarations, `@Suppress` works, and `toAnnotationClassId(session)` resolves aliases.
- Removing an annotation on its own line moves the `//line` of the class even when the line count stays.
- `compiler/*/build/libs` keeps jars of older versions: copy an install by exact file names, never `frontend-bridge-*.jar` (`NoSuchMethodError`).

## Context parameters and checkers (P-810, P-817)

- Kotlin checkers of the kind `Platform` run before fir2ir on the user's files (P-819). A report that is no rule of the dialect is dropped in `DialectCollector` (`Session.kt`), never from the output: with one error in the collector fir2ir leaves calls of inherited members unlinked.
- A checker that is newly switched on also judges the declarations of our stdlib, such as annotation targets. Compare those with Kotlin's before you trust a new error.
- `gokt test` takes Go flags only after `--`. Without it the command ends with 2 and compiles nothing, which looks like "0 errors".
- Later checkers wait until earlier errors are fixed, so one run can report fewer errors than kotlinc. Test each refused form alone.
- After `ContextParameterLowering` recognise a context by the origin `CONTEXT_PARAMETER`, not by its kind. An extension receiver may stand behind `Regular` parameters.

## Values of defined Go types (P-816)

- The `T?` of a stub value class is a box: the smart cast `n as T` is `*n` and addressable, a temporary of the type `T` is a copy, one of the type `T?` is the same pointer. Use `boxRead` / `asPlace`; `asPlace` changes the tree, so call it on receivers only, never in an analysis.
- An inlined function with several `return`s gives a `var _t` without a useful initialiser. Ask `valuesOf(v)`, not `v.initializer`.
- `DEFAULT_PROPERTY_ACCESSOR` does not mean that Go reads a field: an open class, `lateinit`, an enum and a value class have methods. Use `isFieldPlace`.

## Allocations and parallel lanes (P-807, P-817)

- Go puts a new value on the heap when it is passed to the function itself from inside a loop, also in plain recursion.
- To test an allocation rule, compile the same function in both forms and compare `go.testing.allocsPerRun`. `--prod` changes what escapes: a golden that relies on an interface call needs two implementations.
- A probe project outside of Gradle takes its stubs from `build/gokt-native/gokt`: run `./gradlew nativeGokt` and set `GOKT_NATIVE`, else you test against old stubs.
- Regenerate `.err` and `.warn` files after every change of a message. Goldens of a lane that is older than another merged ticket are made again with `-PupdateGolden`, not edited by hand.

## Reads that move (P-814)

- "May this local change before it is read again?" has one answer for all passes: `Effects.readAfterChange`. Do not write a second walk.
- Build `Effects(fn)` before a pass rewrites the tree, with its own `CalleeAnswers`: a lambda that assigns a local may be detached while its call is rewritten.
- A branch that ends in `return@run` cannot complete, yet the code after the inlined block runs; the same after a `try`. Count the change at the end of the block.
- When one operand of a range moves into a temporary, check the operands to its left too (`n..next()`).

## Channels and hot generic code in `rt` (P-787)

- A call to a generic helper on the cold path makes the hot path keep the type dictionary: pass a value that is not generic (`channelPointer`). `defer f(x)` with an argument adds a wrapper call, a deferred closure does not.
- The cause of a `*ChannelResult` is behind the struct (`closedResult`): never copy one by value.
- Goldens: do not `send` a channel out of a scope that may have failed, use `trySend` (P-823).
- A Go `select` with `ctx.Done()` is random when both cases are ready: try the channel first (P-823). Do not look again after `ctx.Done()` has won, or a cancelled receiver takes a later element.
- "A partner waits" is exact in `rt` tests with `synctest.Wait()`. In goldens start all partners, then one long `delay`, and signal the start of a coroutine that you cancel, or it may never run.
- Goldens with a `.race` file need CGO: with `CGO_ENABLED=0` in the environment they fail with "go: -race requires cgo".

## Main sources, fixtures and tests (P-809)

- Never keep an answer about a function's body on the function across passes: the body changes, and the first one to ask decides for all. Use one `CalleeAnswers` per pass.
- A question about the whole program that decides a *name or form* asks `SourceLayers.upTo(layer)`. A question that proves something *safe* must count the tests.
- The initializer of a property has no `fileOrNull`: pass the file along.
- Fixtures are ordinary `.go` files but not main code: test every rule about test files with `fixtureSources` too.
- Folding a constant hides a wrong reference from `TestBoundary`: run `CliTest` after a change in `ConstReferences`.

## Views, ranges and struct values of `rt` (P-812, P-821, P-822)

- A stdlib property that returns a range must not be `inline`: its receiver becomes a temporary in a block and `RangeShapes` no longer sees a range. Functions that read a range's bounds at the call use `boundsAtCall`, not `simpleRange`.
- `intrinsicArg` converts only what it has a branch for. A parameter of an interface type of `rt` needs one, or Go gets the bare slice or map.
- A new intrinsic on sets also needs an entry in `MapKeys.KNOWN_OPERATIONS` and `HashedCollections`, or sets of data classes and lists are refused.
- A struct value of `rt` without `Equals` falls back to Go's `==` inside `rt.Equals`: identity for class components, silently wrong.
- `SmartCastReads.component` is the number of the component, not of the type argument (they differ for `IndexedValue`).

## Comparison with JVM Kotlin (P-797)

- `declared and not used` appears whenever a local gets the result of an inlined loop and nothing reads it: test a new inlined function with an unread result too.
- A fix of a cause in `tests/compare/causes.txt` removes its lines from `known.txt` (`./gradlew compareJvm -PupdateKnown`). A change of `Rules.kt` or `Generator.kt` changes all programs: write `known.txt` again in the same commit.
- Do not start two Gradle runs of `:tests:runner:test` in one tree: they delete each other's result files.

## Go build cache

- `go run` keeps each linked program in `~/.cache/go-build` (since Go 1.24), and every state of `rt` adds its own entries: 134 GB in two days. `GoTool.run` of the golden runner therefore builds into `<case>/_run` and starts the program (P-834); `go test`, `go build -o` and `gokt run` keep no program. A few unit tests of `goast`, `driver` and `cli` still call `go run`. `heavy.sh` starts `trim-go-cache.sh` once an hour. In scripts use `go build -o` into your scratch folder and start the program, not `go run`.

## `List<Nothing>` and value blocks (P-829, P-832)

- A helper that transforms all statements of a block has done the last one too: once more doubles the work per level, and the compiler does not end. `NestedLambdasCompileTimeTest` finds it.
- The `Int` and `UInt` overloads of `sumOf` must stay without `@OverloadResolutionByLambdaReturnType`: Kotlin then takes them for a literal.
- A `select` whose cases all return has the type `Nothing` too: only `ExprStmt` and `Assign` go into `nothingCalls`.
- For Go the `append` is what uses an unread list: a list to which nothing is ever added needs `_ = u` (`IrToGo.declaredOnly`).
- Convert a `List<Nothing>` argument before the inliners: an inlined parameter is its argument.

## Inlined bodies from another package (P-826, P-827)

- The nodes of an inlined body carry offsets of the file of the function. Report at the start of the outermost `IrInlinedFunctionBlock`.
- A forwarded `vararg` is an `IrVararg` with a spread element; a plain read is refused.
- Uses of a `const val` are gone in the IR: a check of who may see what needs `ConstReferences.readsAcrossFiles`.
- Do not redirect a golden run into the `.err` of the case that it reads: the file is emptied first.

## Constants, temporaries and discarded values (P-830, P-831, P-833)

- "declared and not used: `_t<n>`" was an accidental safety net for wrong captures; since `UnusedLocals` a hidden temporary is silently wrong. After a change to the numbering of temporaries, test literals that read temporaries of the function around them.
- `UnusedLocals.uses` is for the rest of the same scope, `usedIn` for a nested block that may declare the name again.
- A constant for Go is not always one for Kotlin: `maxOf(0, 1)` is a call on the JVM. Ask `GoConstants.isKotlinConstant` where Kotlin's rules for initialisation matter.
- An untyped constant on the left of a shift by a variable takes its type from the conversion around it: `float64(1 << n)` is refused (`ShiftedConstants`).
- The argument variables of an `INLINE_ARGS_CONTAINER` run before the inlined walk and are no part of it.
- Replacing a decided `when` by its branch loses the smart cast that the `when` carried.
- A new kind of expression statement in `IrToGo` needs both `statement0` and `isNoOp`.
- Look at `tests/golden/<name>` before writing a new case: the name may be taken.
- After `LocalObjectLowering` the reads of an object are not in the tree of the function. A pass that replaces, drops or counts reads of a variable of the program must visit `AnonymousObjects.madeIn(code)` too (P-840). A temporary that an object newly captures needs a name and the origin `DEFINED`, else Go says `undefined: _t`.
- Go label names must be unique over a function and its literals (P-841). `go vet` and `go/types` do not see the crash of the Go compiler, only `go build` does; 1.26 and 1.27 crash on different orders.
- Whether a `?:` or an inlined test is decided can depend on constants: probe every form once with `val x = 7` and once with a function parameter (P-842).
- `InlinedConstantConditions.asResult` replaces a `when` by one branch, whose block is spliced away later: the result itself must carry the type of the `when`.
- `TypeMapper.isBoxed` is false for enums and value classes of the program inside a lowering, unless it is wrapped in `withIdentityNames { }`.
- `cannotComplete` must give the same answer before and after `ExpressionToStatementLowering`, else a `struct{}{}` ends up as an operand.
- `MapWrites.hasWrite` takes nearly every call of a program function for a write; use `writesWalked` where a wrong yes would change the Go of programs that write nothing (P-845). It must not descend into the members of objects: a function value inside one counts as a write.
- `CapturedTemporaries.settle` when an object newly captures a temporary (P-845).

## Performance questions and `tailrec` (P-853, P-818)

- SQLite queries that read 5 to 7 columns cost about 20 microseconds more with `modernc.org/sqlite`. Compare the column lists and the page faults per request before you look for a gap in the generated code.
- Code at the entry of a `tailrec` function (nil tests, `rt.Erase`) goes through `TailLoop.entry`, or it runs in every round of the loop.

## A statement call or a library class that gets a new ability (P-836, P-825, P-861)

- `ExpressionToStatementLowering` leaves a function alone when its `hasWork` finds nothing. A call that becomes a statement of the type `Nothing` (a `select` whose cases all return) must count there, or it works only in functions that have other work.
- A library class that gets a `toString` must be in `READ_ONLY` of `Writes` (`TextOrder.kt`) when nothing writes to it, or a template next to one of its calls gets a needless temporary.
- `inLibraryPackage` is false for `kotlinx.*`. A generic class there that runs the `equals`, `hashCode` or `toString` of what it holds must be named in `MemberEffects.of` (`isChannelResult`), or their effects are not seen and an earlier part of a template is read too late. A probe shows it only when a later part needs statements: `"$log ${if (a == b) { val n = log.size; n } else 0}"`.

## Value classes that hold null, enum tables, overloads for `Nothing` (P-864, P-865, P-868, P-860, P-858)

- The nil of a value class over a slice, map or function is a value (`Ids(null)`), the null of an `Ids?` is the nil pointer. A new nil test in `rt` asks `isValueClass(v)`, but never for a pointer: a class and the box of a value class have the same methods.
- An enum table keeps the box of a nullable value class with several properties (ADR-0055); the accessor converts to the `rt.Opt` of the member that it overrides.
- `ClassCodegen.fieldRead` is also reached for a getter without a receiver: do not index `arguments[0]`.
- The Go type of a `lateinit` variable is `rt.Lateinit[T]`, not its `declType`. Code that builds a type for a captured variable must say so.
- An overload whose lambda returns `Nothing` wins before Kotlin looks at the lambda, also with `@OverloadResolutionByLambdaReturnType`, and breaks each ordinary call of that name.
- When you compare what gokt and JVM Kotlin accept, add the opt-ins (`ExperimentalStdlibApi`), else the JVM refuses both and hides a difference.
- After a merge that touches `launcher/`, run `launcherCheck`: the generated `gokt/*.go` can merge without a conflict and still be stale.
- A stdlib operator without an overload for a kind of collection is not refused: the collection becomes the `T` (`sequence - list` removed nothing, P-873). Compare the overloads of a family with Kotlin's when you add one.
- `-PupdateGolden` does not write `.err` files. The XML in `build/test-results` is that of earlier runs until the task ends.
- An overload for `Iterable` + `Sequence` needs its own form for `List` and `SetLike`, or the call is ambiguous with their element form (P-873).
- `x in elements` in an inlined stdlib function fails when the argument has a narrower Go element type. `CollectionOperandLowering.ASKING` names the functions that ask their collection: add a new one there.
- A declared result type turns an overload that silently takes the element into a type error: test such families without the declared type too.

## Companions, `Lazy`, spreads, hash counts (P-869 to P-875)

- When a companion starts is decided once (`CompanionStarts`, `companionRunsAtFirstUse` in `Evaluation.kt`), because a loop over a range is a different IR before and after `ForLoopsLowering`. Extend that rule, never a second copy.
- The lambda of a `by lazy` is no code that runs with the companion, but Go still sees an initialization cycle through it (`readsItself`). Limit such a rule to delegated properties.
- A new function in `rt` that never panics belongs in `HARMLESS_FUNCTIONS` of `IntrinsicCodegen.kt`. Without it a companion that uses it becomes lazy: correct, but its Go names change.
- `GoConstants.Const.value` is a `BigInteger` for integers and `Char`; use `.int`.
- A call of type `Nothing` may have a Go result (an override, `Lazy<Nothing>.Get()`): ask the callee's `returnType`.
- The debugger view of the IntelliJ plugin reads fields of `rt` types by name and type (`Lazy.done`, `Result.err`, `GoktValues.kt`), and it loads four levels. A change of such a struct needs the plugin and `:test` in `intellij-plugin`; the release rehearsal found this one.
- fmt swallows a panic in `String()`: a type whose text may throw goes through `rt.ToString`.
- `in` projections on stdlib receivers matter (`MutableMapLike<in K, in V>`): without them `V` is the map's wider type while the Go pair holds the narrower one.
- In a test of intrinsic templates write a package as its quoted path, not as `rt.`.
- A function with a `unitTarget` in `@GoIntrinsic` (`runBlocking`, `async`) takes a `func()`; `TypeMapper.instantiate` gives `func() struct{}`. Check it before converting a function argument.
- `TypeMapper.isHashed` in a lowering is false for program classes outside `TypeMapper.withIdentityNames { }`.
- `var best: T` without an initialiser in the stdlib needs `@file:Suppress("UNINITIALIZED_VARIABLE")`; `:stdlib:checkStdlib` says so, programs do not.
- A `Nothing?` variable is a Go `any`; after inlining, its read sits under an `IMPLICIT_CAST` to the parameter type (`nullAsAny`).
- `rt.HashMap.buckets == nil` means "no key hashed yet", not "empty". A method that writes calls `hashOnly()` first, a copy keeps nil as nil.
- JVM sequences: `filter` and `sequence { }` compute in `hasNext()`, `map`, `onEach` and `zip` in `next()`. A Go iterator does both at once.
- Before a ticket reverses a documented behaviour, look at who decided it: the won't-fix list of `CHANGELOG.md` and the ticket it names (P-631).
- "Does a superclass start" is `startedSuperclass` (`Evaluation.kt`), also for library headers; `isInertObject`, `companionMayInit` and `TextOrder.starts` have to agree with it, or a start gets lost. A header drops private declarations: what a subclass starts there must be kept (`LibraryHeader.Keep.keepStart`).
- After the inliner the receiver of a stdlib function has the type of the parameter (`Iterable`, `MutableMap<Any?, V>` for an `in K`): follow the temporaries and implicit casts back to the type that was passed (`HashOnceLowering.passed`).
- `rt.HashMap` and `rt.HashSet` are exactly 64 bytes; one more word moves them to the size class of 80.
- `groupBy` and `getOrPut` look the key up before the lambda of the value runs; a helper that takes the finished element turns that around.
- Go's rule for the order of package variables counts names, not what runs (`StartOrder.kt`): what starts a class has to be an edge in `GoReferences` and a start in `StartCode`, also the companion of a superclass (P-880). An enum constructor is no node there: entries are numbers.
- `IntrinsicLowering.Rewriter` makes temporaries only inside a function; an initialiser that needs them gets one (`hosted`), tried on a copy first, so that the others keep their Go.
- The JVM starts the class of `Own(f())` before the arguments, but after them when one holds a loop, a `try`, a jump, a `suspend` call or an inlined lambda (`LateStarts`, from probes of Kotlin 2.5.0): check it again at a Kotlin upgrade, and `notInline` there when a stdlib function gets or loses its `inline`.

## From 0.22.8 (P-885, P-886)

- A loop over an `rt.Iterable` leaves `ForLoopsLowering.lowerFor` early and misses what `rangeLoop` does with element types: `elementOfSource` gives it the element type of the source, also for the walk of `indexedLoop`.
- `TypeMapper.fqName` maps `Random.Default` to `Random`, `IrType.classFqName` does not. A type test for the object goes through `RandomDefaultLowering`, else a seeded `Random` passes it.
- `WiderElementLowering` leaves a function alone that it does not replace when the element is `Nothing`: the walk may have an effect, and `NothingElements` converts the receiver.
- An entry or value of an enum or value class may start its companion (`noticedCompanion`): `EntryStarts` puts the trigger in front of the read, before every pass that moves an expression. A value of type `E` proves that `E` has started. New ways to get an entry from nothing (as `E::values`) need the trigger too.
- A block with the origin `FOR_LOOP_INNER_WHILE` is known by its form: a pass may add statements only inside its last part, else a nested `for (e in E.entries)` ends as "`EnumEntries.iterator()` has no Go mapping".
- The JVM keeps the `when` tables of a class or file in one `WhenMappings` class, which starts all its enums together: give each `when` its own object when you compare start orders.
- `compare-jvm.sh` cannot compile a value class without `@JvmInline`: the JVM compiler needs `-XXLanguage:+FullValueClasses`.
- A golden case must not end in `_test`: its Go file becomes a test file.

## From 0.22.9 (P-887, P-891)

- A companion has no Go type, so no pass may keep one in a temporary. A pass that moves operands uses `moved` or asks `companionOperand` (`LowerUtil.kt`); a plain `kit.temp` of a companion is refused later, far from the cause. fir2ir makes such temporaries too (`CompanionReceivers`).
- A pass that puts a companion's start in front of an expression sets `startedBefore` on the companion read behind it. Otherwise the start appears twice, or temporaries stay.
- Probe a start rule with nested calls (`E.g(E.g(f(), 1))` with an omitted default that runs code): a start inside an argument changes what later passes can merge.
- Check that nothing the last release accepts is refused: generate forms of call times kinds of argument and compile them with both compilers.
- A JVM member call starts the class before the arguments, whatever they hold; only `new` moves the start behind some of them. `@JvmStatic` in an `object` is the exception (P-893).
