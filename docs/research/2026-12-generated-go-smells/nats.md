# nats-gokt: smells in the generated Go (0.18.0-alpha)

Analysis only. `gen/` without `*_test.go` and testkit. Counts from go/ast and grep scripts in `~/.cache/sentinel/smells/nats/`
(`count.sh`, `tool/`, `tmpc/`). Line counts are non-blank, non-comment. Benchmarks: hand edits / hand-written twins in a copy of
`gen/`, Go 1.27.5, `GOMAXPROCS=2 -benchmem -count=6` (bench files `zz_bench_test.go`). With the HashCode, Limits.Equals and
Outbound.Msg edits, the config, server, subject and protocol tests of the copy pass.

## Where the extra lines come from

The current `gen/` counts differ from the numbers in the brief: protocol 691, auth 196, config 1236 (with Units.go, without cmd).

| File | Kotlin | Go | Main blocks (Go lines) |
|---|---:|---:|---|
| protocol/ClientOp | 38 | 214 | 9 `New*` 66; 11 structs 45; base plumbing 9 decls 28; 3 object accessors 18; 6 get/set 18; 4 markers/selfOrPanic 14; 2 interfaces 13; vars 7 |
| protocol/Parser | 224 | 367 | logic 300 (`when` as if chain, `if` expressions as var + 5 lines); struct 22; ctor 21 (one line per field); 19 const/var |
| protocol/Encoder | 105 | 110 | at parity (2 struct-tag classes 31) |
| auth (2 files) | 70 | 196 | logic 133 (`any` / `none` / `firstOrNull` / `associateBy` as loops); ctors 27; structs 13; imports 12 |
| config/ServerOptions | 65 | 609 | 12 Equals 261; 14 HashCode 108; 15 structs 77; 15 ctors 56; 14 String 42; 12 Copy 36 |
| config/Dsl | 227 | 570 | logic 401 (`buildList`, `groupBy`/`filterValues`, `check` closures, flag handling); 10 builder ctors 80; 9 structs 62 |
| config/Units | 17 | 57 | value class members (String, Equals, HashCode, ctor) 29; 4 inline getters as funcs |

Per construct in config:
- Data class members are about 490 of 1236 lines (39 %). The compiler can shorten or drop most of them (#1-#3).
- Constructors are 140 lines (26). One-line `New*` is fine. The builder ctors assign field by field, also zero values (Q611).
- Default argument bridges: **0 functions, 0 lines**. Defaults are expanded at the call site, which only makes long lines
  (`NewServerOptions(.., NewLimits(<10 args>), ..)` in `NewServerOptionsBuilder`, `NewSubjectRules([]string{}, []string{})` x4 in auth).
- Sealed interface `StartPosition`: cheap (marker method). The two `data object`s are plain package vars. The type switch
  is at parity.
- Getters: config has almost none (`Address`, `Required`, `Bytes`, `Path`).
- 3 `_2` functions (`Limits_2`, `Auth_2`, `SlowConsumer_2`) are never called (noted in NG-004).

## Ranked findings

| # | Smell | Sites | Kind | Gain | Id |
|---|---|---|---|---|---|
| 1 | `rt.HashCode(namedInt)` uses reflection | 7 | speed, allocations, reflection | Limits.HashCode 163 ns / 3 allocs -> 5.6 ns / 0 | new (follow-up of P-444) |
| 2 | data `equals`/`==` of list and data-class properties through `rt.Equals(any, any)` | 14 in members + 3 comparisons | speed, allocations, reflection | empty Permissions 560 ns / 8 allocs -> 1.8 ns / 0 | new |
| 3 | verbose data class members, unused `Copy` | 14 Equals, 3 nullable hashes, 9 of 12 Copy | size, readability | about -250 lines in config (estimate) | Q779 covers only private classes |
| 4 | sealed class / object plumbing that nothing uses | ClientOp.go: 2 bases, 6 subclasses, 3 objects | size, speed (small) | `Ping()` 2.4 -> 0.47 ns; about -80 lines (estimate) | new |
| 5 | `map.values.sortedBy` / `toList` copies several times | 4 + 1 | allocations, speed, size | 100 elements: 13.7 us, 3936 B, 8 allocs -> 10.8 us, 896 B, 1 | new |
| 6 | atomics and mutexes of `val` fields are pointers | 22 atomics, 7 mutexes | allocations | subscription shape: 3 allocs, 77 ns -> 1 alloc, 53 ns | new |
| 7 | `withLock` as called closure with defer | 17 of 40 lock sites | speed, readability | `Outbound.Msg` 37.3 -> 33.4 ns | Q439 (now measured) |
| 8 | loops instead of a Go function (`joinToString`, `a + b`, `keys.sorted()`) | 2 + 4 + 4 | allocations, size | readability / fewer allocations, not measured | new |
| 9 | single-use temporaries and copy chains | 59 single-use in 37 funcs; 40 `x := _tN` | readability | readability only | Q675/Q676 (var fields, ctors) |
| 10 | `?.x() == true`, `?.x() ?: false` through `*bool` | 3 | readability | readability only | new |
| 11 | smart cast after `if (x !is T) continue` repeats the assertion | 1 Is + 6 asserts in one func | readability | readability only | new (Q101 covers if/when) |
| 12 | `any`/`none`/`firstOrNull` as flag variables and loop shells | 4 flags, 3 shells | readability | readability only | shells: Q611 |

No wrong result found.

### 1. Hash of a named Go number goes through reflection
`config/ServerOptions.kt:19,28,31,33` (`val pingInterval: Duration`).
As generated (`config/ServerOptions.go:204`): `result = result*31 + rt.HashCode(l.PingInterval)`.
`rt.HashCode` has no case for `time.Duration`, so it boxes into `any` and ends in `definedHash(reflect.ValueOf(v))` (`rt/hash.go`).
Wanted: `rt.HashLong(int64(l.PingInterval))` (what NG-003 asked for).
Condition: the static type is a defined Go number, string or bool without its own `HashCode`; convert to the underlying type and
call `rt.HashLong` / `HashInt` / `HashString` / `HashBool`. Counterexample: an interface or type parameter static type keeps
`rt.HashCode`. Emitter: `IrToGo.kt` around 5090 / 7440 (the `hashCode` intrinsic). Size S.

### 2. Data class equality reflects on properties whose type is known
`config/ServerOptions.kt:42-45`, `auth/Permissions.kt:68` (`permissions == Permissions()`, once per CONNECT).
As generated: `if !rt.Equals(s_.Allow, _t1.Allow)`, `rt.Equals(s_.Limits, _t1.Limits)`, `rt.Equals(existing.Config, config_)`.
Wanted: `slices.Equal(a.Allow, b.Allow)`; `slices.EqualFunc(a.Users, b.Users, (*UserAuth).Equals)`;
`a.Limits.Equals(b.Limits)` for a non-null data class type.
Condition: `slices.Equal` only when Go `==` is Kotlin `equals` for the element (String, integers, Boolean, enum). Not for
Double/Float (NaN, -0.0), data classes, interfaces, nested slices. The direct method call needs a non-null static type and a final
class; a nullable one needs a nil test first. Note that a `List` here must not be a boxed `*[]T` without deref.
Emitter: the equality operator in `IrToGo.kt`. Size M.

### 3. Shape of data class members
`config/ServerOptions.kt:24` (`data class Limits`, 10 scalar properties) gives 36 lines of Equals:
```go
if l == other { return true }
if !rt.Is[*Limits](other) { return false }
_t1 := other.(*Limits)          // asserts the same thing again
if l.MaxPayload != _t1.MaxPayload { return false }   // x10
return true
```
Wanted: `o, ok := other.(*Limits); return ok && *l == *o`. Otherwise `return ok && l.A == o.A && ...`.
Condition for `*l == *o`: every struct field is a primary-constructor property, and Go `==` is Kotlin `equals` for each.
Counterexamples: a body property (`val cache = ...`), an `*int` field (Go compares addresses: `HttpPort`), a slice (does not
compile), a data-class pointer (identity). Comma-ok is valid for all 14.
Nullable hash (`HttpPort`, `Store`, `DeliverSubject`): 9 lines `_t1 := result*31; var _t2 int; if .. ; result = _t1 + _t2`.
Wanted: `result *= 31; if p != nil { result += rt.HashInt(*p) }`. Reading `result` after the call is safe because `result` is a
local that the call cannot reach.
`Copy`: only ServerOptions, StoreOptions and StreamConfig are copied. In a program (ClosedWorld) an uncalled `copy` can be left
out; not in a library or exported API, and a `::copy` reference counts as a use.
`String`/`HashCode`/`Equals` must stay (reached through interfaces).
Emitter: bodies come from fir2ir (`lower/DataClassLowering.kt`, `codegen/ClassCodegen.kt`). Size M.

### 4. Sealed class and object plumbing
`protocol/ClientOp.kt:11-67`.
- `ClientOpBase` / `PublishBase` have `self`, `selfOrPanic()` (0 callers), `SetClientOpSelf` / `SetPublishSelf` (0 callers), an empty
  `InitClientOp`; every ctor writes `x.ClientOpBase.self = x` (12 writes, never read).
- `object Ping/Pong/ClientOk` (`ClientOp.kt:57-62`, `protocol/ClientOp.go:262-337`): type, `newX`, `init`, `var xValue`,
  `var xClassInit`, accessor with `Run(func(){ newX() })`, about 18 lines each, called on every PING.

Wanted: no `self` when no member of the hierarchy is open or abstract and called through the base (sealed: no outside subclass).
`var Ping = &PingType{}` when the object and all its superclasses run no program code (only constant or zero initialisers).
Counterexample: a base method that calls an abstract member needs `self`; an `init { println() }` needs the lazy form. Related:
Q890 (objects with fixed tables), Q192 (lazy companion). The 6 accessors of `Publish` stay unless the base is passed as
`*PublishBase`. Emitter: `codegen/ClassCodegen.kt`. Size M.

### 5. Sorting a map's values
`server/Server.kt` `clients.values.sortedBy { it.id }`, `server/Client.kt` `subscriptions()`, `stream/Streams.kt` `consumers()`,
`streams()`.
As generated (`server/Server.go:517`):
```go
_t2 := rt.SliceIterable[*Client](rt.Values(s_.clients))   // slice 1 + wrapper
result := []*Client{}                                     // grows: more allocations
_t3 := _t2.Iterator(); for _t3.HasNext() { result = append(result, _t3.Next()) }
result_1 := append([]*Client{}, result...)                // third copy
slices.SortStableFunc(result_1, <8 line comparator>)
```
Wanted: `r := rt.Values(s_.clients); slices.SortStableFunc(r, func(a, b *Client) int { return cmp.Compare(a.Id, b.Id) })`.
Condition: the source is a fresh list (`map.values`), so no copy is needed; `cmp.Compare` for integer and String keys with a
selector without side effects (a property read). Not for Float/Double (own NaN order, P-402). `append([]*Subscription{},
rt.Values(c.subs)...)` (`Client.go:935`, `values.toList()`) is the same double copy (Q551 is a different case).
Emitter: `stdlib/src/kotlin/collections/Transforms.kt` (`Iterable.sortedBy` through `toList`). Size S.

### 6. `val` atomics and mutexes as separate heap objects
`server/Subscription.kt` (`val delivered = AtomicLong()`, `val max = AtomicLong()`), `Client.kt`, `Server.kt` `Stats`,
`Outbound.kt` `lock`.
As generated: `Delivered *atomic.Int64` + `&atomic.Int64{}` in the ctor. Per client at least 7 extra objects, per subscription 2.
Wanted: `Delivered atomic.Int64` in the struct (hand-written Go and nats-server do this).
Condition: a `val` of a class that is not a data or value class, initialised with a fresh `AtomicX()` / `Mutex()`; a use as a value
emits `&s.Delivered`. Counterexamples: initialised from a parameter or another object's atomic (shared), `copy()` of a data class,
a Go struct copy. `AtomicLong(initial)` needs a `Store` in the ctor. Keeping a reference keeps the owner alive (GC only).
Exported API changes its field type, so only for non-exported use or before beta. Emitter: `TypeMapper.kt` / `ClassCodegen.kt`.
Size M.

### 7. `withLock` closure
`server/Outbound.kt` `msg`, `Client.kt` `subscribe`, `Server.kt` `admit`, `subject/Sublist.kt` `match`.
17 of 40 lock sites are `m.Lock(); func() { defer m.Unlock(); ... }()` with a `_t2` result and `before := _t2`.
The captured variables stay on the stack (no "moved to heap" in `-m=2`), so the cost is the call: 3.9 ns (11 %) on the
per-delivery path `Outbound.Msg`.
Wanted: (a) block is the tail of the function: `m.Lock(); defer m.Unlock()` (already done in 20+ places); (b) block cannot panic:
`m.Lock(); ...; m.Unlock()`.
Counterexample for (b): any panic in the block (index, nil map, `!!`, user call). `runReader` recovers and then `close()` locks
again: without the defer this deadlocks. So (b) needs a strict "cannot panic" analysis (field reads, `len`, map read);
`Msg` itself calls appends and would need it to see through them. Emitter: the `try`/`finally` lowering
(`codegen/TryShapes.kt`). Size M (L for a useful (b)).

### 8. Loops where Go has the function
- `problems.joinToString("; ")` (`ServerOptions.kt:93`, `stream/Api` catch in `Streams.kt`): a 7 line `+=` loop (quadratic).
  Wanted `strings.Join(problems, "; ")` when the elements are String and there is no transform, prefix or limit.
- `rules.allow + rules.deny` (`Dsl.kt` `problems`), `queues[i].members + q.members` (`Sublist.kt` `collect`):
  `for _, x := range a { result = append(result, x) }` x2 after `make(.., len(a)+len(b))`. Wanted `append(append(result, a...), b...)`.
- `groupBy{}.filterValues{}.keys.sorted()` (4 sites, 3 in `Dsl.kt`): `rt.SortedKeys(rt.Keys(m))` builds a set and then sorts its keys.
  Wanted `rt.SortedKeys(m)` (it is generic over the value). Condition: the `keys` set is used only by `sorted()`.
Emitter: stdlib templates / `lower/CollectionChainFusion.kt`. Size S each.

### 9. Temporaries
- `config/Dsl.go` `Build`, `withFlags`: `_t5 := o.Host; _t6 := o.Port; ... o.Copy(_t5, _t6, ...)` of immutable `val`s, spilled because
  a later argument calls. Also `_t1 := c.name`, `_t1 := a.users; ...; *_t1 = append(*_t1, _t3)` (10 sites; the `*[]T` box is Q817).
  A read of a `val` field (no custom getter) of a non-null receiver that is itself stable cannot be changed by the call, so it
  may stay in place. Counterexample: `var` fields, and reads in a constructor before the `val` is assigned. The append target
  may be inlined, the appended value must stay a temporary.
- `_t1 := x.f; if _t1 != nil { _t2 := _t1; return f(_t2) }` (`Parser.Next`, `MatchCache.Match`, `RunningServer`, `NewClient`):
  bind the user name (or `_t1`) once. 40 `x := _tN` lines; some are user names (`sub := _t2`) that could be the first binding.
Size S/M.

### 10. Safe call compared with a Boolean
`server/Client.kt` `deliver`: `target.permissions?.subscribe?.deniesMessage(op.subject) == true` gives `var _t3 *..; var _t4 *bool;
rt.Ptr(..); rt.EqVal(_t4, true)` (10 lines). `subject/Sublist.kt` `remove`: `node.next?.remove(..) ?: false` and
`node.next?.isEmpty == true`.
Wanted: `_t1 = _t3 != nil && _t3.DeniesMessage(op.Subject())`.
Condition: `?.call() == true`, `!= false`, `?: false`, `?: true`: lower to `&&` / `||`, which keeps short-circuit order. Not when
the nullable result is stored. Size S.

### 11. Guard smart cast
`stream/Streams.kt` `committed`: `if (op !is Append) continue` gives `rt.Is[*Append](op)` and then `op.(*Append)` 6 times.
Wanted: `a, ok := op.(*Append); if !ok { continue }`. Condition: a stable `val`, guard ends in `return`/`continue`/`break`/`throw`.
Extends the comma-ok narrowing of Q101. Size S/M.

### 12. `any` / `none` / `firstOrNull`
`auth/Permissions.kt` `permits`, `Authenticator.kt` `authenticate`: `found := false; for .. { found = true; break }; _t1 = found`, and
`loop: for { for .. break loop } break }` around `firstOrNull` (`auth/Authenticator.go`). Wanted: `slices.ContainsFunc`, or in return
position `for .. { if p { return true } }; return false`. The shell is one labelled loop more than needed (Q611).
`ContainsFunc` with a capturing closure may be slower than the loop: not measured. Size S.

## Concurrency constructs
- `go { }`, `group`: `g.Go(func(){..})`, `defer g.Release()`, `g.Wait()`: fine. `defer func() { g.Release() }()` could be
  `defer g.Release()` (2 sites).
- `select`: at parity, including `onAfter` as `case <-time.After(d)`. One single-case `select { case <-gctx.Done(): }` could be
  `<-gctx.Done()`.
- `Chan<Unit>`: `chan struct{}`, `close`, non-blocking send: fine.
- Atomics: calls are direct; only the pointer fields (#6).
- `use` / `transaction`: `defer tx.Rollback()` in the function, or a closure when in a block: fine. No defer in a loop on a hot
  path (`deliver` has one closure with `defer rows.Close()` per run of rows, which is required). 2 `_ = result` of the last `exec`
  in a Unit block, with a useless `NonNil` check.
- `try` around one Go call: `accept` (value form) and `StopReading` use recover, not `if err != nil` (2 sites, cold; P-246 rules).

## Checked and fine
`ParseInt`-style loops and byte parser indexing (three-index slices for `view`), `rt.UnsafeString` map lookups (no allocation),
struct-tag JSON classes, generics of `Sublist[S]`, value class `ByteSize` as named `int64`, type switch for `when` over sealed
types, `clear`, `min`/`max`, `for range` over slices, escape of `withLock` captures.
Known and not repeated: NG-001 (`rt.Same`), NG-004 names, NG-016 (`rt.Ptr` of time.Time), NG-020 (`SplitAnyRunes`), Q779 and
relatives (`int(b) == int(13)`, `int(int8(int('c')))`, 14 sites), Q604, Q611 (zero values in ctors), Q817 (boxed lists).

## Not checked
`-d=ssa/check_bce`, Monitor.go and Consumer.go in detail, testkit and test files, an end-to-end server benchmark, the line savings
of #3 and #4 (estimates from the current member sizes), `gen/cmd`.

One line on the app's own Kotlin: `ClientPermissions.of` builds an empty `Permissions()` per CONNECT only to compare with it.
