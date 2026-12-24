# gokt-mqqt: smells in the generated Go (gokotlin 0.18.0-alpha)

Project `~/development/gokotlin/gokt-mqqt` (read only). Copies and harnesses in `~/.cache/sentinel/smells/mqtt/` (`w/` = copy of gen/,
`cls/` = line classifier, `dc/refs` = unused-declaration lister). Line counts = non-blank, non-comment, non-`//line`, tests excluded.
Paths below: `G` = `gen/mqqt`, `K` = `src/main/kotlin/mqqt`, `B` = `gokotlin/compiler/backend/src/main/kotlin/gokotlin/backend`.

## Allocations per message (reproduced)

In-process broker, raw TCP clients, 20000 messages after warm-up, MemStats + memprofilerate=1.

| scenario | measured | app design | compiler shape |
|---|---|---|---|
| pub QoS 0 | 4.00 | body, `Publish`, `Message` | `*TopicName` box (1) |
| pubsub QoS 0 | 5.00 | the above + outgoing `Publish` | `*TopicName` (1) |
| pubsub QoS 1 | 12.00 (about 11 without the harness's own one, = project's 11.02) | 2 bodies, 2 `Publish`, 2 `PubAck`, `Message`, `Outflight` | `*TopicName` (1), `*PacketId` in decode `K/codec/Codec.kt:65` and in `K/session/Session.kt:210` (2) |

## Ranking

| # | smell | count | kind | gain | id |
|---|---|---|---|---|---|
| 1 | `getOrPut` tests key presence, not null | stdlib; 9 sites in this project (all non-null V) | correctness (nullable V), speed | by reading source, not run; fix also saves 1 hash per hit | new |
| 2 | value-class constructor body `t := T(v); return t` pushes `TopicName.of` over Go's inline budget | 2 value-class ctors here, 1 alloc on every PUBLISH | allocations | measured: 4 -> 3 allocs/msg QoS 0 pub, 5 -> 4 pubsub | new (family Q601) |
| 3 | `return rt.Ptr(x)` inside a loop (`entries.firstOrNull`) always allocates | `ReasonCodeOf`, `PropertyIdOf` (per v5 property and v5 ack reason) | allocations | measured: 29 ns, 1 alloc -> 18 ns, 0 | new (family Q601) |
| 4 | `self` back-pointers and base plumbing in sealed hierarchies with no `self` reader | 35 `self` stores, 5 `selfOrPanic`, 4 empty `initX` | size of objects, lines | measured: 400 -> 368 B/msg pubsub QoS 0; `PubAck` 56 -> 24 B (class 64 -> 24) | new |
| 5 | `val x: MutableList = mutableListOf()` field is `*[]T` | `Properties` 2 per object; 27 `&[]T{}` sites | allocations | measured: `NewProperties` 3 allocs 95 ns -> 1 alloc 59 ns | Q817 (new data) |
| 6 | enum ctor argument naming a `const val` becomes a package var with an IIFE | 38 vars, 114 lines of codec | size, readability | readability only | new |
| 7 | `XValueOf` emitted for every enum, one `case` per entry | 10 functions, 0 callers; 243 lines of codec (9%) | size | about -210 lines | new |
| 8 | `_t1 := x.lock; _t1.Lock(); defer _t1.Unlock()` on a `val` | 57 of 57 lock sites | readability | -57 lines | new (family P-450) |
| 9 | `?.let` binds and box-then-unbox | 71 bind-then-nil-test, 48 `_t := *_t`, 46 `x := _tN`, 15 elvis through a second variable | readability | about -100 lines in codec, speed unchanged (not measured) | Q604 / Q611 (wider) |
| 10 | verbose data/value class members and repeated assertion | 6 `rt.Is[X]` + `.(X)`; 7 nullable `hashCode` fields of 8 lines | size | about -60 lines | new |
| 11 | private `inline` members whose calls are all inlined are still emitted | `Broker.hook`, `MemoryStore.session`, `Acl.decide` | dead code | -35 lines | new (P-450 / MQ-012 asked for it) |
| 12 | sealed subclass: 4-line ctor prologue and one `init()` each | 24 `init()` with `RegisterClassName`, 13 in `Sqlite.go` | size | about -70 lines in the store | new |

## Findings

### 1. `getOrPut` and a present null (wrong result; found by reading, not run)
`gokotlin/stdlib/src/kotlin/collections/MutableCollections.kt:114`: `if (!containsKey(key)) { this[key] = defaultValue() }; return getOrZero(key)`.
Kotlin treats a null value as absent. Repro:
```kotlin
fun main() {
    val m = mutableMapOf<String, Int?>("a" to null)
    println(m.getOrPut("a") { 1 })   // JVM: 1; expected from the source above: null
}
```
Emitted here (`G/topic/Trie.go:157`, `G/store/Sqlite.go:938`): `if _, ok := m[k]; !ok { m[k] = v }; x = m[k]` (2 hashes on a hit, 3 on a miss).
Wanted: for nullable V `this[key] ?: defaultValue().also { this[key] = it }` (the shape `putIfAbsent` got in P-395); for any V one comma-ok
lookup: `x, ok := m[k]; if !ok { x = v; m[k] = x }`. Condition: map and key evaluated once; for nullable V the test is `== nil`, never `ok`.
Keep the nil-map panic of P-455. Size S.

### 2. Value-class constructor costs an allocation
`K/topic/Topics.kt:16` `fun of(s: String): TopicName? = if (s.isValidTopicName()) TopicName(s) else null`.
`G/topic/Topics.go:24` `func newTopicName(value string) TopicName { t := TopicName(value); return t }`, `:76` `return rt.Ptr(newTopicName(s))`.
`-m=2`: `cannot inline TopicNameOf: cost 81 exceeds budget 80`, so the box escapes (`K/broker/Broker.kt:405`, every PUBLISH).
Wanted: `return TopicName(value)` in the constructor (cost 76, inlinable), better also `TopicName(s)` at call sites (cost 72): the box then
stays on the caller's stack. Measured with the call-site form: 4.00 -> 3.00 and 5.00 -> 4.00 allocs/msg.
Condition: one field and the constructor only stores it (no `init` block, no extra statements); counterexample: `init { require(..) }` must still run.
Also `NewPacketId` (`G/codec/Packets.go:17`). File: `B/codegen/ClassCodegen.kt:1069 valueConstructor`. Size S.
Not fixed by this: the `*PacketId` boxes (stored in the heap `Publish`), which need the representation of Q601.

### 3. Box inside a loop
`K/codec/Codes.kt` `entries.firstOrNull { it.code == code }` (and `K/codec/Properties.kt` `PropertyId.of`).
`G/codec/Codes.go:551`: `for _, it := range _t1 { if it.Code() == code { return rt.Ptr(it) } }; return nil`.
`rt.Ptr` is inlined, but an allocation inside a loop body escapes even when the caller only dereferences it.
Wanted (measured, hand edit): `var found ReasonCode; ok := false; for .. { found, ok = it, true; break }; if ok { return rt.Ptr(found) }; return nil`
(cost 43, 28.5-30 ns/1 alloc -> 18-19 ns/0 allocs, count=6). Condition: the returned value is copied into a local at the point of the return
(same evaluation order), `defer`/`finally` unchanged. Applies to any `return <T? boxing of value>` inside a loop of an inlinable function; only
pays when the function is inlined into a caller that does not keep the pointer. File: return of a nullable scalar in `B/lower/ReturnableBlocks.kt`
/ `B/IrToGo.kt` (not pinned down). Size S.

### 4. `self` links nobody reads
`K/codec/Packets.kt` `sealed class Packet`, `sealed class Ack`; `K/store/Sqlite.kt` `private sealed class Op`.
`G/codec/Packets.go`: `type PacketBase struct { self Packet }`, `InitPacket(p *PacketBase) {}` (empty), `selfOrPanic` (0 callers),
`SetPacketSelf` (0 callers); `NewPubAck` (`:619`) does `p.AckBase.self = p; p.PacketBase.self = p`.
Wanted: no `self` field, no `selfOrPanic`/`SetXSelf`, no empty `initX`; for `Op` just `type op interface{ isOp() }`.
Sizes: `Publish` 88 -> 72 B (class 96 -> 80), `PubAck` 56 -> 24 B (64 -> 24). Hand edit built, harness ran: 400 -> 368 B/msg QoS 0 pubsub.
Condition: sealed hierarchy and no member of the bases reads `self` (no abstract/open call through it, no default body, no `this` of the base).
Counterexample: `abstract class Base { fun f() = g(); abstract fun g() }`; also open exported classes a Go type may embed (P-41).
A sealed class cannot be subclassed outside its module, so the Go embedding case is not Kotlin API. File: `B/codegen/ClassCodegen.kt:550-570`. Size M.

### 5. `val` MutableList fields (Q817)
`K/codec/Properties.kt` `val user: MutableList<UserProperty> = mutableListOf()` -> `User *[]*UserProperty`, `p.User = &[]*UserProperty{}`
(`G/codec/Properties.go:626`). Wanted `User []*UserProperty`, `&p.User` where the reference is needed. Valid because the property is a `val`
initialised with a fresh list: `&p.User` has the same identity (Q817 assumed borrow rules are needed; taking the field's address keeps aliasing,
except `data class copy()`, which would split the list, and the public Go field type). Measured on the v5 property object, the path of every v5
PUBLISH with properties (twice with `forwarded()`). Size M.

### 6. Const enum arguments become IIFE package variables
`K/codec/Properties.kt` `PayloadFormat(0x01, PUBLISH or WILL)`, `Connect(CONNECT)`.
`G/codec/Properties.go:69`: `var propertyIdPayloadFormatPackets = func() int { return publish | will }()` (27 + 11 of these), then a table of the 27 names.
Wanted: `var propertyIdPackets = [...]int{publish | will, ...}`, as `propertyIdCode = [...]int{1, 2, ...}` already is.
Cause (likely, not proven by IR dump): `entryArgumentPure` (`B/codegen/ClassCodegen.kt:3008`) knows `IrConst` but not the read of a `const val`
that P-247 keeps as a name. Condition: `const val` and operators over constants without `/ %`; counterexample: a non-const `val` with effects
(P-355/P-359 stay). Also: `AUTH` prints as `aUTH` beside `connect`, `all` (cf. Q867). Size S.

### 7. `ValueOf`
`G/codec/Codes.go:395` `ReasonCodeValueOf`: 43 `case`s; 10 enums, 243 codec lines, 0 callers in program and tests.
Wanted: `func ReasonCodeValueOf(name string) ReasonCode { return ReasonCode(rt.EnumOrdinal(reasonCodeNames[:], name, "mqqt.codec.ReasonCode")) }`.
Behaviour identical (same exception text; linear compare against the name table, `valueOf` is not hot). Keep the function (public Go API);
omitting it when unused would be smaller still but changes exports. File: `B/codegen/ClassCodegen.kt:1142 declareEnum`. Size S.

### 8. Lock temporaries
`K/session/Session.kt` `lock.withLock { }` -> `G/session/Session.go:217` `_t1 := s.Lock; _t1.Lock(); defer _t1.Unlock()`.
Wanted `s.Lock.Lock(); defer s.Lock.Unlock()` (Go evaluates the deferred receiver at the `defer`). Condition: the receiver is a stable path
(P-450 `isStableField`: `val` fields of final classes, parameters, `val` locals). Counterexample: `var lock` reassigned in the body, non-deferred
`Unlock()` would hit the new mutex. File: `B/lower/ExpressionToStatementLowering.kt` / `InlinePhase` receiver binding. Size S.

### 9. `?.let` shapes
`K/codec/Properties.kt` `p.payloadFormat?.let { u8(0x01); u8(it) }` -> `_t1 := p.PayloadFormat; if _t1 != nil { _t2 := *_t1; ...; u8(_t2) }`
(`G/codec/Properties.go:1106`, 27 blocks); `contentType?.let { n += 3 + it.length }` likewise in `encodedSize` (`:894`), 16 binds project-wide are
used only by the nil test. `K/session/Message.kt` `expiresAt?.let { nowMillis >= it } ?: false` -> 10 lines with `_t2 = rt.Ptr(nowMillis >= _t3)`
then `if _t2 == nil {..}; return *_t2` (`G/session/Message.go:36`). `K/store/Sqlite.kt` `Qos.of(x) ?: Qos.AtMostOnce` and `?.toInt()` similar.
Wanted: `if p.PayloadFormat != nil { u8(1); u8(*p.PayloadFormat) }` (or `if v := ..; v != nil`), and `return m.ExpiresAt != nil && nowMillis >= *m.ExpiresAt`.
Condition: the source is a stable path (else one evaluation via `if v := ..`), and nothing in the block assigns it. Counterexample:
`x?.let { x = null; print(it) }`. File: `B/lower/InlinePhase` output + GoTidy. Size M.

### 10. Data / value class members
`G/codec/Packets.go:132`: each nullable field of `hashCode` is `_t1 := result*31; var _t2 int; if f == nil {_t2 = 0} else {..}; result = _t1 + _t2`
(Wanted `result *= 31; if f != nil { result += .. }`); `equals` is `if !rt.Is[*X](other) {..}; _t1 := other.(*X)` (wanted `o, ok := other.(*X)`;
`Is` -> assert only where `Is` is exactly the Go assertion); `PacketId.Equals` (`:43`) ends `if int(p) != int(_t1) { return false }; return true`
(wanted `return p == o`). `Copy/String/HashCode/Equals` are 186 codec lines (7%), mostly never called by the program; they are API, not dead. Size S.

### 11. Fully inlined private members stay
`K/broker/Broker.kt:307` `private inline fun hook`, `K/store/Store.kt:82`, `K/auth/Auth.kt:64`: emitted (`G/broker/Broker.go:785`,
`G/store/Store.go:151`, `G/auth/Auth.go:373`) with 0 callers. `inlineOnly` (`B/codegen/ClassCodegen.kt:2167`) only drops generic inline members.
Condition: private, no callable reference, not named by a default-argument helper or interface. Size S.

### 12. Sealed subclasses
`Sqlite.go`: per `Op` subclass `x := &T{}; x.opBase.self = x; initOp(&x.opBase); x.f = f; return x` plus its own `func init()`.
Wanted `return &OpX{f: f}` (after #4) and one `init()` per file for the class names. `IsExpired`-style names still print. Size S (with #4).

## Where the lines come from

Codec, 793 Kotlin -> 2598 Go (mochi 1611):

| construct | lines | decls | could go |
|---|---|---|---|
| user functions (decode, writePacket, property read/write/size, ByteCursor) | 1304 | 53 | about 100 (#9) |
| enum `ValueOf` | 243 | 7 (+3 in other packages) | about 210 (#7) |
| constructors | 187 | 21 | about 45 (#4) |
| data/value class `copy`/`toString`/`hashCode`/`equals` | 186 | 12 | about 50 (#10) |
| struct / interface / named types | 148 | 20 | |
| enum types + const blocks | 126 | 15 | |
| enum-argument IIFE vars | 114 | 38 | 114 (#6) |
| one-line getters, overrides, markers (`Type()` x15, `PacketId()/Reason()/Properties()` x4) | 81 | 27 | |
| sealed base plumbing | 42 | 12 | about 30 (#4) |
| `object` singletons (PingReq, PingResp: type, ctor, var, ClassInit, accessor) | 42 | 12 | |
| enum property accessors, `String()`, tables | 74 | 40 | |
| imports, consts, `init`, package | 51 | | |

"when over types", value classes, exceptions and default arguments are not size drivers: `when` is a plain type switch (`writePacket` adds one
alias `_t13 := p` and an inner switch), there are no default-argument bridges in the codec (defaults are filled at call sites), one exception type
(about 15 lines). Most of the gap to mochi is the sealed/enum/data members (about 900 lines) and Go's lack of a ternary (21 `else { _t = zero }`
project-wide, `if x {a} else {b}` as 5-6 lines in `writePacket`/`writePublish`).

Store, 422 Kotlin -> 1125 Go: user functions 666, constructors 176, types 146, `init()` 51, getters/markers 24, sealed base 14, rest 48.
The sealed `Op` (13 one-line Kotlin classes) is about 210 Go lines. `load()`: six inlined `db.forEachRow`, each a bare `{ rows := ..; func() {
defer rows.Close(); for rows.Next() {..}; rt.Check(rows.Err()) }() }` (correct: the IIFE scopes the `defer`; the outer braces and `rows_1..5`
renames could go if `rows` were declared inside it). SQL calls themselves are one line each (`rt.Must(stmt.Exec(..))`), good.

## Dead code (by `dc/refs`, filtering interface implementations by hand)

`selfOrPanic` (5), `SetXSelf`, all 10 `ValueOf`, `Broker.hook`, `MemoryStore.session`, `Acl.decide`, `Session_withSubscriptions` (public inline,
expected). Unused `equals`/`copy`/`toString` are API.

## Checked and fine
- `repeat`, `for` over lists, `substring`/views (`utf8`, `rest`, `binary`) are slices without copy; `unsafeString` works.
- `Route`, `Match`, `walk`, `Deliver`: no compiler allocation (match list reused, no closure escapes on the publish path without hooks).
- `PacketTypeOf`, `QosOf`, `RetainHandlingOf` are inlined and their boxes stay on the stack.
- `when` -> `switch`; `select` loops; string concatenation in generated `toString`.
- Cosmetic only, not ranked: `string('/')`/`string('$')` (23 sites), `rt.RecvOk` pair then `.First/.Second` (2), `time.Millisecond*0` (3),
  explicit zero stores in constructors (47, Q611), enum code tables where code == ordinal.

## Not checked
Bounds checks, v5 end to end (only object-level benchmarks), QoS 2, the store under load, config/auth/broker packages line by line, the SQLite
driver's allocations. No gokotlin build was run: the `getOrPut` repro and the cause of #6 need confirmation. Alloc harness ran with GOMAXPROCS=2;
ns figures are from a shared machine (allocs and bytes are exact).

One line on the app (not the compiler): a `Publish` per subscriber and a `PubAck` object per ack are design allocations that a hand-written Go broker avoids by encoding straight from the `Message`.
