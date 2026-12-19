# P-310 · Pointers: explicit `x.ptr` on known types, typed Go out-parameters (`GoOut`), coded diagnostics, IDE folding

| Field | Value |
|---|---|
| Stage / WP | interop ergonomics, owner design decisions 2026-12-14 |
| Depends on | P-309 (done) |
| Route | research (spike) -> major (compiler, binder) + scout (IntelliJ plugin) |
| Spec | docs/dialect.md "Interop intrinsics (S5-05)", ADR-0009 (P-107: `*T` parameters take `&x` of a `var` implicitly), docs/dialect.md "Go reflection: a known hazard" (P-311) |

## Goal
A reader without an IDE (a diff, a terminal, an AI agent) sees every place where Go writes into a Kotlin variable, and a missing pointer is a compile error that names the fix.

## Owner decisions (2026-12-14)
1. **Explicit, never implicit.** Out-parameters that expect a pointer take an explicit pointer at the call: `scan(id.ptr, agent.ptr, status.ptr)`. No implicit `&` for new cases: a Kotlin reader assumes a local passed to a function cannot change.
2. **`x.ptr`**, a compiler intrinsic extension property, the postfix form of `ptr(x)`: Go `&x`; the address of the receiver expression itself (`xs[1].ptr` is `&xs[1]`, `s.hits.ptr` is `&s.Hits`), so the P-309 copy problem cannot arise. Same addressability rules and diagnostics as `ptr(x)`.
   - **Only on known value types**, the types Go fills: the primitives (`Int`, `Long`, `Double`, `Boolean`, `Char`, `Byte`, `Short`, `Float`, unsigned), `String`, their nullable forms, `ByteArray`, read-only `List` / `Set` / `Map` (JSON targets), named Go number / slice types if cheap. **Not** on Go structs, Go interfaces, classes of the program, objects, functions: those are pointers in Go already.
   - A member named `ptr` wins over the extension (Kotlin rule); none of the known types has one. Document it.
3. **`ptr(x)` stays** with its meaning; both forms are equivalent.
4. **IDE folding for both**: the IntelliJ plugin folds `ptr(x)` and `x.ptr` to `&x` (a `FoldingBuilder` for Kotlin files; the click expands; collapsed by default, a setting to turn it off).
5. **Typed out-parameters.** A Go parameter that Go writes through gets the stub type `GoOut` instead of `Any?`: `typealias GoOut = @GoOutParam Any?` (KDoc: "Go writes into this argument: pass `x.ptr` / `ptr(x)`, a Go struct, or an object of a class"). The alias keeps every correct call valid (Go structs, classes implementing `sql.Scanner`, `unmarshal(b, user)`); the check is gokotlin's (backend + IDE inspection), the type name documents it in the signature, in the stubs as plain text and in completion.
6. **Diagnostics with a stable code, the reason and the fix** (for humans and agents; codes listed in `reference/agents.mdx`):
   - error `GOKT-PTR001`: a `GoOut` argument that is a value of a known value type (`scan(id)`): "rows.scan writes into its arguments (Go out-parameter 'dest'): 'id' would be passed by value and stay 0. Write id.ptr."
   - warning `GOKT-PTR002`: `ptr(x)` / `x.ptr` of a `val`: "Go may write through this pointer; 'x' is a val."
   - warning `GOKT-PTR003`: `ptr(s)` of a Go struct or a class object: "'s' is already a pointer in Go (*T); ptr(s) passes **T. Pass s."
   - the existing "not addressable" error gets the why ("Go can only take the address of a variable, a field or an element") and a code.
   - P-309's escape warning gets a code.
7. **P-107 (implicit `&` for `*T` parameters) is a separate decision** inside this ticket: keep, or accept / require `x.ptr` there too for consistency. Propose in the ADR, owner decides.

## Phases
1. **Spike (first, report before implementing):** out-parameter detection in the binder (`bind/`, Go), measured on genki's dependencies (moby `client`, bubbletea, lipgloss, huh, modernc sqlite / database/sql drivers, robfig/cron) and the standard library. Three sources, in this priority:
   1. a curated list (standard library: `encoding/json`, `encoding/xml`, `encoding/gob` `Unmarshal` / `Decode`, `database/sql` `Rows.Scan` / `Row.Scan`, `fmt.Sscan*` / `Fscan*`, `encoding/binary.Read`, ...);
   2. body analysis on the ASTs the binder already loads (`bind/internal/load/load.go`: `NeedSyntax | NeedTypesInfo | NeedDeps`): a parameter `p any` is an out-parameter only with **write evidence**: `reflect.ValueOf(p).Elem().Set…` (or equivalent), an error / panic when `p` is not a pointer, or `p` passed on to a known out-parameter; propagated through the call graph to a fixpoint. `fmt.Println(a ...any)` reads by reflection but never writes: not an out-parameter;
   3. `gokt.yaml` `bind.out: [module/pkg.Func.param, pkg.Type.Method.param]` (like `bind.nonNull`).
   Doc comments ("pointed to by v") are only listed as candidates for 3, never decide alone. Report: time per package on a bind cache miss (the result goes into the bind cache, keyed by module version, so a cache hit costs nothing new), found / missed / false positives per library, examples.
2. ADR (pointers and out-parameters), owner decision on item 7, then implementation:
   - binder + stub generator (`launcher/src/main/kotlin/StubGen.kt`, `StubTypes.kt`; `gokt/` via `launcherSync`): `GoOut` parameters;
   - stdlib: `GoOut`, `@GoOutParam`, the `x.ptr` intrinsic extensions (`stdlib/src/gokotlin/Interop.kt`);
   - backend: `x.ptr` lowering (shares `ptr`'s addressability path in `IrToGo`), the coded diagnostics;
   - IntelliJ plugin (`intellij-plugin/`): folding for both forms, an inspection mirroring `GOKT-PTR001..003` with quick fixes "add .ptr", "make var", "remove ptr";
   - the stdlib DSLs and docs examples switch to `x.ptr` where it reads better.
3. Docs: `docs/dialect.md`, docs site `interop/pointers.mdx`, `reference/agents.mdx` (diagnostic codes), `decisions/`.

## Rejected (2026-12-14; add to the CHANGELOG won't-fix list when the ADR is written)
- `&x` as a unary operator: `&` is not a Kotlin token; the overloadable unary operators are `+ - ! ++ --`; the error comes from the Kotlin lexer of the embedded compiler and of the IntelliJ Kotlin plugin.
- `+x` via `unaryPlus`: members of `Int` / `Long` / `Double` win over an extension, so `+id` would stay a number for primitives and be a pointer for `String`.
- Property delegation `var x by ...`: changes the storage (a box in Go), not the call site; `scan(x)` still passes `getValue()`.
- A user-written postfix property (`` val <T> T.`$`: Ptr<T> get() = ptr(this) ``): wrong without P-309, backticks at every use.
- Implicit `&` for out-parameters: invisible without an IDE.
- A strict marker type `GoPointer` for out-parameters: rejects correct calls with classes of the program unless a compiler plugin is loaded, which IntelliJ does not do for third-party plugins by default.

## Acceptance criteria
- [ ] spike report in `docs/research/` with the numbers and the per-library table; owner go/no-go for body analysis
- [ ] ADR accepted; item 7 decided
- [ ] goldens: `x.ptr` on each known type (Go `&x`, `&xs[1]`, `&s.Hits`), `x.ptr` on a Go struct / class rejected by the type checker (no extension), `GOKT-PTR001..003` diagnostics, `GoOut` in a stub (`Rows.Scan`, `json.Unmarshal`) with a Go struct, a `sql.Scanner` class and `ptr` arguments accepted
- [ ] IntelliJ plugin: folding and inspection tests
- [ ] the `sql_dsl` / `json_dsl` goldens and docs examples use the new form where chosen
- [ ] Definition of Done (CLAUDE.md) satisfied

## Added from P-313 (RW-10, 2026-12-15)
Two spellings of an out-parameter, and the wrong one compiles: a `*T` parameter takes the bare `var` (`fs.uintVar(port, ...)`; `ptr(port)` is a type mismatch), a `vararg Any?` takes `ptr(n)`, and a bare `var` there compiles and fails at run time:
```kotlin
var n = 0L
sscanf("5", "%d", n)         // GoError: type not a pointer: int64   (n stays 0)
```
Wanted: a warning for a `var` of a value type given to the `...any` of `Sscan*` / `Scan*` / `Unmarshal`, as part of this ticket's out-parameter work (gokt-realword, `../gokotlin/gokt-realword`).

## Spike result (phase 1, 2026-12-17)

Report: [docs/research/2026-12-out-parameter-detection.md](../../docs/research/2026-12-out-parameter-detection.md). Prototype (not wired into `gokt-bind`): `bind/internal/outparams/` with tests (`TestSynthetic`, `TestPointerParams`, `TestOverrides`, `TestStdlib`; cases in `bind/testdata/gomod/outparams/`) and the measurement driver `bind/internal/outparams/cmd/outparams`. No compiler, stdlib or stub generator change.

- **Method.** SSA (`golang.org/x/tools/go/ssa`, already a dependency through x/tools) built from the syntax `gokt-bind` loads, bodies built on demand; write evidence = a store through a pointer taken out of the argument by a type assertion, a `reflect` `Set*` below an `Elem()`, or a "not a pointer" branch that always errors / panics, propagated through the static call graph to a fixpoint. Four precision rules (constant-`bool` branch pruning, no kind dispatch as a pointer check, no struct mutation, a failing return must be a non-nil error by construction) removed all false positives (9 in the first run).
- **Found / missed / false positives.** Public standard library: 234 `any` / `...any` candidates, 28 out-parameters, body analysis finds 26 (all curated entries but `net/rpc` `Client.Call` / `Go` `reply`; plus `database/sql.ConvertAssign.dest` and `encoding/json/v2.Unmarshal*` that the list lacked), 0 false positives. genki's dependencies (bubbletea, lipgloss, huh, moby client / api, modernc sqlite, robfig/cron, coder/websocket, ultraviolet, x/ansi, x/term, x/crypto/argon2): 56 candidates, 1 out-parameter (`wsjson.Read.v`, found through `json.Unmarshal`), 0 false positives, 0 misses by the write rule; huh's 17 `bindings` parameters need a pointer without a write (Q857), sqlite's `New` / `Old` fill the variadic slice itself (Q858). `fmt.Println`-style readers are excluded because reading by reflection is no evidence. Doc comments are no signal (18 of 31 hinted standard library parameters are readers).
- **Cost on a bind cache miss.** +2 to 13 % of the existing load + walk per package (3 to 55 ms against 0.3 to 2.6 s), +2 to 6 % allocation; the whole standard library in one run 1.1 to 1.3 s of analysis; a cache hit costs nothing. Measured on a busy machine (load average 8 to 10): indicative, the idle-machine commands are in the report.
- **Recommendation.** Ship all three sources: body analysis in the binder (verdict in the bind JSON, `Param.out`), the curated list as seeds and for what bodies cannot show, `bind.out` in the stub generator (format proposed in the report, `-key` removes). Owner go / no-go for body analysis pending.
- **Decision 7 data.** Every `*T`-of-a-value-type parameter measured is written or stored for a later write (`flag` 16, `syscall` 2, huh `Value` 5) except one read-only (`pkix.Name.FillFromRDNSequence`) and the opaque `sync/atomic` functions: under P-107 these are the invisible writes that decision 1 rejects. Options (a) keep, (b) require `x.ptr` (stub type change for `*T`), (c) accept both with a warning, then (b); the report lists the trade-off and nine more ADR questions.
- **Findings:** Q857..3 in `docs/open-questions.md`.
- **Verification:** `(cd bind && go vet ./... && go test ./...)` pass; `gofmt -l bind` empty.

The ticket stays in `tickets/tbd/`: phase 2 needs the ADR and the owner decisions (go / no-go for body analysis, item 7).
