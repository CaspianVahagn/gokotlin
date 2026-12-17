# Changelog

Release notes per version (changed / new / fixed, newest first; `scripts/github-release.sh` publishes the section of a tag as its GitHub release body). This file also records every **won't fix** decision, so a consumer does not re-probe them. Rule: a finding (genki `GK-`, open question `Q`) closed as won't fix or by design goes into the list below, with the date, the reason and where it is documented.

## Unreleased

### Changed (breaking first)

- none

### New

- none

### Fixed

- none

## v0.11.0-alpha (2026-12-17)

### Changed (breaking first)

- P-349 (MK-22, ADR-0055 phase 3, Q811: automatic; breaking for Go code that calls or implements such a function): a function, member or interface method whose root declaration (the member an override follows; the function itself otherwise) returns `Pair<A, B>`, `Triple<A, B, C>` or a nullable one has Go results: `fun split(s: String): Pair<String, String>` is `func Split(s string) (string, string)`, `return a to b` is `return a, b`, `val (a, b) = split(s)` is `a, b := Split(s)`, so a destructured result allocates nothing (it was a `&rt.Pair` on the heap). A nullable result is null through its *niche*, the first component whose type is a non-null class, object or interface of the program or a gokotlin library (`Pair<Node, State>?` is `(Node, State)`, null is `nil, 0`; `val (n, s) = p.open(x) ?: continue` is `n, s := p.Open(x); if n == nil { continue }`), else through a trailing `ok bool` (`Pair<String, Int>?` is `(string, int, bool)`). Where the pair itself is used (kept in a variable, passed, compared, printed, `.first`, a reference `::f`) it is made at the call, `rt.MakePair[A, B](f())` (`rt.MakePairOk`, `rt.MakePairNil1` ... for the nullable forms, new in rt); the output of every program is unchanged. Not affected: `inline` functions (P-331), lambdas, local functions, function types, properties, `operator` functions, `fun interface` members, members that implement a Go interface method, the stdlib, and `@Throws` functions (`(*rt.Pair[A, B], error)` until P-363). For Go consumers of `gokt export` the signature changes (`name, area := shapes.Largest(list)`, was `best := shapes.Largest(list); best.First`; `gokt api-dump` once), and a Go type implementing a Kotlin interface with such a method declares the results. Now reported, compiled before: a member that overrides members with different forms (`class Both : A, B<Pair<Int, Int>>` of `A.get(): Pair<Int, Int>` and `B<T>.get(): T`). An override that narrows a component's Go type (`Pair<Paragraph, Int>` overriding `Pair<Node, Int>?`) stays reported, with a message that names the component. Goldens `pair_results`, `pair_results_call_sites` (both with `.escape`), `pair_results_unsupported`; the Go of 14 goldens changed, not their output; rt `TestMakePairResults`; `docs/dialect.md` "Pair, Triple and destructuring", "Export to Go".
- P-354 (breaking for Go code that implements a Kotlin interface): every Kotlin interface has an empty marker method, `IsNamed_()` (`isNamed()` when the interface is not exported), and every Kotlin class, object, enum, value class, companion and `fun interface` func type that implements it has it. A Go type that implements a Kotlin interface (ADR-0030) declares it too, `func (g goNamed) IsNamed_() {}`; without it Go reports the missing method where the value becomes a `Named`. A library's `api.txt` lists the markers (`gokt api-dump` once). See Fixed for why. ADR-0030 amendment P-354.
- P-345 (MK-34): a Kotlin call of a Go method that a Kotlin class implements no longer crosses the Go bridge. The member is the exported **Kotlin twin** `Write_(p []int8) int` next to the Go method `Write` (it was the unexported `write`), a Kotlin interface that extends a Go interface (`interface BufWriter : io.Writer`) declares the twin, and `w.write(p)` through it, a sub-interface, a class, a `T : BufWriter`, `?.` or a reference is `w.Write_(p)` instead of `rt.Must(w.Write(rt.Bytes(p)))` plus the implementer's `rt.TryImpl` closure and `defer` (rt `BenchmarkGoIfaceCall*`, busy machine: about 12 ns to 3 ns per call, 0 allocs either way). An exception of the member reaches the Kotlin caller as itself, a thrown `GoError` too (it was a new, equal `GoError`). A call from another Kotlin package (P-120) calls the twin as well. Go callers and calls through the Go interface itself (`val w: io.Writer`) are unchanged. A user member named like a twin (`fun Write_()`) is renamed `Write_2`. A Go value is no value of a Kotlin interface with a twin (`bytesBuffer is PlainWriter` of `interface PlainWriter : io.Writer` was `true` in Go, now Kotlin's `false`). ADR-0038 amendment P-345, golden `iface_go_writer_direct_call`.
- P-337 (MK-27, MK-28, MK-29, MK-30, MK-31, MK-32, MK-35): readable Go for goktmark's shapes, same behaviour. `a && line[1] == '-'.b` with an `inline val` whose body is one expression stays Go's `&&` / `||` (it was `var _t1 bool; if a { ... } else { _t1 = false }`), also `vs == null || key !in vs`. The default lambda of an inline function's parameter (`configure: S.() -> Unit = {}`) is inlined like a lambda argument, so an empty one is nothing (it was `block := func(this *S) {}; block(s)`). A top-level `val` of the same package with a default getter is read where it is used (`range ONE_SHOT_OPTIONS`, `strconv.Itoa(REQUIRED_JAVA)`), not copied to a `_t1`; a `var` or a custom getter is still copied. `m.getOrPut(k) { v }` as a statement has no `_ = m[k]`. `val l = a ?: B().also { a = it }` is `l := a; if l == nil { l = NewB(); a = l }` (`a` read once; was three temporaries), and any elvis of a nil-able Go value (pointer, slice, map, interface) reuses its temporary (`_t1 := e.Cause(); if _t1 == nil { _t1 = e }`). A `for` / `forEach` over a `vararg` parameter ranges over it (`for _, it := range opts`, was `_t2 := opts`). `list.addAll(array)` of the list's element type, and of a `vararg` of it, is one `*l = append(*l, arr...)` (it was a loop of single `append`s; Kotlin's single `addAll(Array<out E>)` stays the only form, the compiler points such a call at a hidden intrinsic, so `buildList { addAll(outArray) }` infers as in Kotlin (Q852: a public `addAll(Array<E>)` overload broke it before the release); an array of a subtype, a local `Array<out E>` and a set keep the loop). A map literal longer than 80 characters (or with a multi-line entry) is one entry per line with the values in gofmt's column. Goldens `readable_inline_property_and`, `readable_default_inline_lambda`, `readable_top_level_val_args`, `readable_getorput_statement`, `readable_elvis_lazy_init`, `readable_foreach_vararg`, `readable_addall_array`, `addall_array_builder_inference`, `readable_map_literal_lines`.
- P-356, P-357 (performance and hygiene, no change of output): the string template of a nullable `Int`, `Long`, `Short`, `Byte`, unsigned integer, `Boolean` or `String` converts the value in place (`rt.StrInt`, `rt.StrLong`, ..., `rt.StrString`) instead of boxing it into `fmt.Sprint`, so the pointer does not escape (goldens: `rt.Str(` became the helper of the type). `rt.HTTPClient` requests share one `http.Client` per timeout (a changed `Timeout` applies from the next request). A `RunDeferred` list clears the slot of each block it runs, and `group { }` defers the release of its group, so a block that panics before `wait` does not leave the group's context registered with its parent (`Group.Release` cancels and waits for the goroutines). Goldens `str_nullable_no_box` (with `.escape`); `rt` tests `TestStrValueTypesAllocs`, `TestHTTPClientSharesClientPerTimeout`, `TestRunDeferredClearsPoppedSlots`, `TestGroupReleaseAfterPanic`.

### New

- P-135 (Q256, Q259, Q261, Q264, Q267, Q279, Q254): coroutine papercuts. `list.joinAll()` of a `List<Deferred<T>>` compiles (inline Kotlin, no Go conversion error; `joinAll(*array)` stays unsupported); `kotlin.coroutines.cancellation.CancellationException` is a typealias of the `kotlinx.coroutines` class; `currentCoroutineContext()` is plain `ctx`; `Mutex(true)` / `Mutex(locked = true)` start held; `val d = async { delay(5); throw Boom() }` (a `Deferred<Nothing>`, was "unsupported: type kotlinx.coroutines.Deferred") compiles, `Nothing` as a type argument is `struct{}`; a `suspend (Animal) -> Int` used as `suspend (Dog) -> Any` gets the widening adapter that forwards `ctx` (was a Go compile error); an unexported package-level `ctx` or `context` is `ctx_` / `context_` (called inside a suspend function it hit the parameter). Golden `coroutines_papercuts`.
- P-336 (MK-07, MK-20, MK-06, MK-21, Q795, GM-08): naming clashes of common patterns. `fun newNode()` next to the constructor of `Node` (both `NewNode`): the function keeps the name, the constructor is `NewNode_1`. `var index` next to `fun index()` in a private class is the field `index` and the method `Index()`. A method that `go vet` would report (`writeByte(Byte)` was `WriteByte(int8)`, vet: "should have signature WriteByte(byte) error"; also `readByte`, `readRune`, `marshalJSON`, ...) is `WriteByte_Byte`. A local function and a value of one name are `w_1` and `w` (a Go compile error before). `@Suppress` is accepted on a value parameter, a local, a property, a constructor and a field. `gokt test` and `gokt build` give a main file the same Go: a test's `fun bytes` no longer makes main files import `bytes2 "bytes"` (it is `bytes_` in the test file). Golden `naming_clashes`; `TestSourcesIndependenceTest`.
- P-333 (MK-01, MK-02): `ByteArray.unsafeString()` / `unsafeString(from, to)` and `String.unsafeBytes()` convert between bytes and a string without a copy (Go's `unsafe.String` / `unsafe.Slice`; 16 bytes: 21 ns and 1 allocation as a copy, 0.7 ns and none as a view); named unsafe because a write to the array after `unsafeString()` changes the string, and the array of `unsafeBytes()` is read-only memory (ADR-0053 amendment). `ByteBuilder` is a growable byte buffer, the Go `*rt.ByteBuilder` over `append`: `append(Byte | ByteArray | ByteArray, from, to | String)`, `length`, `bytes()` (a view), `toByteArray()`, `clear()` (keeps the capacity). Goldens `bytes_unsafe_string`, `byte_builder`.
- P-347 (MK-04, ADR-0055 phase 1): a `value class` with several properties compiles (it was an error): `value class Segment(val start: Int, val stop: Int, val padding: Int = 0)` is a Go struct value, `type Segment struct { Start, Stop, Padding int }` with value receivers and `NewSegment(...) Segment` (`return Segment{...}`, or the receiver variable with an `init` block); the properties are fields named as in a final class (`s.Start`), `List<Segment>` is `[]Segment` (one array of values), a property, parameter, result or element holds the value, `Segment?` is the box `*Segment`. `a == b` is Go's `==` when every field compares as Kotlin's `equals` (integers, `Char`, `Boolean`, `String`, enums, such value classes), else the generated `Equals` (a `Double`, nullable, class, interface or collection field); as a map key or set element it is a Go key or, otherwise, stored by `hashCode` / `equals`. Kotlin's `FullValueClasses` is on in the compiler (it was in the IDE only); an `abstract` / `sealed value class` and a value class that extends one are reported at the declaration. A value class may declare its own `equals` / `hashCode` (used by `==` and keys) and a companion object. Goldens `value_class_multi_field` (with a `.escape` file), `value_class_multi_field_uses`, `value_class_multi_field_unsupported`; `docs/dialect.md` "Value classes".
- P-348 (ADR-0055 phase 2): `Segment?` of a value class with several properties is `rt.Opt[Segment]`, a value and a flag, where it is the whole type of a local, parameter, result or property: `fun find(...): Segment?` returns `rt.Some(s)` / `rt.None[Segment]()` and a hit allocates nothing (the box `rt.Ptr(s)` of P-347 moved it to the heap: 1 alloc, 32 B); `x == null` is `x.IsNull()`, `x!!` `x.Get()`, a smart cast `x.Value()`, `==` Go's `==` of the Opts (`rt.EqOptEquals` for a value that compares with `Equals`). Inside another type (`List<Segment?>`, `Map<K, Segment?>`, `Pair`, `Array`, a `vararg`, a type argument, a function type) it stays the box `*Segment`, converted with `o.Ptr()` / `rt.OptBox(p)`; into `Any?` `o.Any()`, into an interface `rt.OptValue[I](o)` (new in rt with `rt.EqOptEquals` / `rt.EqOptValEquals`); a reference `::find` is an adapter func. The box stays where Go fixes the form: an override of a `T` member (`Source<Segment?>`), a `fun interface` member, lambdas and local functions, enums, and a property of the class's own type (`val next: Chain?`, also its constructor parameter). One-property value classes keep `*X` (Q812). Changes the Go signatures P-347 gave such functions (unreleased). Goldens `value_class_multi_field_nullable` (with `.escape`), `value_class_multi_field_nullable_members`; `rt` `TestFindOptAllocs` pins 0 allocs/op
- P-344 (MK-33, GM-07): `maxOf(a, b)` / `minOf(a, b)` of `Int`, `Long`, `Short`, `Byte`, `Double` and `Float` are Go's builtin `max(a, b)` / `min(a, b)` (they were an `if` / `else` over two temporaries); the three-argument forms of `Int`, `Long` and `Double` are new (`max(a, b, c)`). Constant arguments keep the Kotlin type (`int64(max(1, 2))` for `maxOf(1L, 2L)`; also `kotlin.math.max`). An explicit `x as T` that an `is` test before it guarantees (`if (x is T) (x as T).m()`, `if (x !is T) return` and then `x as T`, `x is T && (x as T).m()`, `x !is T || ...`, a `when` branch) is the smart cast it is, the narrowed variable or the Go assertion `x.(T)`, instead of `rt.As[T](x, "T")`; `x` is a parameter or a `val`, a cast elsewhere is still checked. Goldens `maxof_builtin`, `smart_cast_type_assertion`. A `MutableList` property stays a `*[]T` field (Q817: about one allocation per goktmark conversion).
- P-352: `Number` compiles (it was "unsupported: type kotlin.Number"): `is Number` / `!is Number` / `is Number?` of an `Any`, `Any?`, interface value or type parameter is `rt.IsNumber(x)` (a type switch case `case int8, int16, int, int64, float32, float64:`), `as Number` / `as? Number` / `as Number?` are `rt.AsNumber` / `rt.AsNumberOrNil` / `rt.AsNumberOrNilCast` (Kotlin's `ClassCastException` / `NullPointerException`), and `Number` as a parameter, result, property, element or `T : Number` bound is Go's `any`. Its members `toInt()`, `toLong()`, `toDouble()`, `toFloat()`, `toShort()`, `toByte()` are `rt.NumberToInt(n)` ..., converting by the dynamic type as that class's member does; `toString()`, templates, `println`, `==` and `hashCode()` are those of the value. A `Char`, an unsigned integer, an enum, a value class and null are no `Number`.
- P-322 (Q787): a value that Go hands out as an interface is tested for and cast to a Go class (it was "unsupported: cast from ...Claims? to ...MapClaims"): `token.claims as MapClaims` is Go's assertion `rt.As[jwt.MapClaims](token.Claims, ...)` (the same map), `if (c is MapClaims) c["sub"]` narrows, `as?` / `as T?` / `is T?` / `when (x) { is PathError -> ...; is MapFS -> ...; is ReadFileFS -> ... }` work for a Go struct (`(e.err as? PathError)?.path`), a defined map, slice or basic type (`fstest.MapFS`, `scanner.ErrorList`, `time.Duration`) and another Go interface (`x is io.Reader`, which the Kotlin frontend's JS rule "Cannot check for external interface" rejected). A failed `as` is the `ClassCastException`, `as` of null the `NullPointerException`. A nullable Go named type (`MapFS?`, `Duration?`) is the box `*T` (it had no Go type); a defined func type (`Hook?`) keeps its nil as null and is no box. A `GoError` itself is never a Go type: `e is PathError` / `e as PathError` of a `GoError` (and `as` a Go struct or named type of any Kotlin exception) is reported with the hint `e.err is PathError`; a generic Go type target is reported.
- P-323 (Q792): an enum entry's arguments may be any expression. `A(listOf("x", "y").joinToString("+"))`, an `if` / `when` / `try`, an elvis or named arguments in another order were `unsupported: Block (origin INLINE_ARGS_CONTAINER)` (with an entry body: "its constructor does not call the constructor of Op"); they are now package variables of the entry, evaluated once, left to right, by one func literal (`var joinedAS = func() string { ... }()`, `var mixedFirstN, mixedFirstText, mixedFirstFlag = func() (int, string, bool) { ... }()`), with or without an entry body, also into a secondary constructor. In such an enum, every entry whose arguments run code or read a `var` holds them in variables too, so the effects come entry by entry; as for P-321 they run while Go initialises the package, before every `init()`

### Fixed

- P-364 (Q863, silently wrong): a bound reference to a member with an `rt.Opt` result (a nullable value class, P-348) evaluated its receiver at every call of the reference: `next()::find` ran `next()` on each call, and `holder.current::find` called the holder's value read at each call after a reassignment. The receiver is evaluated once, when the reference is made, as Kotlin does (golden `opt_bound_reference_receiver`).
- P-362 (Q862): a reified `x is T` that the static types decide (`inline fun <reified T> isA(x: Any) = x is T`; `isA<Real>(Fake())` of two unrelated final classes) left the inlined argument's temporary unused, and `go vet` failed (`declared and not used: _t1`). The argument is evaluated once, as a bare call (`Effect("a")`, `NewFake()`), and a pure one is dropped with the locals it read getting `_ = x`. A type switch subject keeps its declaration. Golden `reified_is_folded`.
- P-361 (Q844, silently wrong): `x is Box<*>`, `x !is Box<*>`, `x as Box<*>`, `x as? Box<*>`, `when (x) { is Box<*> -> }`, `filterIsInstance<Box<*>>()` and a reified `is T` of a generic final, open, abstract or sealed class were Go's structural assertion on the erased interface `BoxAny` (ADR-0021), so every value whose type had its erased members was a `Box<*>`: `class Other<T>(val v: T)` was a `Slot<*>` of `class Slot<T>(val v: T)`, a final `Rack<T>` with `item` and `title()` was a `Shelf<*>`, and for a class without such members (`class Tag<T>`, `open class Node<T>`, a sealed class whose members all take `T`) every value, a `String` or an `Int` too, was one; `as` gave no `ClassCastException`, `as?` no null, a `when` took the first such branch. `BoxAny` now starts with the class's unexported marker `isBox()`, which only instantiations of the class (and subclasses of an open one) have. A member of a generic final class whose Go name would be the marker (`private fun isBox()`) is renamed `isBox_2`. Golden `generic_class_nominal_type_tests`.
- P-360 (Q840, silently wrong): `println(p)` of a nullable Go struct pointer (`val p: PathError? = null`) printed Go's `<nil>`; a null one now prints `null`, a non-null one prints what it printed before (its `Error()` text). The same for a nullable Go interface (`fs.FS?`, `io.Reader?`): null prints `null`, not `<nil>`.
- P-359 (Q848, Q849, Q842): the rest of the enum initialisation. **Silently wrong before (Q848):** a property initialiser of the enum body that runs code or reads a `var` was a table that Go evaluated for all entries at once, after the arguments of every entry and table by table: `A(tick()), B(tick()); val at = calls` gave `at` 2, 2 (Kotlin 1, 2), `val x = tick("x"); val y = tick("y")` ran x, x, y, y. In an enum that also has an argument in a package variable, or a second such initialiser, it is now a package variable of each entry right after the entry's arguments (`var atAAt = Calls`), so the initialisers run per entry, in declaration order; reads of the entry's own properties read their values. An entry made through a secondary constructor whose own arguments and `this(...)` arguments both run code evaluated the `this(...)` ones first when they did not read its parameters (`A(tick("own"))` into `constructor(s: String) : this(tick("sec"), 1)` printed sec before own); the own ones come first now. **Compiler crash / broken Go before (Q849):** a lambda entry argument with a `try` made the compiler overflow its stack, one with an inlined collection call (`{ x -> listOf(1, 2).map { it * x }.sum() }`, also as a body initialiser) was Go with `undefined: it`; both compile (the table holds a copy of the lambda, which now has its function and its locals). **Broken Go before (Q842):** an argument that runs nothing and reads a property of an earlier entry (`B(A.s + "!")`, `B(A.n + 1)`, two entries reading each other's tables) was a Go initialization cycle; the table holds that entry's value now (`"a!"`), and a value that reads its own table through a member function or a getter is a compile error at the value. A property initialiser that needs statements (an `if` as a value, an inlined `map` / `sum`) was Go that did not compile (`undefined: _t1`); it is a compile error now (Q854). In enums of the second kind, an initialiser such as `val shout = s.uppercase()` is a variable per entry too (the Go of goldens `enum_argument_effects_once` and `enum_secondary_computed` changed, not their output). Goldens `enum_init_leftovers`, `enum_init_leftovers_unsupported`.
- P-355 (Q843, silently wrong): an enum entry argument that runs code runs exactly once, entries in declaration order and arguments left to right, in every enum. It was substituted wherever the constructor read its parameter: `enum class Dup(x: String) { A(tick()); val a = x; val b = x }` called `tick()` twice (and once more for an `init { println(x) }`), and `A(tick("a1"), tick("a2")), B(tick("b1"), tick("b2"))` ran a1, b1, a2, b2 (table by table); a `this(tick(s))` of a secondary constructor did the same. Such an argument is now a package variable of the entry (`var dupAX = func() string { return Tick("dup") }()`, P-323's form, which only enums with an argument that needs statements used), declared before the tables, so a property initialiser that reads what the arguments changed (`val at = calls`) sees them. Arguments that run nothing (constants, operators, string templates, collection literals, lambdas, function references, a `val` property, `name` or `ordinal` of an entry) stay in the tables; in the variable form of P-323 the pure arguments of an entry without statements now stay in the tables too (`mixedSecondFlag` instead of `mixedSecondN, mixedSecondText, mixedSecondFlag`). Such an argument that reads a property of an earlier entry reads the entry's value directly where it runs nothing (`B(tick("x") + A.s)` is `Tick("x") + "a"`), so its table does not depend on itself; a read through a function or a property whose value runs code that would be a Go initialization cycle is a compile error at the argument (`Compute the value in a top-level val and pass that, or pass the inputs of s`). Goldens `enum_argument_effects_once`, `enum_argument_cycle_unsupported`.
- P-354 (Q834, silently wrong): `x is I`, `x !is I`, `x as I`, `x as? I` and `when (x) { is I -> }` of a Kotlin interface `I` were Go's structural type assertion, so every value whose type had `I`'s Go methods was an `I`: `(Plain() as Any) is Named` of a class that merely has `fun label()` was `true`, so was `dog is Labelled` of a `Dog : Named` when `Labelled` has the same members, a lambda of `fun interface Check` was a `Probe` with the same method, an `object : BufWriter` was a `Deep` (`interface Deep : BufWriter`, no members of its own), a Go `*strings.Builder` in an `Any` was an `S` (`interface S : fmt.Stringer`) and a `Sized` (`fun len(): Int`), `as` gave no `ClassCastException`, `as?` no null, `filterIsInstance<Named>()` kept them and a `when` took the first branch whose methods matched. The marker method of every interface (see Changed) makes these Kotlin's nominal answers. Golden `iface_nominal_type_tests`.
- P-353 (Q826, silently wrong): a `Long`, `Float`, `Short`, `Byte` or unsigned constant stored where Kotlin's type is `Comparable<*>` (Go's `any`, also `Comparable<*>?`) lost its type: `listOf(4L, 5.5f, 7u, null)` into a `List<Any?>` gave `v[0] is Long` `false` and `7u is Int` `true`; it keeps its type now, as it does for `Any` (`exprAs` tests `isGoAny`). A `Float` constant in a `List<Any>` (golden `numeric_edges`) is a `float32` too.
- P-352 (silently wrong): `a == 3L` of an `Any` that holds the `Int` 3 was `true` (the constant went into `rt.Equals` as an untyped Go `3`, an `int`); a `Long`, `Float`, `Short`, `Byte` or unsigned constant compared with an `Any` (or a `Number`) keeps its type now, so the answer is Kotlin's `false`.
- P-346 (Q809, Q799, silently wrong): a nil slice or map is `null` exactly where the Kotlin type is nullable, also inside collections and for values Go hands to Kotlin. Inside a collection (Q809): `listOf(null, listOf(1)).contains(null)` of a `List<List<Int>?>` was `false`, `indexOf(null)` `-1`, `listOf(null) == listOf(emptyList())` `true` and a null element hashed as an empty list, because rt saw the nil `[]int` element as a value; `==`, `equals`, `hashCode`, `in` / `contains`, `indexOf`, `lastIndexOf` and `contentEquals` of a collection whose elements or map values are nullable collections now pass the nullable depths to rt (`rt.EqualsNulls(xs, ys, 0b10, 0b10)`, `rt.ListContainsNulls`, `rt.HashCodeNulls`; every other comparison is unchanged, and a nil element of a non-null element type from Go stays the empty list), and a `Pair` / `Triple` component of type `List<Int>?` that is null prints and compares as `null` (it printed `([], 1)`). From Go (Q799): a nil that Go passes into a method implementing a Go interface (`io.Writer.write(p)`), a lambda or a function reference was `null` once Kotlin widened its non-null parameter, as were a non-null list, map or array property that `json.Unmarshal` set to nil, a component of a Go tuple (`bufio.scanWords`, `syscall.parseDirent`), a variable of a destructured Go call, the value of an `fResult` twin (`globResult(p).getOrNull()` of no match was `null`), a nil element of a Go `[][]byte` result (`regexp.findSubmatch`) and a `MutableList` local holding a Go slice field (`val env = cmd.env`); each is now the empty value, converted only where it may reach a nullable place (an entry check `if p == nil { p = []int8{} }`, `rt.OrEmpty` at the read) or where the value is built (tuples, `rt.ResultOfSlice`, `rt.Int8sList`), without allocation for a slice. Not covered (documented): `m[k]` of a Go `map[K][]V` with a nil value, other elements of Go collections, generic equality. ADR-0019 amendment P-346; goldens `null_collection_elements`, `go_nil_slice_callbacks`.
- P-347 (silently wrong): `==` of a value class of one `Double` / `Float` property compared with Go's `==` (`Celsius(nan) == Celsius(nan)` was `false`, `Celsius(0.0) == Celsius(-0.0)` `true`); it is Kotlin's `equals` now (the generated `Equals` with `rt.EqDouble`), as for a data class.
- P-343 (Q806, silently wrong): a null nullable collection or array given to `Any` / `Any?` stays null. `val l: List<Int>? = null; val a: Any? = l; println(a == null)` printed `false` (Go put the nil slice into the `any`, which is != nil), so `a ?: d` gave the empty list, `a as List<Int>?` an empty list and `a as List<Int>` no `NullPointerException`; the same for `Map<K, V>?`, `Set<E>?`, `MutableMap<K, V>?`, `MutableSet<E>?`, the nullable primitive arrays and `Array<T>?` as a local, property, argument, result, element, map value, lambda result, vararg, `Pair` component and a widened `List<List<Int>?>` as `List<Any?>`, and for a type parameter instantiated by `List<Int>?` (`x == null`, `x as Any?`, `T?`); a `MutableList<T>?` and a `ByteArray?` were already the nil interface as a single value. A nullable list or array is now `rt.SliceOrNil(xs)`, a map or set `rt.MapOrNil(m)` there (inlined, no allocation beyond Go's own conversion), a widened list `rt.WidenNilList`; `rt.IsNil`, `rt.Erase` and `rt.OptNil` read a nil slice or map as null. A non-null list that is a nil Go slice stays an empty list. Golden `null_collection_into_any`.
- P-344 (MK-33): `maxOf` / `minOf` of `Double` gave the other operand for a NaN (`maxOf(0.0 / 0.0, 1.0)` was `1.0`) and `maxOf(0.0, -0.0)` was `-0.0`; they are Kotlin's now (NaN, `0.0`; `minOf(0.0, -0.0)` is `-0.0`). The generic `maxOf` / `minOf` of a `Comparable` return the first argument on a tie, as Kotlin. Silently wrong before: `xs.maxOf { }` / `minOf { }` / `maxOfOrNull { }` with a `Double` selector skipped a NaN (`listOf(1.0, nan, 3.0).maxOf { it }` was `3.0`, Kotlin: NaN) and the result of `0.0` / `-0.0` depended on their order; they fold with `maxOf` / `minOf` now, as Kotlin.
- P-351 (Q820, silently wrong): an assignment to a `var` `when` subject inside an `is` branch writes the variable. `var v: Any = 1; when (v) { is Int -> v = v + 1; else -> {} }; println(v)` printed `1` (the type switch `switch v := v.(type)` shadowed the variable, so the branch wrote the binding), and so did an assignment in the `else` branch next to a branch that read the narrowed value; an assignment of another type (`is String -> v = v.length`) was a Go compile error. Such a `when` binds a fresh `_t<n>` (`switch _t1 := v.(type)`), and the branch that assigns reads the subject with an assertion per use (`v = v.(int) + 1`), so a later read in it sees the new value. A `val`, a parameter or a `var` that no branch assigns keeps `switch v := v.(type)`. Golden `when_is_var_subject_assign`.

## v0.10.1-alpha (2026-12-16)

### Changed (breaking first)

- P-330 (MK-24): the HTTP client support moved from `rt` to the subpackage `rt/httpc` (`httpc.HTTPClient`, `httpc.HTTPStatusError`); generated Go of `gokotlin.http.client` imports it, every other program no longer links `net/http`/`crypto/tls` (hello world, stripped: 3.8 MB to 1.6 MB). Hand-written Go that used `rt.HTTPClient` must import `rt/httpc`.
- P-331 (MK-23, MK-22): two hidden allocations are gone. `x!!` of a collection or an array (`ByteArray?`, `List<T>?`, `Map<K, V>?`, `Set<E>?`, `MutableList<T>?`) is `rt.NotNilSlice(x)` / `rt.NotNilMap(x)` / `rt.NotNilPtr(x)`, a nil test that Go inlines, instead of `rt.NotNil(x)`, which converted the slice to `any` (one allocation per call; a local map or list moved to the heap); the `NullPointerException` is the same. `val (a, b) = f(x)` of an `inline` function that builds the `Pair` / `Triple` at each of its exits (`return Pair(w, i)`, `return -1 to -1`, an `if` / `when` of such, another such inline call) makes no tuple: the components are declared before the inlined body and each exit assigns them, so the `&rt.Pair{}` that Go moved to the heap from the body's `for { ...; break }` is not made (goktmark's `IntPair` workaround can go back to `Pair`). A tuple that is stored, passed, compared or returned as it is keeps the pair. Golden cases may now pin Go's escape analysis (`<case>.escape`, `go build -gcflags=-m`).

### New

- P-335 (MK-25, MK-15, MK-14, MK-16, MK-10, MK-09): stdlib gaps over arrays and maps. All eight primitive arrays have `any` / `none` / `all` / `count` (with and without predicate), `forEach`, `forEachIndexed`, `indexOfFirst`, `contains` (`x in intArray`) and `lastIndex` (also on `Array<T>`), compiled to plain `for range` loops; `MutableList.addAll(array)` / `MutableSet.addAll(array)`; `k in map`; `Collection<Int/Long/Double>.sum()` and `Set<...>.sum()`; `emptyArray<T>()`; `HashMap(map)` / `LinkedHashMap(map)` (shallow copy, no insertion order, Q197); `StringBuilder.length` (bytes); `a === b` of two arrays is the identity of the backing memory (`rt.SameArray`).

### Fixed

- P-334 (MK-08, MK-19, MK-13): three forms goktmark needed compile. `w.write(p)` on a Kotlin interface that extends `go.io.Writer` (`interface BufWriter : Writer`, also two levels deep) was "unsupported: call of write: no Go method"; it is the Go call `w.Write(p)` with the usual `(n, error)` handling, as through a `val w: Writer`. A cast of an `Any` to a generic collection (`pc.get(key) as ArrayList<Cell>?`, `x as? HashMap<String, Info>`, `x as List<Int>`, `as Set<String>`) is a Go assertion to the instantiation (`rt.As[*[]*Cell]`, `rt.AsOrNil[map[string]*Info]`); a `List` / `Collection` target takes a read-only list and a MutableList alike (`rt.AsList[E]`, `rt.AsListOrNil[E]`, `rt.AsListOrNilCast[E]`). Unlike the JVM, a collection of another Go instantiation (`listOf(1) as List<String>`, also `listOf(1) as MutableList<Int>`) is a `ClassCastException` at the cast. A lambda for a function type with named parameters (`typealias D = (next: X) -> X`, `m[k] = { next -> ... }`) failed with "Type annotation class 'kotlin.ParameterName' of the inferred type is inaccessible": the stdlib has `kotlin.ParameterName` now; the Go func type has no parameter names. Goldens `iface_extends_go_writer`, `cast_generic_collection`, `named_param_function_type`.

## v0.10.0-alpha (2026-12-16)

### Changed (breaking first)

- P-328 (MK-11): in a project of several Kotlin packages a `protected` member is exported, like an `internal` one: `protected open fun label()` is the method `Label()`, `protected var name` the accessors `Name()` / `SetName(v)`, so a subclass in another package can call and override it (it was Go's "cannot refer to unexported method", and an override in another package without a `super` call compiled and silently ran the base's version: unexported Go method names of two packages are different methods). The Go names of such members change in multi-package output; a `protected` constructor stays `newX`. `gokt api-dump` marks them `// protected`. A project of one package is unchanged.
- P-342 (Q796, ADR-0038 amendment P-342): a `GoError` that a Kotlin lambda throws where Go calls it as a function with a single `error` result (P-287: `fs.WalkDir`, `filepath.Walk`, `client.checkRedirect`, `exec.Cmd.cancel`) is now the Go error that it wraps, as it already was for a Kotlin member of a Go interface (P-329) and a `(T, error)` lambda (P-314): `throw skipDir!!` skips the directory (it ended the walk with the error "skip this directory"), `throw errUseLastResponse!!` stops a redirect. A Kotlin caller that gets the error back catches a new `GoError` equal (`==`) to the one thrown, not the same object; any other exception is still the same object. `return skipDir` works as before.

### Fixed

- P-329 (MK-18, ADR-0038 amendment): a Kotlin class that implements a Go interface method with an `error` result could not return a Go sentinel: `throw eof!!` in `override fun read(p: ByteArray): Int` reached Go as the `GoError` around `io.EOF`, so `io.ReadAll`, `io.Copy` and `bufio.Scanner` failed with "EOF" instead of ending the stream. The Go method now runs the member under `rt.TryImpl` (`TryImplErr`, `TryImpl2`, `TryImpl3`), which returns a thrown `GoError` as the Go error that it wraps (as the `(T, error)` lambdas of P-314 do); a `%w`-wrapped error stays itself for `errors.Is`, any other exception is still the error as it is. `rt.Try*` (`@Throws` wrappers, Go consumers) are unchanged. Golden `go_reader_impl_eof`.
- P-325 (MK-17, silently wrong): an empty `vararg` was Go's nil slice, which a nullable array reads as `null`: `c.opts = opts` then `c.opts!!` threw a `NullPointerException` for a call without vararg arguments, and `passOn(xs)` into an `IntArray?` gave `null`. A function whose body may let its vararg reach a nullable place now starts with `if opts == nil { opts = []int{} }` (no allocation); a body that only reads it (`size`, index, `for`, `joinToString`, `map { }`, a spread into another vararg) is unchanged. A leading spread copy is a non-nil slice too (`intArrayOf(*empty)` was `append([]int(nil), empty...)`, nil). Golden `vararg_empty_nullable_array`.
- P-326 (MK-03): compile time grew exponentially with the length of a `||` / `&&` chain (22 operands 9 s, 24: 35 s; goldmark's 29-operand `IsSpaceDiscardingUnicodeRune` and the 173 conditions of `EastAsianWidth` did not finish). It is linear now: a chain of 64 or 200 range checks, a `when` with 200 `in a..b` branches and goldmark's `EastAsianWidth` written as upstream has it compile in about a second. The generated Go is unchanged
- P-327 (MK-26): a value class over an interface (`value class Html(val w: BufWriter)`), a class, `Any` or a nullable type was `type Html BufWriter` with methods, Go that does not compile ("invalid receiver type", Q578). It is a struct of one field now, `type Html struct { w_ BufWriter }`, with the same value receivers, box, `toString`, `hashCode` and `equals`. A receiver lambda over it with inline members (`w.html { tag("p") { +"x" } }`) makes no value at all: the Go is `w.WriteString("<p>")` and so on, on the writer itself. `==` of a value class that Go's `==` does not compare as Kotlin's `equals` (this struct form, and a value class over a list, a map or a set, which was Go that does not compile) calls the generated `Equals` (`rt.EqPtrEquals` / `rt.EqValEquals` for nullable ones). Golden `value_class_over_interface`; the unsupported shapes (generic, secondary constructor) stay diagnostics at the declaration (golden `value_class_unsupported_shapes`).
- P-339 (Q794, silently wrong): a local named like the value an inline function was called on, declared in its lambda, took that value's place: `fun f(w: Out) { w.apply { val w = Out("inner"); write("x") } }` wrote to the local (`inner: x`, Kotlin prints `outer: x`), and with a `String` local it was Go that does not compile. The same for `with`, `also`, `let`, a user's inline function with a receiver lambda, a `var`, a loop variable, a destructured local, a `catch` parameter and a parameter of a nested lambda of that name. The Go now keeps the copy there (`_t1 := w`, then `_t1.Write("x")`); where nothing of that name is declared it reads the value itself as before (`w.Write("x")`). Golden `inline_receiver_shadowed_by_local`
- P-328 (MK-05): a local that shadows a parameter, `fun f(n: Int) { var n = n }` (also in a lambda, an `init` block next to the constructor's parameter, `main(args)`), or a catch parameter in its block was `n := n` in the parameter's Go block ("no new variables on left side of :="; a catch parameter: "redeclared in this block"). The local is the parameter's own variable when the parameter is read nowhere after it and has the same Go type (`var n = n` is no statement, `val n = n * 2` is `n = n * 2`); otherwise it gets its own name (`n_1`). Two `init` blocks with a local of one name no longer clash either.
- P-328 (MK-12): an inline call whose constant argument folded away every use of another argument could leave Go "declared and not used": a local whose only reads were such arguments (`twoUses(h.data, 0)`) gets `_ = h`, and a `noinline` lambda or function reference argument that the body never calls is dropped (it was `unsupported: FunctionExpression`). goktmark's original shape (`indentPosition(bytes("a"), 0, 0)`) is a golden case.
- P-340 (Q793, silently wrong): a Go value that its binding types as a non-null `ByteArray`, `List<T>` or `Map<K, V>` (ADR-0048: a slice or map is never `null` in a result) but that is nil in Go (`bytes.TrimSpace` of only spaces, `slices.Sorted` of nothing, `maps.Clone` of nil, the `[]byte`, `map` or `[]string` field of a zero Go struct) became `null` once Kotlin widened it: `val b: ByteArray? = trimSpace(blank)` gave `b == null` true and `b!!` a `NullPointerException`, also as an argument, a result, an element, a property, through a local, a parameter or a function. Where such a read may reach a nullable place it is now `rt.OrEmpty(x)` / `rt.OrEmptyMap(m)` (the empty value for nil, no allocation for a slice); a Go slice field held as a `MutableList` keeps its address and is `rt.OrEmpty(cmd.Env)` where it is read as a list. The common uses stay the plain Go call (passed to Go, `for`, `size`, an index, `decodeToString()`, printing, `toList()`, a local or a private function that does no more). Such a value that goes back to Go through a nullable place is an empty slice, not nil (`marshal` gives `[]`). Not covered yet: nils that Go passes into callbacks, nested in Go collections, in a `Pair` or a `Result` (Q799). ADR-0019 amendment P-340; golden `go_nil_slice_into_nullable`
- P-341 (Q798, ADR-0054, silently wrong): a Go read that hands over its last data together with `io.EOF` lost that data in Kotlin: `rt.Must` threw the EOF, so a read loop over `gzip.NewReader(...)` (whose first `Read` of a small member is `(11, io.EOF)`) or `iotest.DataErrReader(...)` read nothing, `bufio.Reader.readString('\n')` dropped a last line without a newline, and `readAt` at the end of a file lost the bytes that were there. The calls of `Read`, `ReadAt`, `ReadString`, `ReadBytes` and `ReadSlice` (any receiver: a Go interface, a struct, a promoted method) now return the data and leave the `io.EOF` to the next call, which returns nothing else and throws it (`rt.Must(rt.EOFLater(r.Read(buf)))`), in every form: the throwing call, the `fResult` twin, a `try` compiled as an error check, a call whose value is not read. Observable: such a loop now sees the last chunk or line before the `GoError` of `io.EOF`. Unchanged: an error other than `io.EOF` (thrown even with data, Q800), `Write`, `peek`, package functions (`io.readFull`, `crypto/rand.read`) and every other `(T, error)` function.

## v0.9.0-alpha (2026-12-15)

### Changed (breaking first)

- P-314 (RW-02, ADR-0038 amendment): a Kotlin lambda for a named Go func type with the results `(T, error)`, golang-jwt's `Keyfunc`: `parseWithClaims(token, claims, { t -> secret })` is Go's `func(t *jwt.Token) (any, error)` literal. Such a type is now the alias `(Token) -> Any?` (it was a class that Kotlin could call but not build); the lambda returns the value, and an exception that it throws is the error Go gets (a thrown `GoError` is its Go error, `rt.CaughtValue`). A Go value of the type still passes through, and Kotlin calls one as a function that throws. Source change for code that called such a class: its parameters of Go pointers are non-null now (`(Token) -> Any?`, was `invoke(p0: Token?)`)
- P-320 (RW-15, ADR-0048 amendment P-320): the built-in `bind.nonNull` symbols are trusted, no longer checked: `context.Background()`, `os.Stdout`, `r.Context()`, `io.Discard`, `slog.New(...)`, `db.BeginTx(...)` and the others are the plain Go call or read (`ctx, cancel := context.WithCancel(bg)` without `rt.NonNilResults`). A Go program that sets `os.Stdout = nil` itself now fails at the first use of the value instead of at the read. The field `http.Request.URL`, the interface method `net.Listener.Addr` and a project's own `bind.nonNull` symbols keep the check. Readable Go: `*&os.Args` is `os.Args`; a KDoc doc comment has no empty `//` line before the declaration any more (the `//line` directive stands above the comment); `*ids.toTypedArray()` into a Go `...any` is one copy, `rt.WidenList[any](ids)...`. Docs: an `inline fun` with a `try` is copied into every call site, prefer a plain `fun` for a large guarded body (RW-13)

### New

- P-312 (ADR-0053): `ByteArray.view(from, to)` / `view(from)`, a byte range over the same memory (Go `b[from:to:to]`, no copy) for Go calls (`r.read(buf.view(n))`, `bytes.equal(key, buf.view(a, b))`), and Kotlin's `ByteArray.decodeToString(startIndex, endIndex)` / `decodeToString(startIndex)` (Go `string(b[from:to])`, so `m[b.decodeToString(a, c)]` reads the map without an allocation). Found by the gokt-1brc port, where it makes r3..r6 about 4x faster (now at the speed of the Go original)
- P-318 (RW-05, RW-06, RW-08, RW-12): `"$sb"` / `sb.toString()` of a `StringBuilder` and `e.toString()` of an exception (`IllegalStateException: boom`); `MutableSet.addAll` / `removeAll` / `retainAll` (return `Unit`, Q780); `50 * Millisecond` with a member import names the missing `import go.time.times` (Q781); `GoError.message` is a non-null `String` (`err.Error()`).
- P-317 (RW-04, RW-07): the arguments of a superclass call may be any expression, `class ApiException(val status: Int, val errors: List<String>) : Exception(errors.joinToString("; "))` (was `unsupported: DelegatingConstructorCall`), also for the `cause`, a superclass of the program and `this(...)`; evaluated before the superclass's constructor, as on the JVM. A class declared in a function that captures nothing (a test table's `data class Case(...)`) is lifted to its file as an unexported Go type (`tableCase`); a local class that captures something is still an error, now saying what it captures and to move it to the top level or pass the values as constructor parameters
- P-319 (RW-09, RW-11, RW-14): `Handler.wrap { w, r, next -> }` puts a middleware around a plain `Handler` (a mux), like `Server.use` for a server; a warning on a non-null class-typed `var` of a class tagged for `json` (JSON `null` makes the Go pointer nil, use `T?`); docs: `r.json(target)` vs `json.NewDecoder(r.Body).Decode` (empty body, trailing text) and naming request bodies `private` when `encoding/json` error text reaches clients
- P-315 (RW-03, RW-16, ADR-0048 amendment P-315): a Kotlin class that implements a Go interface may return `null` where the stub's result is non-null and checked: `override fun getExpirationTime(): NumericDate? = null` (golang-jwt `Claims`) compiles, Go gets `(nil, nil)`; a call through the interface keeps the non-null result and its check. `bind.nonNull` takes methods of Go interfaces (the members that implement them are listed too), and `io.Discard` and `net.Listener.Addr` are on the built-in list: `log.new(discard, "", 0)` and `listener.addr().toString()` need no `!!`. IntelliJ still marks such a nullable override red (Q784)
- P-316 (RW-01): a defined Go map type with methods, golang-jwt's `MapClaims` (`type MapClaims map[string]any`), is read, written and walked like a map, in place on the Go map: `c["user_id"] = 1L` is `c["user_id"] = int64(1)`, `c[k]` (`V?`), `k in c`, `remove`, `clear`, `size`, `isEmpty()`, `keys`, `values`, `for ((k, v) in c)` (Go's `range`); a defined slice type by index (`s[i]`, `s[i] = v`, `size`, `for (e in s)`). A member whose name a Go method of the type has is left out (`http.Header.get` stays Go's `Get`)

### Fixed

- P-321 (silently wrong): an enum entry made through a secondary constructor whose `this(...)` argument needs statements (`constructor(parts: List<String>) : this(parts.joinToString("+"))`) skipped the primary constructor's `init` blocks (and a property it set was reported as not set). The arguments are now package variables of the entry, evaluated once (`var tagALabel = func() string { ... }()`)

## v0.8.2-alpha (2026-12-14)

### Fixed

- P-309 (silently wrong): `ptr` of a parameter or receiver of an inline function took the address of the inliner's copy of the argument (with a user-written `inline val <T> T.ref: Ptr<T> get() = ptr(this)`, `sscan("42", xs[1].ref)` was `_t1 := xs[1]; fmt.Sscan("42", &_t1)`, `xs[1]` stayed unchanged). It is now the address of the caller's variable, field or element (`&xs[1]`, `&s.Hits`, `&n`); an argument without a stable address (`f()`, a constant, a map element, `xs[i++]`, a `var` index that the call writes) or a `var`, field or element argument of an inline function that also reads that parameter as a value is an error at the call. `ptr` of a parameter of a function that is not inline whose pointer leaves the function (returned, stored) is a warning: it points to the function's own copy

## v0.8.1-alpha (2026-12-14)

### Changed (breaking first)

- P-308 (behaviour, GK-116): `queryAll`, `queryFirst`, `forEachRow` and `forEachLine` check `rows.Err()` / `scanner.Err()` with `rt.Check`: a Kotlin exception that a Kotlin-written driver returns through Go is thrown as itself, no longer wrapped in a new `GoError` (as `rows.Scan` already did). Plain Go errors are unchanged. Readable Go of the inlined DSLs: `inheritEnv("K=V")` is `c.Env = append(os.Environ(), "K=V")`, the spread of a fresh `toTypedArray()` / `copyOf()` into an inline `vararg` is copied once, and an inline parameter bound to a constant or a temporary needs no local

### New

- P-305 (GK-113): `Map.map`, `mapNotNull`, `flatMap`, `filterNot`, `filterValues`, `any`, `all`, `none`, `count` with `Map.Entry` lambdas (`m.map { (k, v) -> }`), one `for k, v := range m` loop each
- P-307: `gokt test` also compiles the `src/testFixtures/kotlin` of the `path:` dependencies (GK-115, ADR-0052 amendment); the Gradle plugin and the IDE take them as source roots

### Fixed

- P-304 (regression of P-287, GK-112): Go's functional options compile again: `new(withHostFromEnv(), withAPIVersionNegotiation())` of moby's `client` failed with `a function value of this type has no conversion to Go yet` (also through a `val` and as a spread). A named Go func type whose signature names an unexported type (`type Opt func(*clientConfig) error`) is a class again, its values pass through as they are. For a func type with an `error` that stays an alias (`type Option func(*Config) error`, `http.Client.CheckRedirect`), a value that Go made (a Go call, a Go field, a `val` holding one that only goes back to Go) is passed to Go unchanged instead of read and wrapped again; a lambda as a `vararg` element of such a type compiles (ADR-0038 amendment)
- P-306: `gokt` names `GONOSUMDB=github.com/CaspianVahagn/gokotlin GOPROXY=direct` when `go install` of gokt-bind fails because the Go checksum database does not know a fresh release yet (GK-114); the release flow warms proxy.golang.org / sum.golang.org (`scripts/goproxy-prewarm.sh`)
- IntelliJ plugin: supports IntelliJ IDEA 2026.3 (`untilBuild` 263.*). The 2026.3 update disabled the 0.6/0.7/0.8 plugin, the gokotlin modules got the JDK as module SDK, and a `for` over a `List` showed false red (`compareTo` / members unresolved on the loop variable)

## v0.8.0-alpha (2026-12-13)

### Changed (breaking first)

- P-291: readable Go for the DSLs: `defer body.Close()` / `defer rows.Close()` / `defer os.RemoveAll(dir)` instead of recover closures, `_ = f()` for a dropped error, `string(rt.Must(json.Marshal(x)))`, vararg calls without a slice temporary (`db.Query(q, id)`), Go constants inline, raw Go strings for JSON/SQL text. A panic inside a Go `Close()` that a `try { } catch (_: Throwable) {}` used to swallow now propagates, as in Go (documented in dialect.md)
- P-287 (behaviour): an exception thrown in a Kotlin lambda that Go calls as a `func(...) error` (`CheckRedirect`, form validators, `flag.Func`, `Cmd.Cancel`) is the returned `error`, no longer a panic through Go; where Go wraps that error (`*url.Error`) the caller catches a `GoError`. A named Go func type with an `error` (`fs.WalkDirFunc`, `filepath.WalkFunc`) is a typealias of the Kotlin function type, so a trailing lambda works (`fs.walkDir(fsys, ".") { path, d, err -> null }`)
- P-278: the results of `slog.New`, `slog.NewJSONHandler`, `slog.NewTextHandler`, `DB.BeginTx`, `Conn.BeginTx` and the `QueryRow*` forms are non-null in the bindings; a `!!` on them is no longer needed

### New

- P-296: `src/testFixtures/kotlin`: helpers (constants, fakes, builders) shared by the tests of every package; compiled into the same Go package as ordinary files by test builds only, never by `gokt build` (GK-029, ADR-0052). The "declared in the tests of q" error names it
- P-295, P-303: a Go package as a qualifier: `import go.crypto.sha256` then `sha256.new()`, `sha256.Size`, `import go.encoding.json as js` (GK-028, ADR-0051). The qualifier is generated only for packages a source imports that way, so other projects pay nothing (stub size and build time unchanged); types still need a member import (`import go.encoding.json.Decoder`)
- P-293: a warning at a Kotlin `Pair` where a `log/slog` key-value function expects a key (`log.info("m", "k" to v)`, which slog logs as `!BADKEY` and `go vet` rejects); other Go `...any` (`fmt.Println`) are not checked
- P-292: `gokotlin.http` client: `client { baseUrl = ..; timeout = .. }`, `get` / `post` / `postJson` returning text or decoding into a target, ctx forms, `GoError.httpStatus` / `httpBody` for a non-2xx answer (ADR-0038 amendment)
- P-301: `String.trimIndent()`, `trimMargin(prefix)`, `replaceIndent`, `prependIndent`; a raw string literal receiver is trimmed at compile time (a plain Go string constant)
- P-300: a plain `gokt build` of a library (no `fun main` in its non-test sources) warns at exported overloads that get mangled Go names (`Create_String_String_String`), with the `@GoName` fix that `--export-check` already names as an error (GK-110)
- P-276: `gokotlin.json`: `toJson`, `toJsonIndented`, `decodeJson`, `isValidJson`, `forEachJson`, `jsonDecoder` / `jsonEncoder`, `GoError.jsonSyntaxOffset`
- P-277: `gokotlin.httptest`: `serve`, `serveJson`, `bodyText`, `withTestServer` for testing handlers in-process
- P-279, P-280: `gokotlin.sql`: `queryAll`, `queryFirst`, `queryFirstOrNull`, `forEachRow`, `GoError.isNoRows`, and `transaction { }` (commit on normal exit, rollback on an exception or a non-local `return`), with ctx and `TxOptions` forms on `DB`, `Tx` and `Conn`
- P-290: `text.decodeJson<T>()` for collections and scalars, `db.queryValue<T>(sql, args...)` / `queryValueOrNull<T>` on `DB`, `Tx` and `Conn` (built on `zeroValue<T>()`)
- P-281: `gokotlin.fs`: `readText`, `readTextOrNull`, `writeText`, `appendText`, `forEachLine`, `exists`, `mkdirAll`, `copyFile`, `copyTree`, `writeAtomic`, `withTempDir`
- P-288: `gokotlin.fs` `walk(root) { path, entry -> null }`, `walkFiles(root)` and the `fs.FS` forms; the visitor returns `null`, `skipDir` or `skipAll`, Go's walk errors are thrown before the visitor sees an entry
- P-286: `gokotlin.exec` `cmd.forEachOutputLine { line -> }` (stdout streamed line by line, the process is killed and waited for when the block throws) and `cmd.terminateGracefully(grace)` (SIGTERM on context cancel, kill after the grace period)
- P-282: `gokotlin.exec`: `command(name, args) { }`, `outputText`, `combinedText`, `stdinText`, `inheritEnv`, `inheritIO`, `runExitCode()`, `GoError.exitCode` / `stderrText`
- P-283: `gokotlin.slog`: `jsonLogger`, `textLogger`, `attr(key, value)`, `Logger.ifEnabled(level) { }`
- P-285: `gokotlin.testing`: `t.subtest(name) { st -> }` (`rt.Subtest`: a failing or panicking subtest fails only itself, `--- FAIL: TestX/name`); `gokotlin.httptest`: `t.testServer(handler)` (closed by `t.Cleanup`)
- P-284: a `@Test` function may take the Go test's `t: go.testing.T` (`t.tempDir()`, `t.cleanup { }`, `t.helper()`); ADR-0031 amendment
- P-289: `zeroValue<T>()` in an inline function with a reified `T` is Go's `var v T`, for Go to fill through `ptr(v)` (ADR-0050)

### Fixed

- P-298: `//line` paths are relative to the Go file's directory (`../../../src/main/kotlin/Main.kt`), so stack traces, panics and `go vet` name the real `.kt` file instead of one below `gen/cmd/<program>/` (GK-107, ADR-0011 amendment); `gokt debug` keeps absolute paths
- P-297: `cipher.AEAD.Seal` / `Open` take `null` for `additionalData` (Go's common `Seal(nil, nonce, pt, nil)`); interface methods keep non-null `[]byte` parameters except a curated list, so Kotlin implementations of `io.Writer` still compile (GK-075, ADR-0009 amendment)
- P-302: `::class.simpleName` (promised by D19) did not resolve; it is a compile-time `String` constant for a class literal, a reified `T` and a variable of a final static type, a diagnostic for an open/sealed/interface receiver
- P-299: the stack trace of a Go runtime panic (index out of range, division by zero, nil dereference) caught by `try` starts at the line that panicked and names each Kotlin function once, as on the JVM; a Kotlin `throw` is unchanged (GK-108)
- P-294: a local of type `Unit` compiled to `unsupported: type kotlin.Unit`; it is now no Go variable (its initializer runs as a statement). This made an inline helper that keeps its block value (`db.transaction { if (c) return "x" }`) fail with a `Unit` block; `val x = println()` works, `println(Unit)` prints `kotlin.Unit`, an expression-body `Unit` call of a try/finally helper gets the P-248 tail `defer`

## v0.7.1-alpha (2026-12-13)

### Changed (breaking first)

- P-270 (behaviour): a Go struct whose methods take the value (`slog.Attr`, `Tick`) is the struct value wherever it becomes a Go `any`, also after it was stored as `Any` or in a `List<Any>`, where it stayed the pointer before: `slog.Info("m", attr)` logged `!BADKEY`, and a Go type switch `case Tick:` did not match. What goes into the `any` is a copy, as in Go; `rt.Equals` compares such values by their contents
- P-248: `use { }` and `withLock`-like blocks that end a function, and a `try` nested at the end of a tail `try`, are `defer`s in the function (fewer closures called at once in the generated Go)
- P-272: a `try` around several Go calls with an `error` is one `if err != nil` check per call (a short catch is repeated); a `finally` that calls a method without arguments on a `val` or a parameter is `defer g.Leave()` (generated Go)

### New

- P-257: `String.startsWith(prefix, startIndex)`, `StringBuilder.isNotEmpty()`, `clear()`, `setLength(0)` (Q615, Q620)
- P-258: `String.toULongOrNull()`, `arrayListOf`, `sortedWith` on a `Set` or `Iterable`, `List.single()` (Q630)
- P-263: `Array` (a `vararg` parameter) has `map`, `filter`, `forEach`, `any` and the other collection operations (GK-103)

### Fixed

- P-272: a `finally` that calls a method on a `var` whose name starts with `_t` (`var _tag = ...; try { _tag = ... } finally { _tag.leave() }`) calls it on the new value, as Kotlin does (it called it on the value before the `try`)
- P-275 (Q674): a `List` / `Map` element read before a call that changes it is read first, as in Kotlin (`listOf(ml[0], setMl())` gave `[9, 0]`); a constructor call, an object's first use, a lazy companion property, a class's own `equals` and `toString` count as calls, so `counter + Bump(2).n` with an `init` that changes `counter` reads `counter` first (wrong since S1-07 for a bare constructor operand, and for `.n` since P-274 in this release cycle)
- P-274 (Q672): the elements of a `vararg` / collection literal and `mapOf` entries are evaluated left to right as in Kotlin when an element reads a `var` (closure, top-level, array element, field) that a later element's call changes (`listOf(n, inc())` gave `[1, 1]`); the same for a `var` field in plain call arguments
- P-262 (GK-101): an `a to b` entry of `mapOf` / `mutableMapOf` before an entry that calls an inline function with a local compiles (it was reported as a `Pair` value)
- P-271 (spec 08 X1): an inline function with a `vararg` parameter can be called (it failed with `unsupported: vararg outside of a call`); a spread argument is a copy, as in Kotlin
- P-261 (GK-104): a `when` that is exhaustive only because an earlier `return` ruled a case out compiles (it failed with `unsupported intrinsic noWhenBranchMatchedException`); its `else` throws `NoWhenBranchMatchedException`; a `when` over a `Boolean` with `true` and `false` branches needs no `else`
- P-273: an inline function with an early `return` that ends in `if (c) return a else return b` no longer compiles to a Go loop that never ends
- P-264: `gokt build` of a project without dependencies writes the `rt` module hash to `go.sum`, so plain `go build` works (GK-099)
- P-266: `gokt doctor` and `bind.nonNull` no longer warn about healthy projects (GK-097, GK-098)
- P-265: `-PideProbe` ends after the analysis (Kotlin's metadata compiler), so a clean project is `BUILD SUCCESSFUL` (GK-100)

## v0.7.0-alpha (2026-12-12)

### Changed (breaking first)

- P-252a, P-252c, P-252d: the JVM no longer resolves projects; `gokt-jvm` build, run, test, init, add, move-root and clean go through the native `gokt` (the Gradle plugin installs it with task `goktNative`)
- P-260: the JVM binder and stub generator are removed; a compile request without stubs is refused with one line naming both versions
- P-250: JVM runtime tuning (AOT cache, heap and GC per process, Gradle daemon settings)
- P-251: a build with nothing to do no longer starts the JVM
- P-253: binding and stub generation run in the native `gokt`; stubs are written once per cache key
- P-252b: `export`, `api-dump`, `api-check` and `debug` run in the native `gokt`
- P-242: an `if` or `when` used as a value is built where the value is used (generated Go)
- P-243: fewer temporaries around nullable values (generated Go)
- P-244: `m[k] ?: d`, `m[k] != null` and `m[k]?.let { }` use Go's `v, ok := m[k]` instead of a heap-allocated lookup
- P-245: a Kotlin name is renamed only on a real Go clash
- P-246: `try` / `catch` become Go `if err != nil` checks; `try` / `finally` and `use` become `defer`
- P-247: KDoc becomes Go doc comments; constants keep the form the author wrote (`1 << 10`, `0o700`)
- DOC-05: docs-site examples show the Kotlin source and the Go output as tabs

### New

- P-254: `gokt serve`: one warm compiler per user and toolchain, shared by the CLI, Gradle and the IDE; the per-Gradle-daemon workers are gone

### Fixed

- P-256: generated Go that does not compile or fails `go vet` (Q605, Q609, Q613); `println` of a list of enums (Q608)
- P-259: a non-null value assigned to a top-level `var x: String?` and the elements of a `List<MutableList<T>>` (generated Go that does not compile); safe calls on `MutableList?`
- P-249: the warm compiler's heap no longer grows across builds (Q612)

## v0.6.2-alpha (2026-12-12)

### Changed (breaking first)

- P-236: the binder's built-in never-nil list for well-known stdlib symbols; `[]byte` parameters accept null (GK-058, GK-063, GK-075)
- P-241: docs: goroutine exceptions, all `select` cases, `doctor` vs `setup`, caches under `HOME`, documented limitations (GK-054, GK-066, GK-068, GK-070, GK-071, GK-081, GK-082, GK-094)

### New

- P-231: `String.toLongOrNull()`, `List.subList` / `takeLast` / `dropLast`, `ByteArray + ByteArray` (GK-056, GK-057, GK-076, GK-086)
- P-237: `gokotlin.http` request helpers `r.json<T>(maxBytes)` and `r.query(name)` (GK-063)

### Fixed

- P-238: a consumer's first build completes `go.mod` / `go.sum` for the libraries' Go modules before binding (GK-059, GK-080)
- P-232: an elvis in an `else if` condition loses its temporary (Go does not compile); an `if` expression as a `select` case argument is rejected (GK-090, GK-088)
- P-233: invoking a function value with a `(Long?) -> R` parameter converts the argument (GK-074)
- P-234: `return` inside `while (true)` inside `try` / `finally` no longer gives Go "missing return" (GK-079)
- P-235: a `ByteArray` given to Go as `any` is `[]byte`, so `database/sql`, `encoding/json` and `fmt` see the right type (GK-073)
- P-228: a `T` holding a non-scalar value class no longer keeps the box in an interface
- P-239: `gokt test -- ./pkg/` narrows the packages; a hint when a parent `go.work` does not list the project (GK-084, GK-093)
- P-240: diagnostic papercuts: embedded-field hint, same-named private classes, local-class cascade, `toString()` of a Go `Stringer`, `onTimeout`, the `_2` hint (GK-060, GK-061, GK-062, GK-069, GK-071, GK-091)

## v0.6.1-alpha (2026-12-11)

### Changed (breaking first)

- P-229: about 7 s less of every cold build (sequential `go list` name-resolution probes)

### New

- none

### Fixed

- P-217: a top-level `var` of an `Iterable` type is declared at its declared type, not the type of its first value
- P-220: IDE probe no longer reports `Modifier 'external' is not applicable to 'class'` in the `gokotlin.concurrent` stub
- P-221: a box given to a `vararg` `Any?` element or a Go `...any` no longer keeps the box
- P-222: a type-parameter value given to an interface type no longer keeps a typed nil; a `List<T : Any>` widened to `List<Any>` no longer keeps a box
- P-223: no "Project JDK is not defined / Setup SDK" banner on gokotlin files (IDE)
- P-224: a spread of an array whose Go element type differs from the vararg element type is Go that compiles
- P-225: a nullable class reference given to `add` / `set` of a collection of an interface no longer keeps the typed nil
- P-226: a nullable value class given to an interface no longer keeps the box
- P-227: a local `Any` / `Comparable<*>` is declared at its declared type, not the Go type of its initializer
- P-230: a default argument that names a private declaration of another package is Go that compiles

## v0.6.0-alpha (2026-12-11)

### Changed (breaking first)

- P-188: machine-wide memory budget for warm compiler workers (`goktSync` / `goktBuild`)
- P-181: readable Go file modes: an octal form for `FileMode` (GK-045)
- P-183: the Go bindings of a library are shared by the projects of a workspace (the library's Kotlin is still compiled per program, GK-042 open, P-198)
- P-197: `toList()` / `toMutableList()` of a list is one `append([]T{}, xs...)`, not a copy loop (never nil, Q549)
- P-193, P-199, P-200, P-205, P-206: diagnostics, binding discovery and project-layout checks read the parsed tree, not regexes over source lines (internal; no change expected for a correct program)
- P-185: golden test of the suspend export is no longer timing-dependent (tests only)

### New

- P-172: native `gokt` at the root of a workspace: tasks, palette, sync and doctor without a `go.mod`
- P-174: `gokt add --move-root` turns a single project into a workspace

### Fixed

- P-178: `gokt build` in a directory with `gokt.yaml` but no `go.mod` no longer builds the parent project (GK-040)
- P-173: `gokt bind` / `goktStubs` also bind the `go.*` imports of the tests
- P-179: a program with `dependencies:` gets a complete `go.mod` / `go.sum` (GK-041)
- P-180: `import gokotlin.concurrent.Chan` names where `Chan` lives (GK-044)
- P-182: rune constants above the Unicode range are bound (GK-046)
- P-184: reified casts of a primitive, `String` or `null` operand after inlining (Q517)
- P-186: `go.work` written by `gokt init --workspace` / `gokt add` has a `go` line not older than its modules (GK-049)
- P-187: an unresolved extension in a destructuring declaration gives one error with an import hint, not a cascade (GK-030)
- P-189: IDE: a `path:` library inside the same Gradle build is a module dependency, not a second source root
- P-190: `Pair(null, "text")` returned as `Pair<T?, String?>` no longer panics at run time
- P-191: a counting `for` loop whose body ends in `return` is supported
- P-192: tuple widening of a nested tuple, a function component or a box to `Any?`
- P-194: widening of a `Map` component of a tuple and of lists of boxes, tuples or functions inside a function type
- P-195: `==` of a `Pair` and its widened copy is `true`, not `false`
- P-196: `Map<K, V?>[key]` on a map read from a tuple no longer emits `**V` (vet error)
- P-201: function-type adapters of a `MutableList` / `Iterable` / `Set` result, and `Set` covariance (Go that compiles)
- P-202: `mapOf("a" to 1.5)` declared as `Map<String, Double?>` is made at the declared type
- P-203: a box given as `Comparable<*>?` no longer keeps the box, so `is Double` is `true`
- P-204: a copy of a nil Go slice gives `null`, not an empty list
- P-207: `is` / `as` / `as?` on a `Comparable<*>` operand is no longer reported
- P-208: a class implementing `Iterable<Sq>`, given as `Iterable<Shape>`, is Go that compiles
- P-209: an interface extending `Iterable<Sq>` of the user's code is a Go `rt.Iterable`
- P-210: `Iterable<Sq>` given as `Iterable<Shape>` is a view, not a copy
- P-211: template of `Comparable<*>`, `var` declared as `rt.SliceIterable`, and a type switch on a smart-cast final class
- P-212: the smart cast of a nullable interface value to a nullable final class no longer panics on null
- P-213: a class implementing `Iterator<Sq>` given as `Iterator<Shape>` is Go that compiles
- P-214: printing a null `Iterable?`, `"$shapes"` of an `Iterable`, and `Iterable<T>.sumOf`
- P-215: a `MutableList` given as an `Iterable` sees a later `add`
- P-216: a `when` branch `is Sq?` of a type switch matches null
- P-218: a type test of a type-parameter operand sees a typed nil pointer and a box as their Go types
- P-219: a value of a type parameter given to `Any` / `Any?` no longer keeps a typed nil pointer or a box

## Won't fix

### Genki findings

| Finding | What | Decided | Why / workaround | Documented |
|---|---|---|---|---|
| GK-068 | `is List<*>` (and other collection types) on an `Any?` operand is refused (`unsupported: instanceof from kotlin.Any? to kotlin.collections.List`, S3-08) | 2026-12-11 (P-240 / P-241) | stays unsupported; test against the concrete message / class types instead | `docs/dialect.md` (Casts), docs site `reference/not-supported.md`, `decisions/casts.md` |
| GK-054 (rest) | the copy of a local that is never used again is not skipped | 2026-12-11 (P-241) | needs an escape analysis for one copy; not worth it | P-241 notes |
| GK-082 | a smart cast together with Kotlin's `Condition is always 'false'` warning | 2026-12-11 (P-241) | both come from Kotlin's own FIR analysis, gokotlin does not change it (upstream) | P-241 notes |
| GK-094 | a changed `HOME` makes gokt download its JDK and jars again | 2026-12-11 (P-241) | by design: the caches live under `HOME` (`GOKT_HOME` moves them) | docs site `start/install.md` ("Where the caches live") |

### Dialect and runtime decisions (open questions closed by design)

| Question | What | Decided | Documented |
|---|---|---|---|
| Q162 | `===` of two reads of one Go `error` is reported (each read wraps the error) | owner 2026-12-03 (P-47) | `docs/dialect.md`, ADR-0009 |
| Q197, Q370 | `Map` / `Set` / `LinkedHashMap` are plain Go maps: no insertion order, iteration order unspecified (D14) | owner 2026-12-02 | `docs/dialect.md` |
| Q191 | `init` blocks of an enum run at program start (Go `func init()`), not on first use | owner 2026-12-03 (P-21) | `docs/dialect.md` |
| Q213 | `UInt` is the 64-bit Go `uint` and wraps at 2^64 | owner 2026-12-08 | `docs/dialect.md` |
| Q472 | `"abc".split("")` keeps Go's `strings.Split` result | owner 2026-12-08 | `docs/dialect.md` |
| Q371 | `String.take(n)` / `drop(n)` count bytes (D7) | P-62 | `docs/dialect.md` |
| Q466 | `Unit` as the type argument of a generic function with a function-type parameter | P-114 | ADR-0003 |
| Q518 | unchecked `as` / `as?` of a non-reified type parameter is tested against the type argument in Go | P-157 era | `docs/dialect.md` (Casts) |
| Q563, Q566 | smart cast of `Any?` to a nullable primitive, `is Nothing?` outside a type switch: reported, not supported | P-226 era | `docs/dialect.md` |
| Q551 | `toList<Wider>()` copies twice | performance only | — |
| Q251 | `kotlinx.coroutines` names of the stdlib next to the real artifact on a classpath | P-135 | `docs/dialect.md` (Coroutines) |
| Q263 | `delay(Duration)` / `withTimeout(Duration)`: no `kotlin.time.Duration` in the dialect; milliseconds as `Long` | P-135 | `docs/dialect.md` (Coroutines: cancellation) |
| Q269 | `Mutex.lock()` is not cancellable and not reentrant (ADR-0029 Open decision 7) | P-135 | `docs/dialect.md` (`Mutex`), ADR-0029 |
| ADR-0055 | `@GoStruct` on final data classes (a data class as a Go struct value): rejected for the value class with several properties; a data class has identity (`===`, identity in maps) and `var` properties, so value semantics would change behaviour silently wherever an alias is mutated or compared by identity, with no IDE check | owner 2026-12-16 (P-332, P-347) | ADR-0055 "Alternatives rejected", `docs/dialect.md` (Value classes) |
| ADR-0055 | `Pair` / `Triple` as struct values (`rt.Pair[A, B]` by value): rejected; Kotlin's `Pair` is a data class with identity (ADR-0007), every generic helper would handle two forms, and `Pair<A, B>?` would box again; non-inline `Pair` results become Go multiple results instead (P-349) | owner 2026-12-16 (P-332, P-347) | ADR-0055 "Alternatives rejected" |

### Launcher / tooling

| Question | What | Decided | Documented |
|---|---|---|---|
| Q454 | Bubble Tea without a TTY fails | 2026-12-07 | the launcher checks for a terminal first (ADR-0040 section 2) |
| Q462 | huh has no progress bar | 2026-12-07 | `progress.viewAs` from the loop (ADR-0040) |
| P-338 (ohmyGO) | the third-party `ohmygo audit` over generated `gen/` trees | 2026-12-17 (owner) | not run: `scripts/gen-smell-scan.go` (go/ast, same rules) covered them in P-338 without a third-party tool | docs/research/2026-12-alloc-leak-smells.md |

### Not planned until someone needs it

Closed without a fix; reopened as a ticket when a user hits it: Q516 (`internal typealias` / other `internal` uses across a library the boundary check misses), Q524 (a `path:` library's resources are no IDE resources root), Q537 (`toolchain` line of `go.work` left alone by `gokt add`).
