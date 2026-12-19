# Out-parameter detection in gokt-bind (P-310 phase 1 spike)

Date: 2026-12-17. Ticket: [P-310](../../tickets/revisit_refine/P-310-pointer-syntax-design.md), phase 1. Prototype: `bind/internal/outparams/` (not wired into `gokt-bind`).

## Question

Which parameters of a bound Go function does Go write through, so that the stub can type them `GoOut` (owner decision 5) and the backend can report `GOKT-PTR001` when a value of a known value type is passed (`scan(id)` instead of `scan(id.ptr)`)? Three sources, in priority order: a curated standard library list, body analysis with write evidence, and `gokt.yaml` `bind.out` overrides. How much does it cost on a bind cache miss, and how often is it wrong?

## Result in one paragraph

Body analysis on SSA built from the syntax that `gokt-bind` already loads finds **26 of the 28** out-parameters of the public standard library (all 24 curated entries except the two of `net/rpc`, plus 4 the list did not have: `database/sql.ConvertAssign.dest` (new in Go 1.27) and `encoding/json/v2.Unmarshal` / `UnmarshalDecode` / `UnmarshalRead`). It finds the single out-parameter of genki's third-party dependencies (`coder/websocket/wsjson.Read.v`, through `json.Unmarshal`), with **0 false positives** over 234 standard library and 56 third-party `any` / `...any` candidates after four precision rules; without them there were 9 false positives in the public standard library. `fmt.Println`-style readers are excluded because reading by reflection is no evidence. The cost is **2 to 13 % of the existing bind cache miss** (median 3 to 55 ms per package against 0.3 to 2.6 s of `go/packages` loading), +2 to 6 % allocation, and nothing on a cache hit. **Recommendation: ship all three sources**: body analysis as the main source, the curated list for what a body cannot show (`net/rpc`, interface methods) and as the reviewed core, `bind.out` for the rest. Doc comments are not a usable signal (18 of 31 hinted parameters in the standard library are readers, 15 of 28 real out-parameters have no hint).

## Method

### Where it runs

`gokt-bind` loads with `NeedSyntax | NeedTypesInfo | NeedDeps` (`bind/internal/load/load.go`), so `go/packages` type-checks every package of the load graph from source. The prototype builds `golang.org/x/tools/go/ssa` from those trees (`ssautil.AllPackages`: package members only, no bodies) and builds the bodies of a package only when the analysis enters one of its functions. `go/ssa` is part of `golang.org/x/tools`, which `bind/` already requires: **no new dependency**. SSA was chosen over walking the ASTs because it gives def-use chains: `:=` vs `var`, parentheses, multiple assignment, a type switch (desugared into `TypeAssert` + `If`), `range`, phis of two paths, captured variables (heap cells) and variadic argument arrays all reduce to a few instruction kinds. The rule "tree, not text" holds: nothing reads Go source as text.

### Candidates

Every parameter of an exported function or of an exported method of an exported non-interface type (the members that `walk` writes into the bind JSON):

| Kind | Go type | Stub today | Root state |
|---|---|---|---|
| `any` | an empty interface: `any`, `interface{}`, a named empty interface (`driver.Value`), not a type parameter | `Any?` | the interface holds the caller's value |
| `...any` | variadic of the above | `vararg x: Any?` | the slice's elements hold the caller's values |
| `*T` | pointer to a basic type, a slice or a map (`*int`, `*string`, `*[]string`) | `Int?`, ... (P-107: `&x` of a `var`) | the caller's pointer; measured for owner decision 7 only |

Interface methods have no body and are not candidates of body analysis (curated / `bind.out` only).

### Evidence (body analysis)

The analysis tracks, per SSA value, what it holds relative to the caller's argument (`bind/internal/outparams/analysis.go`, type `state`): the interface itself, a pointer taken out of it by a type assertion, an address inside that pointee (`&p.f`, `&p[i]`), a `reflect.Value` of it before and after `Elem()`, its `reflect.Type`, its `Kind()`, a local cell (a captured or address-taken variable) holding any of these, the variadic slice and its elements. A parameter is an out-parameter when one of these is found:

| # | Evidence | Example |
|---|---|---|
| E1 | a store through a pointer that a type assertion took out of the argument (also into a field / element of its pointee) | `fmt` `scanOne`: `case *string: *v = s.convertString(verb)`; `database/sql` `convertAssignRows`: `case *string: *d = s` |
| E2 | a `reflect.Value` write (`Set`, `SetInt`, ..., `SetMapIndex`, `SetZero`, `Grow`, `Clear`, `reflect.Copy`) on a value reached from `reflect.ValueOf(arg)` **through at least one `Elem()` / `reflect.Indirect`** (then `Field`, `Index`, `Slice`, `Addr`, ...) | `encoding/xml` `unmarshal`: `v.Set(...)`, `errors.as`: `targetVal.Elem().Set(...)` |
| E3 | a pointer check: `reflect.ValueOf(arg).Kind()` or `reflect.TypeOf(arg).Kind()` compared with `reflect.Pointer`, where **every path** of the "not a pointer" branch ends in a `panic`, a call of a function that never returns, or a `return` of a non-nil `error` | `json` v2: `if va.Kind() != reflect.Pointer \|\| va.IsNil() { return ... }`; `fmt`: `if ptr.Kind() != reflect.Pointer { s.errorString(...) }` (`errorString` always panics); `errors.As`: `panic("errors: target must be a non-nil pointer")` |
| E4 | the argument passed on to a parameter that is an out-parameter by E1 to E4 (or curated / listed in `bind.out`), propagated through the static call graph to a fixpoint | `wsjson.Read(ctx, c, v)` -> `read` -> `json.Unmarshal(b, v)`; `fmt.Sscan` -> `Fscan` -> `(*ss).doScan` -> `scanOne` |

Every summary is keyed by function, parameter, the state the caller passes and the constant `bool` arguments of the call (precision rule R1 below). Summaries only grow and the state set is finite, so the global fixpoint (`engine.solve`) terminates; a cap of 100 rounds is a guard that is reported (`Stats.Converged`), never reached in any measurement (the whole standard library converges with 2,322 function analyses for 774 summaries). Recursion (`Even` / `Odd`), closures (a `MakeClosure` binding is the root of the closure's free variable), `go` / `defer`, generic functions (the generic body stands for an instance without a body) and method values are followed. Not followed, by design (a miss, never a false positive): calls through an interface method or a func value, assembly bodies, a value stored on the heap and read back elsewhere, `v.Interface()` of a reflect value. Package `reflect` and `internal/reflectlite` are modelled, not analysed.

### Precision rules (each removed real false positives)

| Rule | False positive it removed |
|---|---|
| R1: constant `bool` arguments are part of the summary key and prune the branches they decide | `xml.Marshal`, `MarshalIndent`, `Encoder.Encode`, `Encoder.EncodeElement`: `finfo.value(val, dontInitNilPointers)` only `Set`s when `shouldInitNilPointers` is true |
| R2: E3 only when the `Kind()` value is compared with `reflect.Pointer` and with no other kind constant (a `switch v.Kind()` dispatch is no demand for a pointer) | `text/template` and `html/template` `Template.Execute` / `ExecuteTemplate`: `switch receiver.Kind() { case Struct: ...; case Map: ...; case Pointer: ... }; s.errorf(...)` |
| R3: E1 does not follow a type assertion to a pointer to a **struct** (Kotlin holds a Go struct by its pointer anyway, and a mutating method is no out contract) | `x509.MarshalPKCS8PrivateKey(key any)`: `case *rsa.PrivateKey: k.Precompute()` |
| R4: a failing `return` of E3 must return an error that is non-nil by construction: `&T{...}` in an interface, a package variable (a sentinel), the result of a function that only returns such (`errors.New`), or a value behind a dominating `err != nil` test (`fmt.Errorf`); a field (`return enc.err`) may be nil | `gob.Encoder.Encode(e any)`: `if value.Kind() == reflect.Pointer && value.IsNil() { panic(...) }`, then the normal path ends in `return enc.err` |

A write into a slice that is passed by value (`reflect.ValueOf(x).Index(i).Set(...)`, `sort.Slice`) is no evidence: it needs no pointer (E2 requires an `Elem()` first).

### How `fmt.Println`-style readers are excluded

By construction: only writes and pointer demands are evidence. `fmt.Println(a ...any)` reaches `printValue(reflect.ValueOf(arg))`, which dereferences pointers (`f.Elem()`) to **read**; there is no `Set*`, no store through an asserted pointer, no failing "not a pointer" branch (`printArg` has no `case *T` stores). The same holds for `log.Printf`, `slog.Info(args ...any)`, `json.Marshal`, `bubbletea.Println`, `lipgloss.Sprintf`, `tree.Root(root any)`. A reader that dereferences first (`if rv.Kind() == reflect.Pointer { rv = rv.Elem() }`, the `Describe` test case) is no evidence either: E3 needs the non-pointer branch to fail. The prototype marks such parameters `opaque` when the value reaches a call it cannot follow (`fmt`'s `Formatter` / `Stringer` hooks), which is information only: the verdict needs evidence.

## The curated list (source 1)

`bind/internal/outparams/curated.go`, keyed like `bind.nonNull` (`<import path>.<Func>.<param>`, `<import path>.<Type>.<Method>.<param>`). "Pointer demanded" is E3 found by the body (relevant for how strict `GOKT-PTR001` is, open question 3).

| Entry | Body alone | Pointer demanded (E3) |
|---|---|---|
| `database/sql.Rows.Scan.dest`, `database/sql.Row.Scan.dest` | found (E1 in `convertAssignRows`, via `Rows.Scan`) | yes |
| `encoding/json.Unmarshal.v`, `encoding/json.Decoder.Decode.v` | found (E3 in `json/v2` `unmarshalDecode`; Go 1.26's v1 has the same check in `decodeState.unmarshal`) | yes |
| `encoding/xml.Unmarshal.v`, `encoding/xml.Decoder.Decode.v`, `encoding/xml.Decoder.DecodeElement.v` | found (E2, E3) | yes |
| `encoding/gob.Decoder.Decode.e` | found (E2 in `decAlloc`) | not proven: the check returns the field `dec.err` (R4) |
| `encoding/asn1.Unmarshal.val`, `encoding/asn1.UnmarshalWithParams.val` | found (E2) | yes |
| `encoding/binary.Read.data`, `encoding/binary.Decode.data` | found (E1 in `decodeFast`) | **no**: a slice by value is filled too |
| `errors.As.target` | found (E2, E3 through `reflectlite`) | yes |
| `fmt.Sscan`, `Sscanf`, `Sscanln`, `Fscan`, `Fscanf`, `Fscanln`, `Scan`, `Scanf`, `Scanln` `.a` | found (E1 in `scanOne`, E3) | yes |
| `net/rpc.Client.Call.reply`, `net/rpc.Client.Go.reply` | **missed**: stored in a `Call`, decoded in another goroutine through the `ClientCodec` interface | (n/a) |

To add to the list from this spike: `database/sql.ConvertAssign.dest` (Go 1.27) and the `encoding/json/v2` functions once that package is out of its experiment.

## Results per library

Body analysis alone (`-body-only`: the curated list is not used as evidence inside bodies), Go 1.27.5, genki's pinned versions plus huh v2.0.3 (in the ticket's list, not in genki's go.mod). "Found / missed / FP" are against a manual review of every candidate (each line of the `-all` output was read against the source).

| Library (packages) | `any` / `...any` candidates | Out-parameters (truth) | Found by body | Missed | False positives | `*T` candidates (decision 7) |
|---|---|---|---|---|---|---|
| standard library, public packages (`std` minus `internal`, `vendor`) | 234 | 28 | 26 | 2 (`net/rpc` Call / Go reply) | 0 (9 before R1 to R4) | 57: 18 written (`flag` 16, `syscall` 2), 38 opaque (`sync/atomic` assembly 35, `syscall` 3), 1 read-only (`pkix.Name.FillFromRDNSequence.rdns`) |
| `charm.land/bubbletea/v2` | 6 (`Println`, `Printf`, `Send(msg)`, `Raw(r)`) | 0 | 0 | 0 | 0 | 0 |
| `charm.land/lipgloss/v2`, `/list`, `/tree`, `/table` | 18 (print helpers, list / tree items) | 0 | 0 | 0 | 0 | 0 |
| `charm.land/huh/v2` | 26 (9 `Update(msg)`, 17 `...Func(f, bindings any)`) | 0 written; the 17 `bindings` are read later through the pointer (see misses) | 0 | 0 by the definition, 17 by intent | 0 | 5, all **stored** (`Input.Value(*string)`, `Confirm.Value(*bool)`, `Text`, `FilePicker`, `MultiSelect.Value(*[]T)`); `Select[T].Value(*T)` is a type parameter, not classified |
| `github.com/moby/moby/client`, `api/types/container`, `api/pkg/stdcopy` | 0 (typed option structs) | 0 | 0 | 0 | 0 | 0 |
| `modernc.org/sqlite` | 2 (`SQLitePreUpdateData.New` / `Old(dest ...any)`) | 0 pointer out-parameters; both **replace the elements of the variadic slice** | 0 (reported as `fills-slice`) | 0 | 0 | 0 |
| `github.com/robfig/cron/v3` | 0 (`Logger.Info(msg, keysAndValues ...any)` is an interface method) | 0 | 0 | 0 | 0 | 0 |
| `github.com/coder/websocket`, `/wsjson` | 2 (`wsjson.Read.v`, `wsjson.Write.v`) | 1 | 1 (E4 through `json.Unmarshal`, pointer demanded) | 0 | 0 | 0 |
| `github.com/charmbracelet/ultraviolet`, `x/ansi`, `golang.org/x/term`, `x/crypto/argon2` | 2 (`SendEvent(e)`, `ITerm2(data)`) | 0 | 0 | 0 | 0 | 0 |

genki's dependencies hardly have out-parameters: their APIs are typed. The value of the feature is in the standard library (`json`, `sql`, `fmt` scanning, `errors.As`) and in thin wrappers of it (`wsjson.Read`), which only body analysis (or a hand-written override) finds.

### False positives before the precision rules (all public standard library)

The first run had 9 (R1: 4, R2: 4, R3: 1). R4 was added when a correct join of failing branches (two `if`s that meet before one `return err`) turned `gob.Encoder.Encode` into a tenth.

```go
// encoding/xml (R1): the write is behind a flag that marshal passes as false
fv := finfo.value(val, dontInitNilPointers)
func (finfo *fieldInfo) value(v reflect.Value, shouldInitNilPointers bool) reflect.Value {
    ...
    if !shouldInitNilPointers { return reflect.Value{} }
    v.Set(reflect.New(v.Type().Elem()))

// text/template (R2): a kind dispatch whose fall-through fails
switch receiver.Kind() {
case reflect.Struct: ...
case reflect.Map: ...
case reflect.Pointer: ...
}
s.errorf("can't evaluate field %s in type %s", fieldName, typ)

// crypto/x509 (R3): a mutating method of a struct, not an out contract
case *rsa.PrivateKey:
    k.Precompute()
```

No false positive is left in any measured package. The remaining imprecision is path insensitivity (a write under a condition that a caller never meets and that is not a constant `bool` argument); the public standard library has no such case.

### Misses and other categories

```go
// net/rpc (missed, curated): the reply escapes into a struct, another goroutine decodes it through an interface
call.Reply = reply                                  // Client.Go
err = client.codec.ReadResponseBody(call.Reply)     // Client.input, ClientCodec is an interface

// charm.land/huh/v2 (not an out-parameter, but needs a pointer): Go keeps the value and hashes it later
func (i *Input) TitleFunc(f func() string, bindings any) *Input {
    i.title.bindings = bindings                     // "re-evaluated when the binding changes"
// Kotlin `titleFunc({ ... }, country)` passes a copy, the title never changes; `country.ptr` is right.

// modernc.org/sqlite (fills-slice): the elements of the caller's slice are replaced, no pointer involved
func (d *SQLitePreUpdateData) row(dest []any, new bool) error {
    ...
    err = convertAssign(&dest[i], val)              // `row := make([]any, n); data.New(row...)` then reads row[0]
```

Interface methods with `any` parameters (`rpc.ClientCodec.ReadResponseBody(any)`, `cron.Logger.Info(..., ...any)`, `sql.Scanner.Scan(src any)`) have no body; they are curated or `bind.out` only. Generic `*T` parameters (`huh.Select[T].Value(*T)`) are not candidates of the `*T` study.

### Doc comments (candidates for `bind.out`, never a verdict)

Doc hint = the function's doc matches `pointer|pointed to|points to`. Public standard library: 31 `any` parameters have a hint, only 13 of them are out-parameters (18 readers: `json.Marshal`, `binary.Write`, `binary.Size`, `gob.Encoder.Encode`, `reflect.DeepEqual`, `runtime.SetFinalizer`, `context.WithValue`, ...); 15 of the 28 out-parameters have no hint (`fmt.Sscan`, `Row.Scan`, ...). The hint is printed by the driver to review misses; it decides nothing.

## Cost on a bind cache miss

`gokt-bind` already pays load + walk on a miss; the analysis adds SSA creation + analysis (with the bodies it builds). Median of 3 runs, one process per package (`measure.sh` below), ms. **The machine was busy** (load average 8 to 10 on 16 cores, other builds running): the figures are indicative; re-measure on an idle machine with the commands below. The table was taken before rule R4 and the join fix of the failing-path check; a re-check of `encoding/json`, `fmt`, `wsjson` and `huh` afterwards gave the same figures (analyse 45 to 67, 29 to 31, 36, 19 to 20 ms).

| Package | load | walk | ssa create | analyse | bodies built (packages) | added to load + walk |
|---|---|---|---|---|---|---|
| `charm.land/bubbletea/v2` | 722 | 35 | 16 | 17 | 3 | 4 % |
| `charm.land/lipgloss/v2` | 610 | 3 | 12 | 16 | 3 | 5 % |
| `charm.land/lipgloss/v2/table` | 700 | 1 | 18 | 3 | 1 | 3 % |
| `charm.land/lipgloss/v2/list` | 597 | 0 | 15 | 9 | 4 | 4 % |
| `charm.land/lipgloss/v2/tree` | 622 | 1 | 17 | 12 | 3 | 5 % |
| `charm.land/huh/v2` | 707 | 3 | 13 | 21 | 6 | 5 % |
| `github.com/moby/moby/client` | 789 | 83 | 16 | 11 | 1 | 3 % |
| `github.com/moby/moby/api/pkg/stdcopy` | 343 | 0 | 5 | 0 | 1 | 1 % |
| `github.com/moby/moby/api/types/container` | 413 | 1 | 9 | 1 | 1 | 2 % |
| `modernc.org/sqlite` | 2515 | 97 | 37 | 18 | 1 | 2 % |
| `github.com/robfig/cron/v3` | 373 | 5 | 7 | 2 | 1 | 2 % |
| `github.com/coder/websocket` | 717 | 2 | 13 | 6 | 1 | 3 % |
| `github.com/coder/websocket/wsjson` | 801 | 0 | 11 | 37 | 6 | 6 % |
| `github.com/charmbracelet/ultraviolet` | 552 | 48 | 12 | 21 | 1 | 6 % |
| `github.com/charmbracelet/x/ansi` | 449 | 3 | 9 | 19 | 3 | 6 % |
| `golang.org/x/term` | 424 | 6 | 11 | 3 | 1 | 3 % |
| `golang.org/x/crypto/argon2` | 382 | 0 | 6 | 1 | 1 | 2 % |
| `encoding/json` | 454 | 1 | 8 | 49 | 5 | 13 % |
| `encoding/xml` | 404 | 7 | 7 | 28 | 3 | 9 % |
| `encoding/gob` | 384 | 2 | 7 | 27 | 4 | 9 % |
| `database/sql` | 419 | 5 | 8 | 19 | 5 | 6 % |
| `fmt` | 378 | 2 | 7 | 30 | 3 | 10 % |
| `encoding/binary` | 334 | 1 | 5 | 4 | 1 | 3 % |
| `encoding/asn1` | 397 | 2 | 8 | 25 | 2 | 8 % |
| `errors` | 280 | 0 | 3 | 1 | 1 | 1 % |
| `net/rpc` | 754 | 2 | 12 | 2 | 1 | 2 % |
| `flag` | 382 | 3 | 6 | 2 | 1 | 2 % |
| `net/http` | 713 | 17 | 31 | 30 | 1 | 8 % |

One run over many packages shares the program and the summaries, which is how `gokt-bind` binds all misses of a build in one process: the 17 third-party packages together cost load 2.8 to 3.4 s, walk 0.3 s, SSA creation 0.04 to 0.09 s, analysis 0.19 to 0.22 s; the **whole standard library** (`std`, 384 packages with bodies built) load 1.1 to 1.2 s, walk 0.23 s, SSA creation 0.02 to 0.07 s, analysis 1.1 to 1.3 s. Allocation added (`TotalAlloc`): `modernc.org/sqlite` 31 MB on 1,263 MB, `moby/client` 21 on 650, `bubbletea` 22 on 519, `encoding/json` 25 on 242, all of `std` 566 on 941. The result goes into the bind JSON, which the bind cache keys by `go.mod` and the binder: a cache hit costs nothing new, and a dependency version change (which can change a wrapper's verdict through E4) is a miss anyway.

## Recommendation

1. **Ship body analysis** (source 2) inside `gokt-bind`, recording the verdict in the bind JSON: it finds what a list cannot (`wsjson.Read`, `sql.ConvertAssign`, `json/v2`, any project's own wrapper of `json.Unmarshal` or `Rows.Scan`), it costs a few percent of a cache miss, and with R1 to R4 it had no false positive on 290 candidates. It must be conservative in the direction it already is: no evidence, no `GoOut`.
2. **Ship the curated list** (source 1) in the binder, as seeds of E4 and as the verdict where the body cannot show it (`net/rpc`, interface methods). It doubles as the regression test of body analysis (`TestStdlib`: every curated entry except `net/rpc` must be found by the body alone).
3. **Ship `bind.out`** (source 3) in the stub generator, for misses (huh's `bindings`, an interface method of a library) and to remove a false positive.
4. **Do not use doc comments** for the verdict.
5. Record the evidence in the JSON (`"out": "body"`, `"outEvidence"` optional): a wrong verdict can then be explained in the diagnostic and in an issue.

## Proposed `bind.out` format

```yaml
bind:
  # Go parameters that Go writes through (out-parameters): their stub type is GoOut, and a value of a known value type
  # passed to them is GOKT-PTR001 (P-310). gokt-bind finds most of them itself; list the ones it misses.
  # A leading "-" removes one that gokt-bind found.
  out:
    - charm.land/huh/v2.Input.TitleFunc.bindings      # <import path>.<Type>.<Method>.<param>
    - net/rpc.ClientCodec.ReadResponseBody.#0         # an unnamed parameter by its 0-based position
    - -example.com/lib.Fill.v                         # remove
```

- Keys as `bind.nonNull`: `<import path>.<Func>.<param>`, `<import path>.<Type>.<Method>.<param>`; the parameter by name, or `#<index>` (0-based, receiver not counted) when it has no name. A variadic parameter by its name (`database/sql.Rows.Scan.dest`).
- A key that names nothing bound, or a parameter that is not `any` / `...any`, is a warning (`gokt: bind.out: 'x' ... (ignored)`), like `bind.nonNull`; the lists of the project's gokotlin libraries (`dependencies:`) are added.
- Applied by the stub generator after the binder, so it does not change the bind cache key; a listed parameter is not propagated into other packages' verdicts (that would make the cache key depend on the project).
- An interface method entry applies to the interface member and to the members of the bound types that implement it, as `bind.nonNull` does since P-315 (open question 6).
- Bind JSON (schema v1, additive): `Param.out` (`"curated" | "body"`, omitted when not out), optionally `Param.outEvidence`; `BindingCache.DATA_REVISION` (`launcher/src/main/kotlin/Binding.kt`) is bumped so that old entries are rebound.

## Open design questions for the ADR

1. **Owner decision 7 (P-107, implicit `&x` for `*T` parameters).** Data from this spike: of the `*T`-of-a-value-type parameters in the measured APIs, every one is written or stored for a later write (`flag.IntVar` and friends 16, `syscall` 2, huh `Value` 5), except one read-only (`pkix.Name.FillFromRDNSequence(rdns *RDNSequence)`, a pointer to a slice for speed) and the opaque `sync/atomic` read-modify-writes. So a `*T` parameter is an out-parameter in practice, and under P-107 every such call is the invisible write that decision 1 rejects (`fs.uintVar(port, ...)`). Options: (a) keep P-107 as it is; (b) require `x.ptr` there too, which changes the stub type of `*string` from `String?` (a nullable value is the pointer) to something that takes a `Ptr<String>` and still takes a `String?` value (no union type in Kotlin: an alias `@GoPtrParam String?` checked by gokotlin, like `GoOut`); (c) accept both, warn on the bare `var` with the fix `x.ptr`, then (b). The spike's data favours (c) then (b) for consistency; the stub type change is the cost to weigh.
2. Where the verdict lives: in the bind JSON (`Param.out`) as proposed, versus computed in the stub generator from a separate file. The JSON keeps one cache.
3. **How strict `GOKT-PTR001` is per evidence.** E3 ("a pointer is demanded") is a guaranteed run-time error for a value, so an error is right. E1 / E2 alone (`encoding/binary.Read`) also accept a slice by value: a `List` argument must not be an error there. Proposal: the JSON carries `pointerRequired`, the diagnostic is an error for a known value type when it is set and for the primitives / `String` always (a primitive is never filled by value), and a `List` / `Map` / `Set` argument is only an error with `pointerRequired`.
4. The curated list in the binder (Go, seeds E4, part of the binder identity) or in the stub generator next to `NON_NULL_DEFAULTS` (Kotlin, one place for built-in knowledge). The spike used the binder; body analysis alone finds all entries but `net/rpc`, so the choice matters little for propagation.
5. Removal syntax in `bind.out`: `-key` in the same list (prototype) or a separate `bind.notOut`.
6. Interface methods: should a `bind.out` entry on an interface method mark the implementations too (as `bind.nonNull` does), and may the curated list name interface methods?
7. **Values Go keeps and reads later through the pointer** (huh's 17 `bindings`): not out-parameters by the write rule, yet a Kotlin value there is silently wrong (a stale copy). `GoOut` with a KDoc "Go writes into or keeps a pointer to this argument", or a second marker, or `bind.out` only?
8. **Variadic slices that Go fills** (`modernc.org/sqlite` `New` / `Old`, also the `text/template` escapers, which overwrite their own arguments harmlessly): a spread of a Kotlin array into a Go function is not cloned (dialect: "a function without a body in the program is not cloned for"), so `data.new(*row)` works as in Go but differs from Kotlin's copy semantics. Keep, document, or use the `fills-slice` verdict?
9. Robustness in `gokt-bind`: recover from a panic of the SSA builder per package (verdict "unknown", never a failed bind), and a budget on analyses per package (the largest measured run, all of `std`, needed 2,322).
10. Go version dependence: the path of `json.Unmarshal` differs between Go 1.26 (v1 decoder) and 1.27 (v2 under the default `jsonv2` experiment); both have the pointer check. Bind JSON is per Go minor already (`goVersion`, golden sets per minor); this spike ran on Go 1.27.5 only (no 1.26 toolchain installed).

## Reproduce

Prototype and tests: `bind/internal/outparams/` (`analysis.go` the engine, `outparams.go` the candidates and verdicts, `curated.go` the list, `outparams_test.go`), test cases in `bind/testdata/gomod/outparams/outparams.go`, the measurement driver `bind/internal/outparams/cmd/outparams`.

```bash
cd bind && go vet ./... && go test ./...          # TestSynthetic, TestPointerParams, TestOverrides, TestStdlib

# the driver
mkdir -p /tmp/p310 && go build -o /tmp/p310/outparams ./internal/outparams/cmd/outparams
/tmp/p310/outparams -body-only -all std > /tmp/p310/std.txt          # every std candidate with its verdict and evidence

# scratch module with genki's pins (not inside genki) plus huh
mkdir -p /tmp/p310/scratch && cd /tmp/p310/scratch
sed 's#^module .*#module example.com/p310scratch#' ~/development/gokotlin/genki/go.mod > go.mod
cp ~/development/gokotlin/genki/go.sum .
cat > deps.go <<'EOF'
package p310scratch

import (
	_ "charm.land/bubbletea/v2"
	_ "charm.land/huh/v2"
	_ "charm.land/lipgloss/v2"
	_ "charm.land/lipgloss/v2/table"
	_ "github.com/charmbracelet/ultraviolet"
	_ "github.com/charmbracelet/x/ansi"
	_ "github.com/coder/websocket"
	_ "github.com/coder/websocket/wsjson"
	_ "github.com/moby/moby/api/pkg/stdcopy"
	_ "github.com/moby/moby/api/types/container"
	_ "github.com/moby/moby/client"
	_ "github.com/robfig/cron/v3"
	_ "golang.org/x/crypto/argon2"
	_ "golang.org/x/term"
	_ "modernc.org/sqlite"
)
EOF
GOWORK=off GOFLAGS=-mod=mod go get charm.land/huh/v2@v2.0.3 && GOWORK=off go mod tidy
GOWORK=off /tmp/p310/outparams -dir . -body-only -all \
  charm.land/bubbletea/v2 charm.land/lipgloss/v2 charm.land/lipgloss/v2/table charm.land/lipgloss/v2/list \
  charm.land/lipgloss/v2/tree charm.land/huh/v2 github.com/moby/moby/client github.com/moby/moby/api/pkg/stdcopy \
  github.com/moby/moby/api/types/container modernc.org/sqlite github.com/robfig/cron/v3 github.com/coder/websocket \
  github.com/coder/websocket/wsjson github.com/charmbracelet/ultraviolet github.com/charmbracelet/x/ansi \
  golang.org/x/term golang.org/x/crypto/argon2
```

Timings per package (run on an **idle machine**; the table above was measured under load):

```bash
cat > /tmp/p310/measure.sh <<'EOF'
#!/usr/bin/env bash
# usage: measure.sh <driver> <module dir> <file with one package per line> [runs]
set -euo pipefail
bin=$1; dir=$2; list=$3; runs=${4:-3}
while read -r p; do
  [ -z "$p" ] && continue
  for r in $(seq "$runs"); do
    GOWORK=off "$bin" -dir "$dir" "$p" | grep -E '^# (timing|allocated)' | sed "s|^|$p |"
  done
done < "$list"
EOF
chmod +x /tmp/p310/measure.sh
printf '%s\n' charm.land/bubbletea/v2 charm.land/lipgloss/v2 charm.land/huh/v2 github.com/moby/moby/client \
  modernc.org/sqlite github.com/robfig/cron/v3 github.com/coder/websocket/wsjson > /tmp/p310/libs.txt
printf '%s\n' encoding/json encoding/xml encoding/gob database/sql fmt encoding/binary encoding/asn1 errors net/rpc flag net/http > /tmp/p310/std.txt
/tmp/p310/measure.sh /tmp/p310/outparams /tmp/p310/scratch /tmp/p310/libs.txt 5
/tmp/p310/measure.sh /tmp/p310/outparams /tmp/p310/scratch /tmp/p310/std.txt 5
```

## Keep or delete the prototype

Keep `bind/internal/outparams/` (without `cmd/`) until phase 2: it is the code that phase 2 wires into `walk` (`Param.out`), with its tests. The driver `cmd/outparams` is a measurement tool; delete it in phase 2 or keep it as a developer tool. If the owner says no-go for body analysis, delete the package and the test package `bind/testdata/gomod/outparams`, and keep only the curated list (it moves next to `NON_NULL_DEFAULTS`).
