# 0055 · Struct values: multi-property value classes, `Pair` / `Triple` results as Go results, Go structs held by value

## Status

Accepted (owner, 2026-12-16): the design as recommended; Q811 automatic `Pair` / `Triple` results in 0.11.0 (P-349), Q812 box in phase 1 then `rt.Opt[T]` in phase 2 (P-348), no niche form. Open points Q813 .. Q816 (P-332, research)

Phase 1 implemented in P-347 (2026-12-16): goldens `value_class_multi_field`, `value_class_multi_field_uses`, `value_class_multi_field_unsupported`.
Phase 2 implemented in P-348 (2026-12-16), with the follow-up P-374 (2026-12-17, end of section 1); phase 3 in P-349 (2026-12-17, see the end of section 2), with the follow-ups P-366, P-363 and P-375 (2026-12-17, same place).
Amended in P-514 (2026-12-29, Kotlin 2.5): destructuring by name, the typed `equals` (before section 2). `@JvmInline` has no effect: ADR-0069.
Amended in P-399 (2026-12-19, end of section 3): `ptr(v)` of a Go struct variable stays `&v` (a `**T`); a Go destination that fills a struct takes the struct itself.

## Date

2026-12-16

## Context

Every class of the program is a heap object in Go (`*T`, D11, spec 04 "class reference = `*T`; struct copy never implicit"), a `Pair` / `Triple` is
`*rt.Pair[A, B]` (ADR-0007), and a bound Go struct is held by pointer (ADR-0009, D11). Go programs use struct values for small immutable data: a field
`Value text.SingleLineValue` inside a node, a `[]Segment` that is one array, `Open(...) (ast.Node, State)` with two results, `CreatedAt time.Time`.
gokt allocates where Go does not:

- **MK-04 / MK-22** (goktmark, the goldmark port): after GM-07 and GM-08, `_data.md` costs 19566 allocs/op (upstream goldmark 10625), README `-gfm` 9246
  (upstream 5936). The largest sites are `SingleLineValue` objects (4713 / 1754 per conversion), the parser's `Block` elements (1721 / 774), the
  `Pair` results of `BlockParser.open` (1677 / 768) and `SegmentList`, a 140-line hand-written stand-in for `[]Segment`. P-331 removed the `Pair` of
  *inline* functions (scalar replacement) but not of a non-inline function or an interface method.
- **Q790** (gokt-realword): a `createdAt: Time` property is a `*time.Time` field, one heap value per row (`rt.Ptr(time.Unix(...))`).

Constraints: D11 / D12 (`T?` is `*T` / a box), ADR-0007 (Pair in `rt`, pointer), ADR-0009 (Go structs by pointer, `recv = "value"` stubs for named
non-struct Go types), ADR-0021 (`rt.Opt[T]` for `T?` inside a generic declaration, converted at the boundary), P-113 (a member that implements a Go method with
several results already returns them as Go results), P-327 (a value class over an interface is a one-field struct with value receivers), P-310 (explicit
pointers for out-parameters, open), the reflection hazard (no reflection in generated Go). Kotlin internals stay in `frontend-bridge` (ADR-0001).

### Research (2026-12-16, nothing of the spikes left in the tree)

**1. Kotlin 2.4.21 has the language-native form.** `LanguageFeature.FullValueClasses` (KT-84904, experimental, `sinceVersion = null`) makes a `value class`
without `@JvmInline` a *full value class*: any number of `val` properties. The IDE model runs with `-XXLanguage:+FullValueClasses` since S8-04
(ADR-0010), the compiler session (`Session.kt`) does not, so today the IDE accepts `value class Span(val from: Int, val to: Int)` and the compiler reports it
(`ValueClassGuard`: without the feature the class has no representation and fir2ir throws). Spike: the feature switched on in `Session.kt` and the guard
off, `irDump` and four goldens, then reverted:

| probe | result |
|---|---|
| `value class Segment(val start: Int, val stop: Int, val padding: Int = 0)` with members, `List<Segment>`, `Segment?`, `val any: Any = a`, `is Segment` | resolves; fir2ir builds the class with `FullValueClassRepresentation` and generates `equals` / `hashCode` / `toString` (origin `GENERATED_FULL_VALUE_CLASS_MEMBER`) |
| `a === b` of two `Segment`s | FIR error: `Identity equality for arguments of types 'Segment' and 'Segment' is prohibited.` (also in the IDE) |
| `a.copy(stop = 9)` | FIR error: `Unresolved reference 'copy'`: a full value class has no `copy` |
| `val (start, stop) = a` | FIR error: `requires operator function 'component1()'`: no `componentN` (with `NameBasedDestructuring`, a Kotlin 2.5 feature, the short form is name-based; not on) |
| `var` constructor property, body property with a backing field | FIR errors (`VALUE_CLASS_CONSTRUCTOR_NOT_FINAL_READ_ONLY_PARAMETER`, `PROPERTY_WITH_BACKING_FIELD_INSIDE_VALUE_CLASS`): a value is immutable |
| `value class Box<T>(val a: T, val b: T)`, `value class Node(val v: Int, val next: Node?)`, a value class implementing a sealed interface, `abstract` / `sealed value class` | accepted by FIR (the backend must report what it does not support) |
| the existing single-property goldens (`value_class`, `value_class_over_interface`, `nullable_value_class_into_iface`, `value_class_require`) with the feature on | Go identical except the `//line` comments of the generated `String` / `HashCode` / `Equals`: the backend knows the origins `GENERATED_INLINE_CLASS_MEMBER` / `GENERATED_DATA_CLASS_MEMBER` only (`DataClassLowering.kt:53`) |

So Kotlin already gives the semantics a struct value needs (no identity, no mutation, structural `equals`), checked by FIR in both the compiler and the IDE.

**2. Hand-written Go**, `docs/research/2026-12-p332-struct-values/` (a Go module, `GOWORK=off`): `before/shapes.go` is gokt's output (a42adf08, `//line`
removed) of `before/shapes.kt.txt`, the goktmark shapes (`Segment`, `SingleLineValue` in `Text`, `BlockParser.open(): Pair<Node, State>?`, `Block` in an
`ArrayList`, `Row(createdAt: Time)`); `after/shapes.go` is the same file edited by hand to what this ADR proposes. The same workloads run on both
(`TestSameResults` pins equal results), `go test -bench . -benchmem -count=3`, allocs/op and B/op identical in all runs (busy machine: no ns/op claims):

| workload (per op) | today: allocs / B | proposed: allocs / B | why |
|---|---|---|---|
| 64 lines into `ArrayList<Segment>`, `trimRightSpace().len()` each | 71 / 3064 | **7 / 4064** | one array of values; B/op higher: a 32-byte element grows by doubling where today 8-byte pointers do |
| 64 `Text` nodes, 2 merges each (`t.value = t.value.withStop(s)`) | 264 / 7696 | **72 / 3088** | the value is inside the node, a merge is a field write |
| `openBlocks`: 64 lines, 48 opened (`bp.open(...)` + `Block(node, bp)` into a list) | 96 / 2688 | **0 / 0** | two Go results (no `rt.Pair`) and `[]Block` values (48 + 48 objects before) |
| 64 `Row(i, unix(...))` (`createdAt: Time`) | 136 / 3600 | **72 / 3088** | `time.Time` inside the row, no `rt.Ptr` box |
| `find(segs, x): Segment?`, a hit, result kept | 0 / 0 | **1 / 32** | the cost: a nullable value is a box `*Segment` (`rt.Ptr(s)`) where today the object itself is returned |
| the same with a value + flag (`rt.Opt`-like) | | **0 / 0** | phase 2 below |
| a `SingleLineValue` given as the `Value` interface, callee inlined | 0 / 0 | **0 / 0** | Go devirtualises, the value stays on the stack |
| the same, callee not inlined (`//go:noinline`, as goktmark's `firstRuneOf`) | 0 / 0 | **64 / 2048** | the cost: Go copies a struct into an interface on the heap when it escapes (goldmark pays the same) |

**3. goktmark profile** (a copy of the project in `/tmp`, its `gen/` of v0.10.1-alpha, the GM-07 harness `build/prof`, `-memprofile -memprofilerate 1`,
counts per conversion; plus counters added to the copy's Go): `_data.md` 19567 allocs/op, README `-gfm` 9247 (as GM-08). `Context.lastOpenedBlock(): Block?`
is called 7257 times per `_data.md` conversion and returns a block 3812 times (README `-gfm`: 3582 / 2602); `First/LastRuneOf` (the `Value` interface use of
a `SingleLineValue`) 0 times on both inputs; only `CodeSpan.value` and `RawHTML` hold a `Value` interface.

## Decision

### 1. A value class with several properties is a Go struct value (chosen; phases 1 and 2)

`value class Segment(val start: Int, val stop: Int, val padding: Int = 0)` (no annotation: the class kind is the opt-in) compiles to the struct form that
P-327 introduced for one property, generalised to N fields:

```go
type Segment struct {
	Start   int
	Stop    int
	Padding int
}

func NewSegment(start int, stop int, padding int) Segment { s := Segment{Start: start, Stop: stop, Padding: padding}; /* init blocks on s */ return s }
func (s Segment) Len() int                               { return s.Stop - s.Start + s.Padding }
func (s Segment) WithStop(v int) Segment                 { return NewSegment(s.Start, v, s.Padding) }
```

| Kotlin | Go | note |
|---|---|---|
| a property | a field named as for a final class (`Start`, read `s.Start`; a property that implements an interface property follows the final-class rule for it) | |
| members | value receivers; the value satisfies the interfaces it implements | |
| `Segment(1, 4)` | `NewSegment(1, 4, 0)`, or the literal `Segment{...}` when there is no `init` block | |
| parameter, result, local, property of a class, element | the value; Go copies it, which is invisible as the value is immutable | |
| `List<Segment>`, `MutableList<Segment>`, `Array<Segment>`, `Map<K, Segment>` | `[]Segment`, `*[]Segment`, `[]Segment`, `map[K]Segment`: contiguous values | |
| `Segment` as `T` of a generic declaration | the Go type argument `Segment` (no box; Go instantiates by GC shape) | |
| `Segment` as `Any` / an interface | the value copied into the interface: a heap copy when it escapes (Go's own rule) | documented cost |
| `a == b` | Go `==` when every field compares in Go as Kotlin's `equals` does (the key-struct rule of ADR-0024: integers, `Boolean`, `Char`, `String`, enums, such value classes); otherwise the generated `a.Equals(b)` (a `Double`, a class or interface field: Go `==` would compare `NaN` / identity, or panic on an uncomparable dynamic type) | |
| `===` | a FIR error (Kotlin) | |
| `toString` / `hashCode` / `equals` | the members fir2ir generates (`Segment(start=1, stop=4, padding=0)`), called directly on the static type | |
| `Set<Segment>`, `Map<Segment, V>` | a Go map key when Go `==` is `equals` (above), else hashed (ADR-0043) | |
| `is` / `as` / `as?` from `Any` | a type assertion on the value type (`Segment`), as for the one-property value classes | |
| `copy`, `componentN` | do not exist (Kotlin); write `withX` members. `val (start, stop) = a` reads the properties by name since Kotlin 2.5 (amendment P-514) | |
| `Segment?` | **phase 1:** the box `*Segment` (D12, the rule of every value class today; `rt.Ptr(s)`). **Phase 2:** `rt.Opt[Segment]` (below) | |

Reported at the declaration, as today for one property: a generic value class, a secondary constructor, an `abstract` / `sealed value class` (Go has no
struct inheritance), a value class that extends a class. Allowed: a nullable property of the class's own type (`val next: Node?` is a `*Node` field; a
non-nullable one is a FIR error). The `FullValueClasses` feature is switched on in `Session.kt` (equal to the IDE arguments of ADR-0010 / ADR-0026), the
`ValueClassGuard` goes, and the backend accepts the origin `GENERATED_FULL_VALUE_CLASS_MEMBER` (keeps the `//line` of the generated members of every value class).

**Phase 2: a nullable struct value is `rt.Opt[T]`, not a box.** The box costs one allocation per non-null value that escapes (measured: 1 alloc, 32 B per
`find()` hit), where the class it replaces allocated once per creation. That can make a migration worse: goktmark's `Block` as a value class saves 1721
allocs per `_data.md` conversion and would cost 3812 boxes for `lastOpenedBlock(): Block?` (net +2091; README `-gfm` +1828). So for a value class with several
properties (the struct form), `T?` as a whole type (a local, a parameter, a result, a property) is `rt.Opt[T]` (`rt/opt.go`, the representation that ADR-0021
uses for `T?` in generic code): `null` is `rt.None[T]()`, `x == null` is `x.IsNull()`, `x!!` is `x.Get()`, a smart-cast read is `x.Value()`, `?.` / `?:` read
the flag. Inside another type (`List<Segment?>`, `Pair<Segment?, Int>`, a type argument, a function type) it stays the box `*T`, and the conversions at the
boundary are the existing ones (`rt.OptBox(p)`, `o.Ptr()`, `o.Any()` for `Any?`). A property whose type contains its own class (`val next: Node?`) keeps the
box (a struct cannot contain itself). The one-property value classes keep `*T` (`UserId?`): changing them is an API change (Q812).

*Phase 2 implemented (P-348, 2026-12-16).* As above, with these rules where the Go form of a declaration is fixed by something else, so it keeps the box:
a parameter or result of an override whose overridden member does not have the Opt there (`Source<T>.get(): T` in `SegSource : Source<Segment?>`: a Go
method has the signature of the method it implements), a member of a `fun interface` (a Go func type), lambdas and local functions (Go func values of a
Kotlin function type), an enum constructor and the enum's properties, a `vararg`, and the parameter of a primary constructor that initialises a box property
(`value class Chain(val v: Int, val next: Chain?)`: `next` is a `*Chain` field, so `NewChain` takes `*Chain` and does not box twice). A reference `::find`
or `obj::pick` to a function with an Opt in its signature is an adapter func to the boxes of the function type. (P-865, 2026-12-31: a default accessor of an enum
that overrides a property whose Go type is the Opt has that type and converts, `return rt.OptBox(eP[e])`; the tables and entry variables of the enum keep the box.) Implementation: the Go type of a `Segment?`
stays the box in `TypeMapper.map`; the declarations above (`TypeMapper.optParam` / `optReturn` / `optField` / `optVariable`) get `rt.Opt[Segment]`, a write
into one converts (`rt.Some(v)`, `rt.None`, `rt.OptBox(p)`, `rt.AsOpt`), a read of one is first the box `o.Ptr()`, so that every existing box path stays
correct, and a pass over the Go AST of the file (`OptReads`) turns the reads that do not need a box into the Opt forms (`o.IsNull()`, `o.Value()`,
`o.Get()`, `o == q`, `rt.ToString(o)`, `o.Any()`, `rt.OptValue[I](o)`, `rt.EqOptEquals`). Measured: a `find()` hit that is not inlined is 0 allocs/op
(`rt/opt_test.go` `TestFindOptAllocs`, box 1); the goldens' `.escape` files pin that `find`, `pick` and `safe` move nothing to the heap.

*Follow-up (P-374, 2026-12-17; no change of the decision, the result's Go form).* The goktmark profile (P-368, cause 6) showed the `rt.Opt[Block]` result
of `lastOpenedBlock()` at 2 % flat: a 40-byte struct that Go returns through memory, and every `Value()` copies the 32-byte value again. Measured in a scratch
module (the callee and two caller shapes of goktmark, an interface call): the callee 60 → 19 instructions (frame 88 → 0 bytes), the callers 53 → 40 and
43 → 28, 20 / 19 → 4.6 / 2.9 ns per call, 0 allocations either way. So the *result* of a function, member or interface method whose `X?` is an `rt.Opt[X]`
(`TypeMapper.optReturn`) is the Go results `(X, bool)` (`OptResults`): `return s, true`, `return X{}, false`, `return g()` passes them on, any other `X?`
is `return o.Values()`. The same declarations keep the Opt result as rule out an `rt.Opt` result elsewhere: a property getter (the form of its field), an
`operator`, `inline`, `suspend` or `@Throws` function, besides lambdas, local functions and `fun interface` members (`optReturn` already excludes those);
an override follows the members it overrides (`optReturn` requires them to have the Opt, and their roots must qualify), so the Go signature is the
declaration's own in every compilation. The value of a call stays the Opt, `rt.MakeOpt(f())` (new in rt with `Opt.Values()`; a null Opt is always the zero
Opt), so every existing use works; a `val` (also a temporary of `?.`, `?:`, `?.let`, a `when` subject) that holds the call is `b, ok := f()` (P-244's
comma-ok machinery: a null test reads `ok`, a smart cast `b`), and any other read of it is `rt.MakeOpt(b, ok)` there, which `OptReads` reduces back to `b` /
`!ok` where only the value or the test is used. A local captured by an object expression keeps the Opt. Parameters, properties and `var` locals keep
`rt.Opt` (out of scope). Breaking for Go consumers of such an exported function (CHANGELOG). Golden `value_class_nullable_result` (with `.escape`).

#### Amended in P-514 (2026-12-29): what Kotlin 2.5 changes for value classes

Measured with `kotlinc` 2.5.0 and `-Xfull-value-classes` on the JVM; gokt follows it, except for `@JvmInline`.

- **`( )` reads by name** (owner, 2026-12-28). `val (stop, start) = a` is `a.stop` and `a.start`; `componentN` is not called. `val [x, y] = a` is by position and needs `componentN`. The Go is a field
  read per name. The meaning of an existing line can change without an error, so the compiler warns where a name is a property at another position (`VALUE_CLASS_READ_BY_NAME`, a warning that
  Kotlin does not have). The explicit form `(val stop, val start) = a` is silent.
- **The typed `equals(other: Segment)`** no longer decides `==`: a warning (`TYPED_EQUALS_NOT_USED`), unless `equals(other: Any?)` is overridden too.
- **`@JvmInline`** changes nothing: there is one kind of value class, and the compiler warns that the annotation has no effect (ADR-0069). On the JVM such a class is an inline class (one property,
  `( )` calls `componentN()`, no typed `equals`); this is the one point of this list where gokt differs.

Rejected: reading by position as before, because the same source would mean different things on the JVM and here; an error instead of the warning, because the line is valid Kotlin.

### 2. `Pair` / `Triple` results of non-inline functions are Go results (chosen; phase 3)

A function, member or interface method whose **root declaration** (the one an override follows in Go) declares the result `Pair<A, B>`, `Triple<A, B, C>` or a
nullable one has the Go results `(A, B)` / `(A, B, C)`. The rule depends on the declaration only, so every implementation of an interface method has the same
Go signature, and a Go type can implement the interface (`Open(...) (ast.Node, State)`, upstream's API).

| site | Go |
|---|---|
| `return Pair(a, b)`, `return a to b` | `return a, b` (P-113's return path) |
| `return p` (any other pair-valued expression) | `_t1 := p; return _t1.First, _t1.Second` |
| `Pair<A, B>?`, `return null` | when a component's Kotlin type is a non-null class or interface of the program (Go `nil` is never its value), null is that component `nil`: `return nil, zero` (goldmark's `(nil, NoChildren)`); otherwise a third result `ok bool`: `return zero, zero, false` |
| `val (a, b) = f()` | `a, b := f()` (P-331 for inline functions, `GoCalls.multiValue` for Go functions already do this) |
| `val (a, b) = f() ?: continue` | `a, b := f(); if a == nil { continue }` (or `ok`) |
| `f().first`, `val (a, _) = f()` | `a, _ := f()` |
| a call that keeps the pair (`val p = f()`, an argument, a collection element, `==`) | `rt.MakePair(f())`: the allocation moves to the caller, where Go's escape analysis may keep it on the stack |
| `::f`, `obj::f` as `() -> Pair<A, B>` | an adapter closure that builds the pair (function types keep `*rt.Pair`) |
| a covariant override (`override fun open(): Pair<Paragraph, State>` of `Pair<Node, State>?`) | the root's results; a call through the subclass narrows the components as today's covariant results do |

Not affected: inline functions (P-331), lambdas and function types, a property of type `Pair` (a field), a generic `T` result instantiated with a pair,
`Result<Pair<...>>`, members that implement a Go method (P-113, unchanged). A `@Throws` function with such a result is `(A, B, error)` (P-363). A `suspend` function follows the same rule.

*Phase 3 implemented (P-349, 2026-12-17), automatic (Q811), for 0.11.0.* As above, decided by `PairResults` (backend) on the root declarations
only: the members an override follows up to the ones that override nothing; all of them must give the same form, else the member is reported. A root
qualifies when it is a top-level function or a member of a class, object or interface of the program (origin `DEFINED`), not `inline`, not an accessor, not
an `operator` (the conventions call it in shapes of their own), not a local function, not a member of a `fun interface`, not a Go stub, intrinsic or
`external`, nothing of the stdlib. The niche is the first component whose Kotlin type is a non-null class (final, open, abstract, sealed), object or
interface (not a `fun interface`) of the program or a gokt library, not a value class or enum; without one the results end with `ok bool`. The
implementation keeps the pair as the expression form of a call ("box canonical", as P-348's `rt.Opt`): `rt.MakePair[A, B](f())` / `rt.MakeTriple`, for a
nullable result `rt.MakePairNil1` / `MakePairNil2` / `MakeTripleNil1..3` (nil when the niche is nil) or `rt.MakePairOk` / `rt.MakeTripleOk` (new in rt), so
every existing use of a pair stays correct; the uses that do not need it read the results: `GoMultiResultLowering` groups `val (a, b) = f()` (also with
the elvis of a nullable result that jumps, `?: continue` / `?: return` / `?: break` / `?: throw`) into `a, b := f()` plus the test of the niche or flag, a call as a
statement drops its results, `return g()` of the same Go results passes them on, and `return Pair(a, b)` / `a to b` / `Triple(...)` / `null` are the values
(any other pair is unpacked through a variable, also the result temporary of a `try` closure). A reference is an adapter that makes the pair (a bound
receiver that can change is evaluated once, when the reference is made). Deviations: a covariant override is supported where its component types have the
root's Go types (the nullability, `Pair<Node, State>` of `Pair<Node, State>?`); one that narrows a component's Go type (`Pair<Paragraph, State>`) is
reported, because a call through the class would need the narrower Go value (Go has no covariant results; it was reported before as well, as a covariant result); so is a
member whose roots disagree, which compiled before with the pair. A `@Throws` function kept the pair, `(*rt.Pair[A, B], error)`, until its `(A, B, error)` form in the follow-up P-363 (below);
`suspend` follows the rule. Goldens `pair_results`, `pair_results_call_sites` (with `.escape`
files: no `&rt.Pair` where every caller destructures), `pair_results_unsupported`; rt `TestMakePairResults`.

*Follow-ups (P-366, P-363, 2026-12-17; no change of the decision).* P-366: `var (a, b) = f()` is `a, b := f()` as for `val`, and the destructuring of an
`if` / `when` (nested ones too) whose branch values are such calls, tuple literals or, for a nullable pair, `null`, at least one a call, declares the
components first and assigns them per branch (`var a, b int; if c { a, b = F() } else { a, b = G() }`; `GoMultiResultLowering`, origin
`GO_MULTI_BRANCHES`), so no pair is made there either; a branch that throws or jumps assigns nothing, the elvis of a nullable pair that jumps tests the
niche or the flag after the `if` / `when`. Because Go declares the components before the `if` / `when`, the pair is kept where Kotlin would see another
variable of a component's name: one that a condition, the `when` subject, a branch or the jump of the elvis reads, or one that a branch declares (the
same check now guards the jump of P-349's `val (k, v) = f() ?: return k`, which read the new component before). A branch of another shape (a variable, an
elvis), a `try` (a closure in Go) and a component of the `rt.Opt` form (P-348, also for `val (s, n) = f()`) keep the pair too. P-363: a `@Throws` function
follows the rule: the unexported body has the Go results, the exported wrapper adds the error (`(A, B, error)`; a nullable pair has its niche or its
`ok` flag before the error; `rt.Try2` .. `rt.Try4`, `rt.TryCtx2` .. `rt.TryCtx4` for `suspend`), Kotlin code of the same package calls the body
(`k, v := parsePair(s)`, `::parsePair` is the adapter that makes the pair), Kotlin code of another package reads the values through
`rt.MustValues2` .. `4` / `rt.MustCtxValues2` .. `4` and makes the pair around them where it keeps one (`rt.MakePairOk(rt.MustValues3(...))`). This
changes the exported Go signature of such a `@Throws` function after 0.11.0 (breaking, CHANGELOG). The Kotlin twin of a member that implements a Go
method with an `error` (`ReadRune_` of `io.RuneReader`, P-345) kept the pair until P-375 (below). Goldens
`pair_results_destructure_forms` (with `.escape`), `pair_results_destructure_scopes`, `pair_results_throws` (two packages); interop `export_errors`
`TestPairResults`; rt `TestThrowsValuesHelpers`.

*Follow-up (P-375, Q868, 2026-12-17; no change of the decision).* A root that is a method of a Go interface with two or three values (and an optional
`error`; the stub's `results`) qualifies: the members that implement it are its Kotlin twin (P-345, `ReadRune_`), Kotlin's own method, whose form the stub
alone decides, so the rule's "the same in every compilation" holds. The twin is `ReadRune_() (rune, int)`, also in the Go interface of a Kotlin interface that
extends the Go one, and the Go method passes the results on: under P-373's `defer rt.CatchGo(&err)` it is `_t1, _t2 := r.ReadRune_(); return _t1, _t2,
nil` (the ticket's `rt.TryImpl2(r.ReadRune_)` predates P-373), without an `error` and a conversion `return m.Update_(msg)`. The Go interface method itself
stays Go's call (a stub function has no pair results), and a member that is the Go method with several results (P-113, `directMulti`) keeps that form. A call
of the Go method on a type parameter whose bound has the twin (P-345's `twinCall`) is the twin's call with its results made into the pair where it is a value;
its destructuring stays the Go call (`_, n, _t1 := t.ReadRune(); rt.Check(_t1)`, no pair either). A member that overrides both such a Go method and a Kotlin
member with a `Pair` result is still reported by P-46. Breaking for Go code that calls the exported twin (CHANGELOG). Goldens `go_twin_pair_results` (with
`.escape` `!Pair[int32,int]`), `go_twin_pair_results_kept`.

### 3. Go structs from bindings held by value (chosen for immutable value types; phase 4, after P-310)

A bound Go struct type that is a value in Go's own API (all methods with value receivers except the decoding family `Unmarshal*` / `GobDecode` / `Scan`,
no exported fields Go code writes: `time.Time`, `net/netip.Addr`, `netip.Prefix`, `netip.AddrPort`) is held by value: the stub class says so with the existing
`@GoName(recv = "value")` marker (today used for named non-struct Go types), so a `createdAt: Time` property is a `time.Time` field, `unix(...)` is not boxed,
`Time?` is the box `*time.Time` (phase 2's `rt.Opt` where it applies). A method with a pointer receiver (`t.unmarshalJSON(b)`) is called on an addressable
place only (a `var`, a property: Go takes `&row.CreatedAt` and writes into it); on a `val` or another expression it is reported. Passing such a value to a Go
out-parameter (`rows.scan(row.createdAt)`, `json.unmarshal(b, t)`) needs the explicit pointer of P-310 (`row.createdAt.ptr`, `GOKT-PTR001` when missing):
without P-310 the copy would be scanned into silently. Which types are values: a curated list in the binder plus `gokt.yaml` `bind.values` (Q814).

#### Amended in P-399 (2026-12-19): `ptr(v)` of a Go struct variable stays `&v`

**Question.** gokt-realword's `var createdAt = Time(); rows.scan(ptr(createdAt))` is `createdAt := &time.Time{}; r.Scan(&createdAt)`, a `**time.Time`
(P-338: `Rows_listRow` holds 15 % of all objects). Is that what `ptr` promises, and may the compiler pass `createdAt` (the `*time.Time`) instead?

**What `ptr` is.** `Ptr<T>` is `*` of the Go form of `T` (`TypeMapper.pointerType`), and Kotlin holds a Go struct by its pointer (ADR-0009), so `Ptr<Time>`
is `**time.Time` and `ptr(x)` is the address of the *variable* `x`, for a struct as for an `Int` (dialect: a write through the pointer is seen by `x`,
`x = y` is seen by `deref(p)`). `&createdAt` is what the program asked for, not an accident of the representation. `database/sql` accepts it through
reflection: `convertAssignRows` reaches its `reflect.Pointer` case, sets the variable to a new `reflect.New(time.Time)` and scans into that; the
`&time.Time{}` of the declaration becomes garbage, and the variable itself moves to the heap (its address escapes into `...any`).

**Cost (measured, Go 1.27, a `database/sql` driver that returns two `time.Time` columns, 100 rows per query):** `Scan(&a, &b)` 908 allocs/op,
70 us/op; `Scan(a, b)` 508 allocs/op, 30 us/op. Two allocations per time column and row: the heap cell of the variable and `reflect.New`.

**Why the compiler does not pass `v` for `ptr(v)`.** `*T` and `**T` are different targets for a Go function that takes `any`, and gokt does not
know what the callee does with the pointer. Counterexamples (the same Go probe):

| Kotlin | `&v` (today) | `v` (the rewrite) |
|---|---|---|
| `var t = Time()` before a loop, `scan(ptr(t)); out.add(t)` per row | each row its own struct (`0 1 2`) | every row writes the one struct the list holds three times (`2 2 2`): silently wrong |
| ``var pe = PathError(); `as`(err, ptr(pe))`` (`go.errors`) | `true`, `pe` is the error | `errors.As` panics (`*target must be interface or implement error`), and `go vet` rejects the call; the same for every "set this `*T` variable" API (DI containers such as `fx.Populate`) |
| `ptr(t)` of a parameter `t: Time` | writes the function's copy of the reference | writes into the caller's struct |
| a NULL column / JSON `null` | `t` becomes nil although Kotlin types it non-null (Q708) | a `Scan` error; JSON leaves the struct as it is |
| a typed `Ptr<Time>` parameter (`fun stamp(p: Ptr<Time>)`) | `**time.Time` | not a `*time.Time`: does not type-check |

A safe rewrite would need both a per-parameter fact that an `any` is a fill-a-value destination (`Rows.Scan`, `json.Unmarshal`; the bind data has no
such hint, Q668) and a proof that `v` is a fresh local nobody else holds yet (its first use, not in a loop, not a parameter). That is a second, callee-
dependent meaning of `ptr` for a performance gain the program can already have by writing the Go form, so it is **not done** (CHANGELOG, Won't fix).

**Decision.** `ptr(v)` is `&v` for every variable, a Go struct included. The Go form of a scan into a struct is in the dialect already: pass the struct
itself. A Go struct with a pointer-receiver method (`time.Time`, `sql.NullString`, `bytes.Buffer`) stays the pointer in an `any` (P-270), so
`rows.scan(ptr(id), createdAt)` is `r.Scan(&id, createdAt)`: one allocation per column (the struct), no reflection, a NULL is a `Scan` error as for
Go's `*time.Time`. The struct is written in place, so it must not be one that a list or another object already holds: declare it per row, as
`Rows_listRow` does. A struct with value-receiver methods only (`image.Point`) is a copy in an `any` (P-270), so for it `ptr(p)` stays the way to fill
it. Phase 4 (P-350, `time.Time` held by value) makes `ptr(createdAt)` the `*time.Time` (`&createdAt` of a `time.Time` variable) with no special case.
Golden `ptr_go_struct_variable` (into `any`, the struct itself, `Scan`'s shape, a typed `Ptr<Time>` parameter, a `var` reassigned after `ptr`, a `val`, a field,
`errors.As`, a value class with several properties, whose `ptr(s)` is `&s`, a `*Span`).

gokt-realword: `scan(..., ptr(createdAt), ptr(updatedAt), ...)` -> `scan(..., createdAt, updatedAt, ...)` in `sqlite/Queries.kt` (six queries) is
expected to remove two allocations per time column and row (`Rows_listRow`: four per row), not re-measured in P-399. `queryValue<Time>` of
`gokotlin.sql` has the same `**time.Time` (Q980).

### 4. Release and migration

| phase | ticket | what changes for existing code | release |
|---|---|---|---|
| 1 value classes with several properties | P-347 | nothing: such a class is an error today. Single-property value classes: Go unchanged (their generated members keep `//line`) | 0.10.x |
| 2 `T?` of a struct value as `rt.Opt[T]` | P-348 | only code written against phase 1 (`*Segment` becomes `rt.Opt[Segment]` in signatures); ship with or right after phase 1 | 0.10.x |
| 3 `Pair` / `Triple` results as Go results | P-349 | every exported function / method / interface method declared with such a result changes its Go signature (`gokt api-dump` / `api-check` show it); Kotlin source unchanged | **0.11.0** |
| 4 Go value structs | P-350 | every property / parameter / result of such a Go type changes from `*T` to `T` in the Go signature; pointer-receiver calls on a `val` become errors | **0.11.0**, after P-310 |

IDE: phases 1 and 2 need nothing (the IDE already runs with `FullValueClasses`; FIR checks identity and immutability in both). Phases 3 and 4 have no
source-level effect. `gokt api-dump`: phase 1 adds `type X struct` with value receivers and `NewX(...) X`; phase 3 shows `(A, B)` results.

### goktmark estimate (allocs per conversion, `_data.md` / README `-gfm`; today 19567 / 9247, upstream 10625 / 5936)

| site | today | after phase 1 (box) | after phase 2 | after phase 3 |
|---|---|---|---|---|
| `SingleLineValue` (in `Text`, links, fences) | 4713 / 1754 | ~0, plus at most 118 / 97 boxes of `parseLinkDestination(): SingleLineValue?` | 0 | 0 |
| parser `Block` in `openedBlocks` | 1721 / 774 | 0, but +3812 / +2602 boxes of `lastOpenedBlock(): Block?`: **do not migrate before phase 2** | 0 | 0 |
| `BlockParser.open` pair | 1677 / 768 | same | same | 0 |
| `SavedPosition` holder (upstream: `Position() (int, Segment)`) | 154 / 113 | same | same | 0 with `position(): Pair<Int, Segment>` |
| `SegmentList` object + arrays (stand-in for `[]Segment`) | 3014 / 1033 | the same count with `ArrayList<Segment>` (header + array), the 140 lines go; the header goes with P-344 (`[]T` field) | | |
| `SingleLineCodeSpanValue`, `MultiLineValue` (stored as the `Value` interface) | 717 / 976 | unchanged: an interface holding a struct is a heap copy (as in Go) | | |
| **total (estimate)** | 19567 / 9247 | **~14.97k / ~7.59k** (SingleLineValue only) | **~13.1k / ~6.7k** | **~11.3k / ~5.8k** |

## Consequences

- goktmark can drop most MK-04 / MK-22 workarounds: `SegmentList`, `IndexStart`, the in-place `stop` of `SingleLineValue` and the `fresh` tracking of
  `mergeOrAppendTextSegment`, the reader's int-returning API and `SavedPosition`. Each ticket names the sites (`grep -rn "MK-04\|MK-22" src/` there) and the
  re-run of `scripts/parity.sh` (0 diffs).
- Copy cost moves into the program: a value class of many fields is copied at every call and element read. Guidance in `docs/dialect.md`: a few words
  (Go passes small structs in registers); a big value is better a class.
- A value class used through an interface (`val v: Value = seg`) or `Any` allocates per conversion that escapes, where the class allocated once. The docs say so;
  the measurement above is the example.
- A `var` property of a struct value type shared between goroutines is a multi-word write: a data race can tear it (Go's rule; on the JVM a reference write
  is atomic). Documented as a difference (Q816).
- `FullValueClasses` is experimental in Kotlin (KT-84904): a Kotlin upgrade may change it (`copy`; 2.5 changed destructuring and the typed `equals`, amendment P-514). `docs/release.md` step 3 already
  checks the argument; the value-class goldens are the regression net (Q813).
- To change on acceptance: `docs/dialect.md` (value classes, Pair, Go interop), spec 04 (type mapping diagram: value class with several properties ->
  struct value; D12 note for `rt.Opt`), the docs site (`guide/` classes and value classes, `interop/` structs), CHANGELOG won't-fix rows for the rejected
  alternatives below, Q790 closed by P-350.

## Alternatives rejected

- **`@GoStruct` on final data classes.** Kotlin gives a data class identity (`===`, `synchronized`, identity in `IdentityHashMap`-like code) and allows `var`
  properties: value semantics would be a silent change wherever an alias is mutated or compared by identity. gokt would need its own checker for
  identity uses (including through generics and `Any`), and the IDE would not run it (no compiler plugin in IntelliJ; P-310's reasoning). The value class
  gives the same Go with the checks done by Kotlin's FIR. What a data class has and a value class lacks (`copy`, `componentN`) is written by hand or comes
  with Kotlin's name-based destructuring.
- **`Pair` / `Triple` as struct values (`rt.Pair[A, B]` by value).** Kotlin's `Pair` is a data class with identity; ADR-0007 already rejected the value form
  (every generic helper, `WidenPair`, `PairKey`, `rt.Equals` would handle two forms). It also does not help the case that matters: `Pair<Node, State>?` would
  be a box again (the `Segment?` row above). Multiple results remove the pair instead.
- **An opt-in annotation for multiple results (`@GoResults`) in 0.10.x.** Possible without an API break, but an annotation that only changes performance is
  noise in every interface, and an exported `(A, B)` is the idiomatic Go API anyway. Kept as the fallback of Q811.
- **Struct values chosen per site by the compiler (escape analysis in gokt).** The representation is part of the declaration's Go type (fields, slices,
  signatures, exported API) and must be the same in every compilation unit; Go's escape analysis already handles the per-site part.
- **The niche for nullable struct values** (`Block?` as `Block` with `Node == nil` meaning null, goldmark's convention): no flag and idiomatic, but only for
  classes with a non-null reference property, and a second rule next to `rt.Opt`. Kept as an option in Q812; the niche *is* used for nullable pair results
  (above), where the components are separate results anyway.

## Appendix: evidence commands

```bash
cd docs/research/2026-12-p332-struct-values
GOWORK=off go vet ./... && gofmt -l .
GOWORK=off go test -count=1 -run 'TestSameResults|TestAllocTable|TestFindOptAllocs' -v ./...
(cd before && GOWORK=off go test -run xxx -bench . -benchmem -count=3)
(cd after && GOWORK=off go test -run xxx -bench . -benchmem -count=3)
(cd after && GOWORK=off go build -gcflags=-m . 2>&1 | grep shapes.go)
```

The FIR / fir2ir spike: in `Session.kt`, `LanguageVersionSettingsImpl(..., specificFeatures = mapOf(LanguageFeature.FullValueClasses to
LanguageFeature.State.ENABLED))` and the `ValueClassGuard` result ignored; `./gradlew :compiler:driver:irDump -Pfiles=<probe>.kt` and
`goldenTest -Pcase=value_class` (and the three other value-class cases). Reverted.

The goktmark profile: a copy of the project in `/tmp` (the project itself untouched), `build/prof`:
`go test -run xxx -bench 'Data$' -benchtime 30x -memprofile mem.out -memprofilerate 1 -o prof.test`, then
`go tool pprof -sample_index=alloc_objects -lines -top prof.test mem.out` (counts / 32 per conversion, as `prof.sh`).
