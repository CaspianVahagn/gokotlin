# 08 · Workflow DSLs over the Go standard library (merged proposal)

Status: **design proposal for owner review**, 2026-12-13. This is one design merged from two inputs: the proposal of the planning agent ("A", handoff `docs/handoff/2026-12-13-stdlib-dsl-spec.md`) and the owner's second opinion ("B", kept verbatim in `docs/research/2026-12-13-stdlib-dsl-second-opinion.md`). Every idea where A and B differ, or which only one of them has, has a verdict (adopt / adapt / reject) in the table of its package section. Tickets so far: P-270 (X2, done), P-271 (X1, in progress), P-248 (X6, done); the DSL tickets follow the owner review (section 7). Probes: gokt v0.7.0-alpha, Go 1.27.5, scratch project (deleted), cited as `probe Pn` (list in 0.8). Claims that no probe covers are listed in 0.9 and checked by the ticket that needs them.

## Goal

Kotlin workflow DSLs over `database/sql`, `encoding/json`, `os` + `io/fs`, `log/slog`, `os/exec`, `testing` + `net/http/httptest`, in the style of `gokotlin.http` (ADR-0038) and `gokotlin.concurrent` (ADR-0039): compiler-shipped, all-inline, opt-in by import, emitting the Go a Go developer writes by hand. The raw Go API stays reachable next to every DSL.

## What changed vs. A

- **Transactions** keep A's block scope but use B's Go shape: `defer tx.Rollback()` right after `Begin` (Go idiom; `sql.ErrTxDone` after a commit is dropped) instead of a `done` flag. Since P-248, a transaction that ends the function is exactly that `defer` in the function (1.1).
- **Caller-scoped names are dropped** (`closeAtReturn`, `tempDirUntilReturn`, `testServerUntilReturn`; old Q-S2). P-248 turns a block at the function tail into a `defer` already, and tests get `t.Cleanup` / `t.TempDir()` (0.3).
- **One rule for cleanup errors**: cleanup that only releases (closing a reader, `Rows`, rollback, removing a temporary) drops its error like Go's `defer x.Close()`; a close that completes a write is checked (0.2). A's `queryAll` used `use { }`, whose Go is the heavy suppressed-exception shape (golden `use_tail`), not the `defer rows.Close()` A showed.
- **Names**: `queryFirst` / `queryFirstOrNull` (B's `queryOne` idea, Kotlin's `first()` vocabulary), `value.toJson()` as an extension (B), `Cmd.runExitCode()` instead of A's `exitCode()` (B: do not hide that a process runs), `mkdirAll(path)` with a default mode (B's directory creation, Go's name), `inheritIO()` (B).
- **httptest is its own package**, `gokotlin.httptest` (B's split, A's naming rule), so it ships without the compiler work that `gokotlin.testing` needs. B's `t.Cleanup`-registered test server becomes `t.testServer(handler)` in phase 2.
- **Rejected from B**, each with its reason in the package table: an assertion library (`expect(x).toBe(y)`), top-level `test("name") { }`, by-name column access (`row.long("id")`), `"key" to value` pairs for slog, `fromJson<T>()` for classes, builder-style blocks that need a class (walk builder, `directory { }`, `logger { json { } }`, `environment { }`, `app.request { }`), new enums (`LogLevel`, `Isolation`, `SystemOutput`), `moveFile`, `delete`, implicit `ctx`, topic package names (`logging`, `process`).
- **Dropped from A**: JSON tree helpers (no user; not planned) and 19 of A's 21 owner questions, which the merge answers (list at the end). Three questions are open: two of A's (renumbered OQ1, OQ2) and one new (OQ3).
- **Prerequisites updated**: X2 is done (P-270), X6 is done (P-248) with a rest in P-272, the X4 entries are one ticket instead of one per package.

## 0. Shared principles

### 0.1 Vehicle and package names

```mermaid
flowchart LR
  Src["user source: import gokotlin.sql.*"] --> Scan["ExtSources.usedBy (ADR-0038 #2)"]
  Scan --> Hdr["header // gokt-ext-go: database/sql context"]
  Hdr --> Bind["bind those Go packages"]
  Bind --> Stubs[("stubs + stdlib/ext/sql/Sql.kt")]
  Stubs --> FE["frontend: analysed with the program"]
  FE --> Inl["inline bodies spliced at the call"]
  Inl --> Go["plain Go calls, no Go of the extension itself"]
  Raw["import go.database.sql.* without the DSL"] --> Bind
```

| Rule | Source |
|---|---|
| One directory per DSL, `stdlib/ext/<name>/`, package `gokotlin.<name>` | ADR-0038 #1 |
| **Naming rule (decided in the merge):** `<name>` = last element of the main Go package path: `gokotlin.sql`, `gokotlin.json`, `gokotlin.slog`, `gokotlin.exec`, `gokotlin.httptest`, `gokotlin.testing`, as `net/http` → `gokotlin.http`. Exception: `os` + `io/fs` + `path/filepath` → `gokotlin.fs` (`gokotlin.os` would promise all of `os`) | 7.3 #1 |
| Every top-level declaration `inline` or `external` (a hand-written stub, e.g. an `rt` function); no classes, objects, exception types | ADR-0038 #4, ADR-0039 §1 |
| A name is declared once: no repeat of a top-level name of another extension or of a same-signature function of its own stubs (overloads by parameter list are fine, as `newServeMux(block)`) | ADR-0038 amendment P-162 |
| An extension cannot depend on another; durations (`5.seconds`) stay in `gokotlin.concurrent`, the user imports them | ADR-0038 amendment P-162 |
| Configuration blocks take the bound Go struct as receiver (every Go field is a property), as `Server` in `gokotlin.http`. No Kotlin-only property names (`workingDirectory` for `Dir`) | ADR-0038 #6 |
| A DSL is optional: `import go.database.sql.*` alone gives the full Go API, and the DSL never hides a Go type (`Rows`, `Cmd`, `Logger`, `FS`, `T` stay what they are) | ADR-0038, B §3 and §9 |

### 0.2 Errors

- A failing Go call throws `GoError` (D17, ADR-0006, S5-07); the stub's `fResult` twin returns `Result`. The DSLs add **no** exception classes (all-inline rule).
- Convenience functions throw; the raw stub and its `fResult` twin are the explicit form; a nullable result (`…OrNull`) means a normal absence (no row, missing file), never an operational failure (A and B agree).
- Error inspection is inline properties on `GoError` (`e.exitCode`, `e.isNoRows`), built on `` `is`(e, target) `` (`errors.Is`) and `e.err is T` (`rt.StructOf[T]`, probe P6).
- `err()` style methods return `GoError?` and are not thrown (P-131, compiler warning seen in probe P2); a DSL that reads `rows.Err()` throws it explicitly.
- **Cleanup errors (decided in the merge, old Q-S3).** B's "never silently swallow errors" holds with one documented exception, which is Go's own:

| Cleanup | Error after success | Error after a failed block | Go target |
|---|---|---|---|
| releases only: `Rows.Close`, closing a file opened for reading, `Tx.Rollback`, removing a temporary file or directory, `httptest.Server.Close` | dropped (`Rollback` after `Commit` is always `sql.ErrTxDone`) | dropped, the block's exception goes on | `defer rows.Close()`, `defer tx.Rollback()`, `defer os.RemoveAll(d)` |
| completes a write: `File.Close` after writing | thrown | added as suppressed (the `use` rule, dialect "use and Closeable") | `if err := f.Close(); err != nil` |

### 0.3 Resource lifetime

```mermaid
flowchart TD
  R([resource opened by a DSL call]) --> Q{who ends it?}
  Q -->|the block| B["block-scoped: try/finally in the inline body"]
  B --> T{"does the call end the function?"}
  T -->|yes| D["Go: defer in the function (P-248)"]
  T -->|no| F["Go: func literal with a defer, called at once"]
  Q -->|Go| G["Go-owned: t.Cleanup, ctx cancel, sql closes Rows after the last Next"]
  Q -->|the calling function| C["caller-scoped name such as closeAtReturn: not offered"]
```

- **Block-scoped** is the shape of every block API (`transaction { }`, `queryAll { }`, `withTempDir { }`, `withTestServer { }`): Kotlin semantics in loops and on `break` / `continue` / non-local `return`. Since P-248 the inlined `try` of a call that ends the function is a `defer` of the function (`use_tail`, `try_tail_nested`), which is B's Go (`defer tx.Rollback()`). Elsewhere the block keeps a func literal.
- **Go-owned**: in tests (phase 2) `t.tempDir()`, `t.cleanup { }` and `t.testServer(h)` hand the cleanup to Go's `t.Cleanup`.
- **Caller-scoped** (`defer` inside an inline function lands in the caller, probe P5) is **not offered** (old Q-S2, decided in the merge): P-248 gives the readable tail case already, and in a loop caller-scoped defers pile up until the function returns. A later ticket can add such names if a program needs them; the probe result stays in 0.8.

### 0.4 Context and cancellation

- `ctx` is explicit (ADR-0039 owner decision 4): every DSL call that reaches a Go `…Context` method has a ctx-first overload, `db.queryAll(ctx, sql, …)`, `command(ctx, "git", …)`. B's implicit `ctx` in `transaction { }` (its Go uses `BeginTx(ctx, nil)` without a ctx in the Kotlin) is rejected for this reason.
- A timeout is a context: `val (ctx, cancel) = parent.withTimeout(30.seconds)` from `gokotlin.concurrent`, not a DSL property (B's `timeout = 30.seconds`, section 5).
- In suspend code the ctx is `goContext()`; the DSLs have no suspend variants. Coroutines (S7) are out of scope: all DSL calls are blocking Go calls on the current goroutine.

### 0.5 Inline, reified, lambdas

- Mapping and configuration lambdas are `inline` (they become statements in the caller). A lambda that Go stores or calls later (walk callback, `t.Cleanup`, `ReplaceAttr`) is `noinline` / `crossinline` and becomes one Go func literal.
- `reified` only where it buys a Go type for a **zero value**: `var v T` for `decodeJson<List<X>>()` and `queryValue<Long>()` (X5). A class `T` is a diagnostic: Go's `var v T` of a gokotlin class is a nil `*T`, and `new(T)` skips the constructor, its defaults and `init`. This rejects B's `json.fromJson<User>()` and `response.json<List<User>>()` for classes; the target form `decodeJson(User())` keeps the defaults (ADR-0038 amendment P-237, `r.json(Order())`).

### 0.6 Generated Go: target and known noise

The expected Go in this spec is the target. Noise that the current compiler adds and that is not specific to a DSL:

| Noise | Origin | Fix |
|---|---|---|
| `rt.NonNil(x, "sql.DB.Query")` on `(T, error)` results | ADR-0048 rule 0 | by design |
| `rt.Must(...)`, `rt.Check(...)` instead of `if err != nil` | S5-07; P-246 removes it in error-check shapes | by design |
| a func literal called at once around an inlined `try` that does not end the function | 0.3 | by design (Kotlin block semantics) |
| `for { func() { defer ... }(); break }` around an inlined tail `try` | Q439 | done in P-248 |
| `rt.DecodeToString(rt.Int8s(b))` for a Go `[]byte` to `String` | P-166 | X8, done in P-291: `string(b)` |
| `defer func() { rt.ResultErr(rows.Close()) }()` for a discarded `fResult` in a `finally` | probe P5 | X8, done in P-291: `defer rows.Close()`, `_ = f.Close()` outside a `finally` |
| `defer func() { c.Unlock() }()` instead of `defer c.Unlock()` on a user `val` | P-248 rest | P-272 |

### 0.7 Cross-cutting prerequisites

| ID | Gap | Evidence | Blocks | Size | Status |
|---|---|---|---|---|---|
| X1 | Any call of an inline function with a `vararg` parameter: `unsupported: vararg outside of a call` | probe P2/P4; `IrToGo.kt` diagnostic | sql args, exec args, `inheritEnv` | M | **done, P-271** |
| X2 | A Go struct (`slog.Attr`) passed into a Go `...any` was `rt.Ptr(..)`: slog `!BADKEY`, vet error | probe P3 | slog `info(.., attr(..))` | M | **done, P-270** (every Go `any`, ADR-0009 amendment) |
| X3 | A lambda cannot be a named Go func type with an `error` result: `fs.WalkDirFunc` rejects a lambda (`Argument type mismatch ... 'WalkDirFunc?' was expected`); the convert constructor exists only for func types without `error` (ADR-0038 consequences) | probe P1 | fs walk; maybe `Cmd.Cancel` (0.9 U4) | M | **P-287** |
| X4 | Built-in `bind.nonNull` entries missing: `slog.New` → `Logger?`, `slog.NewJSONHandler` / `NewTextHandler`, `DB.BeginTx` / `Conn.BeginTx` → `Tx?`, `DB.QueryRow` / `QueryRowContext` and the `Tx` forms → `Row?` (doc: "always returns a non-nil value"), `testing.T.Context` → `Context?` | probes P1, P7; `NON_NULL_DEFAULTS` in `launcher/src/main/kotlin/StubGen.kt` | sql transaction, slog, testing | S | **P-278** (one ticket for all entries) |
| X5 | Zero value of a reified type parameter (`var v: T` → Go `var v T`); class `T` rejected (0.5) | design | `decodeJson<T>()`, `queryValue<T>()` | M | **done, P-289** (`var v = zeroValue<T>()`, ADR-0050) |
| X6 | `use { }` / inlined `try` without closures | Q439 | readability of sql, fs, httptest | - | **done, P-248**; rest (`defer c.Unlock()` on a receiver, several Go calls in one error check) is **P-272**, done |
| X7 | `@Test fun x(t: T)`: today `unsupported: test function withT has parameters (a @Test function takes none)`; subtests need `defer rt.TestRecover(st)` inside each `t.Run` func literal (`rt/testing.go:22`); ADR-0031 amendment | probe P6 | testing phase 2 | M | **P-284** (OQ1 answered: explicit parameter) |
| X8 | Polish: `string(b)` for a Go `[]byte` known to be UTF-8 output; a discarded `fResult` as `_ = f()`, and in a `finally` as `defer f()` | probes P1, P5 | readability only | S | **done, P-291** (also: vararg spread into a Go variadic, raw strings, Go constants as inline arguments; the rest stays in Q691, Q694, Q696, Q697, Q699, Q702, Q703, Q714, Q718, Q725) |
| X9 | JSON tree: `m["a"] as? Map<String, Any?>` on `Any?` is rejected (GK-068, **won't fix**, `CHANGELOG.md`) | probe P8 | nothing: the tree helpers are not planned (2.1) | - | won't fix, designed around |

Nothing here relies on a won't-fix item of `CHANGELOG.md`. Q466 (Unit type argument of a non-inline generic, dropped) does not apply: every DSL function is inline (`withLock { names[k] = v }` works, golden `concurrent_sync`).

### 0.8 Probe list

The probes ran before P-248 and P-270; a result that those tickets changed is marked.

| Probe | Snippet | Result |
|---|---|---|
| P1 | `slog.new(newJSONHandler(stdout, opts))`; `walkDir(dirFS(root), ".") { path, d, err -> ... }` | `Logger?` receiver errors; `WalkDirFunc?` mismatch (X3, X4) |
| P2 | inline `DB.queryList(sql, vararg args, map: Rows.() -> T)` forwarding `*args`; also `inline fun countArgs(vararg args: Any?)` | `unsupported: vararg outside of a call` (X1) |
| P3 | `log.info("x", slog.string("k","v"))`, `val a: Attr = ...; info("x", a)` | compiled to `rt.Ptr(slog.String(..))`; runtime `!BADKEY`; `go vet` error (X2, **fixed by P-270**). `logAttrs(ctx, LevelInfo, "m", string("k","v"), group("g","a",1))` correct |
| P4 | inline `queryList` with `args: List<Any?>` + `scan(ptr(r.id), ptr(r.name), ptr(r.agent))` (`agent: Long?`); inline `transaction` with try/catch; `var a: Long? = null; rows.scan(ptr(a))` | compiles: `rows.Scan(&r.Id, &r.Name, &r.Agent)`, `rows.Scan(&a)` (`**int64`, handled by `database/sql/convert.go:490`; not run: no driver); `return` inside try → `for { func(){...}(); break }` (**the tail case changed by P-248**); try/finally without `return` inside → func literal only; `append([]any{}, _t1...)...` for the list spread |
| P5 | `defer { }` inside an inline function (`Rows.closeAtEnd()`, `tempDirAtEnd()`) | defer lands in the caller: `defer func() { rt.ResultErr(rows.Close()) }()`, `defer func() { rt.Check(os.RemoveAll(d)) }()`; Kotlin warns "insignificant inlining" (ext files suppress `NOTHING_TO_INLINE`). Not used by the merged design (0.3) |
| P6 | `commandContext` + `stdout = Buffer()` + `catch (e: GoError) { val ee = e.err; if (ee is ExitError) ee.exitCode() }`; `command(..).output()` with exit 3 | P-246 error check `if err := c.Run(); err != nil`, `rt.StructOf[exec.ExitError]`; runtime `code 3 stderr err`. `@Test fun withT(t: T)` → diagnostic (X7); `t.helper()`, `t.tempDir()`, `t.cleanup { }`, `t.run("sub") { st -> }` compile to `t.Helper()`, `t.TempDir()`, `t.Cleanup(func(){..})`, `t.Run("sub", func(st *testing.T){..})` |
| P7 | `t.parallel()`, `t.setenv`, `t.chdir(t.tempDir())`, `t.context()`; `HandlerOptions.replaceAttr = { groups, a -> ... }` | `t.context()` is `Context?` (X4); rest compiles; `ReplaceAttr` is a func literal with `&p1` / `*` conversions (P-110) |
| P8 | `var m: Map<String, Any?> = mapOf(); unmarshal(b, ptr(m))`; `m["a"] as? Map<String, Any?>`; `newDecoder(r)` + `while (dec.more()) { val e = Ev(); dec.decode(e) }`; `marshalIndent`; `os.copyFS`, `openRoot(..).readFile`, `filepath.glob`, `writeFile(.., FileMode("644".toInt(8)))`; httptest `newRecorder`, `newRequest`, `newServer(HandlerFunc { })` | map decode: `json.Unmarshal([]byte(text), &m)`; the `as? Map` cast rejected (X9); streaming loop is the hand-written Go; fs calls compile and run; `fs.FileMode(0o644)`; httptest test passes under `gokt test` |
| P9 | `@GoTags("json") data class Ev(var data: RawMessage)` | on this toolchain `RawMessage` is `typealias = jsontext.Value` (encoding/json is built from `v2_*.go`), a class without `size`; a data class with it fails (`toString`/`hashCode`/`==` unsupported). Bindings of `encoding/json` depend on the toolchain |
| P10 | `opts.level = LevelDebug` on `slog.HandlerOptions`; a Kotlin class implementing `slog.LogValuer`; `inline fun writeText(path, text, perm: FileMode = FileMode("644".toInt(8)))` called with and without `perm` | `opts.Level = slog.LevelDebug` (Level is a Leveler), runs; `LogValue()` called (`s=***`); the fold of ADR-0049 holds through the inline default and argument: `perm := fs.FileMode(0o644)`, `_t1 := fs.FileMode(0o600)` (a temporary, not inline at the call), files 0644 / 0600 |
| P11 | inline `String.decodeJson(target: T)` (class, `T : Any`), overloads for `Map<K, V>` and `List<E>` with `var m = target; unmarshal(toByteArray(), ptr(m))`; `try { text.decodeJson(mapOf()) } catch (e: GoError) { mapOf() }` | compiles and runs (class, map, list, invalid JSON caught): `json.Unmarshal([]byte(text), &m)`; noise: `_t2 := map[string]string{}; m := _t2` (GK-054, won't fix) and the `try` expression as a `defer`/`recover` closure (not re-probed after P-248) |

### 0.9 Claims not probed (checked by the ticket named)

| ID | Claim | Checked by | Fallback |
|---|---|---|---|
| U1 | `throw errNoRows!!` (a Go error variable of a stub) is thrown as a `GoError` whose `errors.Is(err, sql.ErrNoRows)` holds | sql ticket 1 | `queryFirst` throws `NoSuchElementException("query returned no rows")`, and `isNoRows` is documented for `queryValue` only |
| U2 | `go.embed.FS` is accepted where `go.io.fs.FS` is expected (Kotlin subtyping of the stubs) | fs ticket 1 | the user writes `fs.sub(templates, ".")` or the ticket adds `embed.FS` overloads |
| U3 | `Scan` into `**int64` sets nil on SQL NULL at run time | sql ticket 1, e2e with `modernc.org/sqlite` | none needed (`database/sql/convert.go:490`) |
| U4 | a Kotlin lambda can be assigned to `Cmd.Cancel` (`func() error`) | exec ticket 2 | X3 first |
| U5 | the bodies below (`val r = try { } finally { }; return r`) give the P-248 tail shape when the DSL call ends the function | each DSL ticket | the ticket adjusts the body form; probe P4 predates P-248 |
| U6 | a Kotlin `Pair` given to `log.info(msg, "k" to v)` reaches Go's `...any` as a struct and slog prints `!BADKEY` | slog ticket (docs warning); confirmed by P-283 (Q704); P-293 warns at the `Pair` (slog key-value functions only, golden `slog_pair_warning`) | none (reasoned from P-270's rules, not run) |

### 0.10 Shared ideas of B

| Idea | From | Verdict | Why |
|---|---|---|---|
| Kotlin on the surface, Go semantics underneath, no wrapper runtime, inline declarations, raw Go reachable, no JVM APIs that do not fit Go | both | adopt | the existing rules of ADR-0038 / ADR-0039; written once in 0.1 |
| Extension functions over namespace calls (`user.toJson()` over `Json.encode(user)`) | B | adopt where the receiver is the subject (`toJson`, `decodeJson`, `serve`); reject namespace objects outright | an `object Json` is Go of its own (all-inline rule) |
| Receiver lambdas for configuration | both | adopt, with the bound Go struct as receiver | B's own examples use Kotlin-only property names (`workingDirectory`, `pretty`), which need a class; the bound struct has every Go field already |
| Keep Go types visible (`*sql.Rows`, `*exec.Cmd`, `fs.FS`, `*slog.Logger`, `*testing.T`) | B | adopt | rules out B's own result objects (`command(..).run().stdout`, `response.status`) and `query` returning a list |
| Error policy: convenience throws, explicit `(value, error)` form, nullable = absence, never swallow | B | adopt, with the cleanup exception of 0.2 | the explicit form is the stub's `fResult` twin (D17) |
| DSL optional; language, interop and DSL kept apart | B §9 | adopt | already the case: an extension is bound only for a program that names it (ADR-0038 #2) |
| Documentation per DSL: overview, Kotlin example, generated Go, API reference, behaviour and differences | B | adopt | the `gokotlin.http` page of the docs site has this form; each DSL ticket writes one |
| Package names by topic (`gokotlin.logging`, `gokotlin.process`, `gokotlin.http.testing`) | B | reject | the Go reader sees `slog.`, `exec.`, `httptest.` in the output and in the stubs (`go.log.slog`); `gokotlin.http` set the precedent; a nested `gokotlin.http.testing` breaks ADR-0038 #1 |
| Priority list (json, testing, http testing first; sql later) | B | adapt (7.2) | B's quick wins need no compiler work and go first; sql and exec carry the most value for genki and follow once P-271 lands |

## 1. `database/sql` → `gokotlin.sql`

Header `// gokt-ext-go: database/sql context`, file `stdlib/ext/sql/Sql.kt`.

### 1.1 Goals and non-goals

Goals:
- A query is one call returning `List<T>` or `T?`; the DSL closes the rows and throws `rows.Err()`. Streaming stays first-class (B): `forEachRow { }`, and the plain `query(..)` with `use { }`.
- Row mapping stays explicit: `scan(ptr(x), ...)` into locals or properties, which is the `rows.Scan(&a, &b)` a Go developer writes. A nullable column is a Kotlin nullable (`var agent: Long? = null; scan(ptr(agent))` is `&agent`, a `**int64`, which `database/sql` sets to nil on NULL, `convert.go:490`); no `NullInt64` / `NullString`.
- `transaction { }`: commit when the block ends normally; rollback on an exception, a non-local `return` / `break` out of the block, and a failed commit. Go: `defer tx.Rollback()` right after `Begin`.
- Receivers `DB`, `Tx`, `Conn`. They share no Go interface, so every function is declared per receiver; `Conn` gets only the ctx forms, as in Go.
- A ctx-first overload wherever Go has a `…Context` method (0.4).

Non-goals: struct scan by reflection or column name (D19), ORM, query builder, named parameters, migrations (genki's `migrate` stays user code), prepared-statement helpers (`prepare` stays plain interop), savepoints / nested transactions (`Tx` has no `transaction`), choosing a driver, a test database helper.

| Idea | From | Verdict | Why |
|---|---|---|---|
| Query returning a mapped list | both | adopt as `queryAll` | B calls it `query`, which is the stub member returning `Rows`: a member always wins over an extension, and B's own rule 3 keeps `query` returning the Go `*sql.Rows` |
| Column access by name, `row.long("id")` | B | reject | `Scan` reads a whole row in one call with one destination per column. By-name getters need `rows.Columns()` and a `[]any` scan per row, then a conversion of whatever the driver returned (`int64`, `[]byte`, `string` differ by driver): a runtime wrapper and Go nobody writes |
| `scan(ptr(x))`, nullable column as `**T` | A | adopt | the hand-written Go, no `sql.NullXxx` |
| `queryOne` (throws when no row) / `queryOneOrNull` | B | adapt: `queryFirst` / `queryFirstOrNull` | Go's `QueryRow` takes the first row and ignores the rest; "One" suggests a check for exactly one row that neither Go nor the DSL does. Kotlin's `first()` / `firstOrNull()` name it. Both run over `Rows` (`if (!rows.next())`), so no `catch` of `ErrNoRows` wraps the user's block, where it would also catch the no-row error of a nested query. `queryFirst` throws the Go `sql.ErrNoRows` (U1), so `e.isNoRows` is true as for `queryValue` |
| `queryValue<T>` / `queryValueOrNull<T>` | A | adopt, later (X5) | `QueryRow(..).Scan(&v)`, the Go idiom for one value |
| `exec` returning `sql.Result` | B | nothing to build | the stub member `db.exec(sql, a, b)` is `db.Exec(sql, a, b)` today |
| Commit / rollback around a block | both | adopt | |
| Rollback as `defer tx.Rollback()` (always called; `ErrTxDone` after a commit) | B | adopt, replaces A's `done` flag | the same semantics in fewer statements, and the Go of every `database/sql` example |
| Block-scoped (A) vs `defer` in the caller (B) | both | block-scoped; at the function tail P-248 makes it B's `defer` in the function | B's Go where it is safe, no pile-up of defers in a loop (old Q-SQL1) |
| Implicit `ctx` in `transaction { }` | B | reject | 0.4; `transaction(ctx) { }` is the ctx form |
| `transaction(isolation = Isolation.Serializable, readOnly = true)` | B | adapt: `transaction(ctx, opts: TxOptions?)` with Go's `sql.LevelSerializable` | an `Isolation` enum is a new type over `sql.IsolationLevel`; `BeginTx` takes a ctx anyway, so the options sit on the ctx form |
| `withRows { }` streaming access | B | adapt: `forEachRow` plus the existing `db.query(..).use { rows -> }` | B's point (streaming must not be hidden) holds; `use` on `Rows` exists (dialect "use and Closeable") |
| `Rows.closeAtReturn()` | A | reject for now | 0.3 |
| Rollback error after a failed block: ignored | A (Q-SQL2) | adopt | 0.2: rollback only releases |
| `mapRow` receiver is the whole `Rows` (a block may call `next()` and break the loop) | A (Q-SQL4) | adopt, documented | a narrower receiver needs a class |
| `testDatabase()` | B | reject | tests use the driver of e2e `gin_sqlite` (`modernc.org/sqlite`, no cgo), old Q-SQL3 |

API (not probed as a whole; probe P4 compiled the same bodies with `args: List<Any?>`; U5 for the body form):

```kotlin
inline fun <T> DB.queryAll(sql: String, vararg args: Any?, mapRow: Rows.() -> T): List<T> {
    val rows = query(sql, *args)
    val out = mutableListOf<T>()
    try {
        while (rows.next()) out.add(rows.mapRow())
        val e = rows.err()
        if (e != null) throw e
    } finally {
        rows.closeResult() // releases only: dropped (0.2), Go `defer rows.Close()`
    }
    return out
}

inline fun <T : Any> DB.queryFirstOrNull(sql: String, vararg args: Any?, mapRow: Rows.() -> T): T? {
    val rows = query(sql, *args)
    var v: T? = null
    try {
        if (rows.next()) {
            v = rows.mapRow()
        } else {
            val e = rows.err()
            if (e != null) throw e
        }
    } finally {
        rows.closeResult()
    }
    return v
}

inline fun <T : Any> DB.queryFirst(sql: String, vararg args: Any?, mapRow: Rows.() -> T): T =
    queryFirstOrNull(sql, *args, mapRow = mapRow) ?: throw errNoRows!! // U1

inline fun <T> DB.transaction(block: Tx.() -> T): T {
    val tx = begin()
    val result = try {
        val r = tx.block()
        tx.commit()
        r
    } finally {
        tx.rollbackResult() // after Commit: sql.ErrTxDone; after a failure: the rollback. Dropped either way (0.2)
    }
    return result
}
```

- `queryAll`, `queryFirst`, `queryFirstOrNull`, `forEachRow` (no list): on `DB`, `Tx`; ctx forms on `DB`, `Tx`, `Conn`.
- `queryValue<T>` / `queryValueOrNull<T>` (X5): `QueryRow(...).Scan(&v)`; `ErrNoRows` throws / is null.
- `transaction(ctx, opts: TxOptions? = null) { }` on `DB` and `Conn` (`BeginTx`).
- `GoError.isNoRows`: `errors.Is(err, sql.ErrNoRows)`.

### 1.2 Before and after

Before (`genki/.../store/Runs.kt`, `query` 181-216 and `create` 74-96, trimmed to 4 columns):

```kotlin
private fun query(sql: String, vararg args: Any?): List<Run> {
    val rows = store.db.query(sql, *args)
    try {
        val out = mutableListOf<Run>()
        while (rows.next()) {
            var id = 0L
            var repoId = 0L
            val agent = NullInt64()
            var status = ""
            rows.scan(ptr(id), ptr(repoId), agent, ptr(status))
            out.add(Run(id, repoId, if (agent.valid) agent.int64 else null, status))
        }
        return out
    } finally {
        rows.close()
    }
}

fun create(repoId: Long, ref: String): Run {
    val tx = store.db.begin()
    try {
        var number = 0L
        val rows = tx.query("SELECT next_run_number FROM repo WHERE id = ?", repoId)
        try {
            if (!rows.next()) throw StoreException("no such repo: " + repoId.toString())
            rows.scan(ptr(number))
        } finally {
            rows.close()
        }
        tx.exec("UPDATE repo SET next_run_number = ? WHERE id = ?", number + 1, repoId)
        val res = tx.exec("INSERT INTO run (repo_id, number, ref, status) VALUES (?, ?, ?, ?)", repoId, number, ref, RUN_QUEUED)
        tx.commit()
        return get(res.lastInsertId())!!
    } catch (e: Exception) {
        tx.rollback()
        throw e
    }
}
```

The `catch (e: Exception)` form misses a non-local `return` / `break` (no exception, the tx stays open), and a failing `rollback()` replaces the original exception.

After (not probed: needs X1; `queryValueOrNull` needs X5, without it `queryFirstOrNull(...) { var n = 0L; scan(ptr(n)); n }`):

```kotlin
import gokotlin.sql.*

private fun query(sql: String, vararg args: Any?): List<Run> =
    store.db.queryAll(sql, *args) {
        var id = 0L
        var repoId = 0L
        var agent: Long? = null
        var status = ""
        scan(ptr(id), ptr(repoId), ptr(agent), ptr(status))
        Run(id, repoId, agent, status)
    }

fun create(repoId: Long, ref: String): Run {
    val id = store.db.transaction {
        val number = queryValueOrNull<Long>("SELECT next_run_number FROM repo WHERE id = ?", repoId)
            ?: throw StoreException("no such repo: $repoId")
        exec("UPDATE repo SET next_run_number = ? WHERE id = ?", number + 1, repoId)
        exec("INSERT INTO run (repo_id, number, ref, status) VALUES (?, ?, ?, ?)", repoId, number, ref, RUN_QUEUED).lastInsertId()
    }
    return get(id)!!
}

// B's example, with the ctx explicit: the transaction ends the function
fun transfer(ctx: Context, db: DB, from: Long, to: Long, cents: Long) = db.transaction(ctx) {
    execContext(ctx, "UPDATE accounts SET balance = balance - ? WHERE id = ?", cents, from)
    execContext(ctx, "UPDATE accounts SET balance = balance + ? WHERE id = ?", cents, to)
}
```

### 1.3 Expected Go (hand-written target)

```go
func (r *Runs) query(sql string, args ...any) []*Run {
	rows := rt.Must(r.store.Db.Query(sql, args...)) // P-271: the forwarded vararg, no copy
	out := []*Run{}
	defer rows.Close() // P-248 tail + X8 (done, P-291)
	for rows.Next() {
		var id int64 = 0
		var repoId int64 = 0
		var agent *int64
		status := ""
		rt.Check(rows.Scan(&id, &repoId, &agent, &status))
		out = append(out, NewRun(id, repoId, agent, status))
	}
	rt.Check(rows.Err())
	return out
}

func (r *Runs) Create(repoId int64, ref string) *Run {
	tx := rt.Must(r.store.Db.Begin())
	var id int64
	func() { // the transaction does not end the function: a func literal (0.3)
		defer tx.Rollback() // X8
		var number int64
		err := tx.QueryRow("SELECT next_run_number FROM repo WHERE id = ?", repoId).Scan(&number) // X4, X5
		if errors.Is(err, sql.ErrNoRows) {
			panic(NewStoreException("no such repo: " + strconv.FormatInt(repoId, 10)))
		}
		rt.Check(err)
		rt.Must(tx.Exec("UPDATE repo SET next_run_number = ? WHERE id = ?", number+1, repoId))
		id = rt.Must(rt.Must(tx.Exec("INSERT INTO run (repo_id, number, ref, status) VALUES (?, ?, ?, ?)", repoId, number, ref, RUN_QUEUED)).LastInsertId())
		rt.Check(tx.Commit())
	}()
	return rt.NotNil(r.Get(id))
}

func Transfer(ctx context.Context, db *sql.DB, from int64, to int64, cents int64) {
	tx := rt.Must(db.BeginTx(ctx, nil)) // X4
	defer tx.Rollback()                 // P-248 tail + X8
	rt.Must(tx.ExecContext(ctx, "UPDATE accounts SET balance = balance - ? WHERE id = ?", cents, from))
	rt.Must(tx.ExecContext(ctx, "UPDATE accounts SET balance = balance + ? WHERE id = ?", cents, to))
	rt.Check(tx.Commit())
}
```

`rt.Must` / `rt.Check` are the by-design noise of 0.6; `//line` comments are left out here and in every expected-Go block below. A Kotlin parameter `sql` becomes `sql_` in a Go file that imports `database/sql` (Q161).

### 1.4 API surface

```mermaid
classDiagram
  class DB {
    <<Go sql.DB>>
    +queryAll(sql, args, mapRow) List~T~
    +queryAll(ctx, sql, args, mapRow) List~T~
    +queryFirst(sql, args, mapRow) T
    +queryFirstOrNull(sql, args, mapRow) T?
    +forEachRow(sql, args, block) Unit
    +queryValue(sql, args) T
    +queryValueOrNull(sql, args) T?
    +transaction(block) T
    +transaction(ctx, opts, block) T
  }
  class Tx {
    <<Go sql.Tx>>
    +queryAll(sql, args, mapRow) List~T~
    +queryAll(ctx, sql, args, mapRow) List~T~
    +queryFirst(sql, args, mapRow) T
    +queryFirstOrNull(sql, args, mapRow) T?
    +forEachRow(sql, args, block) Unit
    +queryValue(sql, args) T
    +queryValueOrNull(sql, args) T?
  }
  class Conn {
    <<Go sql.Conn>>
    +queryAll(ctx, sql, args, mapRow) List~T~
    +queryFirstOrNull(ctx, sql, args, mapRow) T?
    +transaction(ctx, opts, block) T
  }
  class Rows {
    <<Go sql.Rows>>
    +scan(dest) Unit
  }
  class TxOptions {
    <<Go sql.TxOptions>>
    +isolation IsolationLevel
    +readOnly Boolean
  }
  class GoError {
    <<gokotlin>>
    +isNoRows Boolean
  }
  DB ..> Tx : transaction block receiver
  Conn ..> Tx : transaction block receiver
  DB ..> TxOptions : transaction ctx form
  Conn ..> TxOptions : transaction ctx form
  DB ..> Rows : mapRow receiver
  Tx ..> Rows : mapRow receiver
  Conn ..> Rows : mapRow receiver
  DB ..> GoError : throws
```

### 1.5 Workflow

```mermaid
stateDiagram-v2
  [*] --> Begun : Begin or BeginTx, then defer Rollback
  Begun --> Active : block starts
  Active --> Committing : block returns
  Committing --> Committed : Commit ok, the deferred Rollback gives ErrTxDone (dropped)
  Committing --> Failed : Commit error thrown, the deferred Rollback gives ErrTxDone (dropped)
  Active --> RolledBack : exception (rethrown)
  Active --> RolledBack : non-local return or break
  Active --> RolledBack : ctx cancelled, database/sql rolls back, next call throws
  Committed --> [*]
  Failed --> [*]
  RolledBack --> [*]
```

```mermaid
sequenceDiagram
  participant K as caller (inlined DSL)
  participant D as sql.DB
  participant R as sql.Rows
  K->>D: Query(sql, args...)
  D-->>K: rows, or error thrown as GoError
  K->>K: defer rows.Close()
  loop rows.Next()
    K->>R: Scan(&a, &b, ...)
    K->>K: mapRow block, append to list
  end
  K->>R: Err(), thrown when set
  K->>R: Close() on every way out, error dropped
```

### 1.6 Prerequisites

- **P-271 (X1)**, blocking: every query function forwards `vararg args`.
- X4 (one ticket): non-null `DB.BeginTx`, `Conn.BeginTx`, `DB.QueryRow` / `QueryRowContext`, `Tx.QueryRow*`. Needed by `transaction(ctx)` and `queryValue`; `queryAll` / `queryFirst` use `Query` (non-null by rule 0).
- X5, for `queryValue<T>` / `queryValueOrNull<T>` only.
- X8: `defer rows.Close()` / `defer tx.Rollback()` instead of a func literal around the discarded `fResult`.
- U1 (`throw errNoRows!!`), U3 (`**int64` at run time), U5 (tail shape) in ticket 1.

### 1.7 Owner questions

None left: Q-SQL1 (block vs caller), Q-SQL2 (rollback error), Q-SQL3 (test driver), Q-SQL4 (`Rows` receiver) are answered in the table of 1.1.

### 1.8 Size and tickets

Size **M**. Tickets:
1. `gokotlin.sql` reads: `queryAll`, `queryFirst`, `queryFirstOrNull`, `forEachRow` on DB / Tx with ctx forms on DB / Tx / Conn, `isNoRows`; e2e `sql_dsl` on `modernc.org/sqlite` (as `gin_sqlite`), incl. NULL into `Long?` (after P-271)
2. `gokotlin.sql` `transaction { }` on DB, ctx form with `TxOptions` on DB and Conn (after X4)
3. `queryValue<T>` / `queryValueOrNull<T>` (after X5)

## 2. `encoding/json` → `gokotlin.json`

Header `// gokt-ext-go: encoding/json io`, file `stdlib/ext/json/Json.kt`.

### 2.1 Goals and non-goals

Goals:
- Encode to `String` and decode from `String` / `ByteArray` without `toByteArray()`, `decodeToString()` and `ptr(m)` at the call.
- Decode into declared classes (`@GoTags("json")` or per-property `@GoTag("json", "name", "omitempty")`, `var` + defaults, P-152) and into `Map` / `List`; the target is passed in, as `r.json(Order())` in `gokotlin.http` (ADR-0038 amendment P-237).
- Streams: one value after another from a `Reader` (NDJSON), encoder / decoder configured in a block.
- Go's JSON behaviour unchanged (B): unknown fields, numbers, nulls, custom `MarshalJSON` / `UnmarshalJSON` are Go's. The stubs `marshal`, `unmarshal`, `newEncoder`, `newDecoder` stay the explicit form.
- Error details as `GoError` properties (`jsonSyntaxOffset`).

Non-goals:
- **Tree access** (A's phase 2). No program needs it and B does not ask for it; Kotlin casts of `Any?` to collections are GK-068 (won't fix). A ticket when a program needs it, with A's design: `external` declarations of small `rt` functions that do the type assertion in Go (`rt.JSONField(v, key)` = `v.(map[string]any)[key]`, `rt.JSONFields(v)`, `rt.JSONItems(v)`, empty when `v` has another shape) and return `Map<String, Any?>` / `List<Any?>`, so Kotlin never casts `Any?` to a collection. Until then: the stub `unmarshal` into a `Map<String, Any?>` and scalars by `as? String` / `as? Double` (probe P8).
- `encoding/json/v2`, `jsontext`, exposing `RawMessage` (toolchain-dependent binding, probe P9).
- Changing the Go encoding of Kotlin types (Q588: `ByteArray` fields marshal as numbers; GK-095: `List<T>?` is a JSON tri-state). Code generation instead of reflection.
- `…OrNull` decode: invalid JSON is an error, not an absence (0.2); callers use `try`.

| Idea | From | Verdict | Why |
|---|---|---|---|
| `toJson` as an extension, `user.toJson()` | B | adopt (A had top-level `toJson(v)`, old Q-JSON3) | reads as Kotlin, chains (`w.text(user.toJson())`); the extension on `Any?` shows in completion only after `import gokotlin.json.*` |
| `toJson { pretty = true; escapeHtml = false }` | B | adapt: `toJsonIndented(indent = "  ")` (`MarshalIndent`), and `w.jsonEncoder { setEscapeHTML(false) }` for HTML escaping | `Marshal` has no options; an `Encoder` behind `toJson` adds a trailing newline and needs a `bytes.Buffer`, which is not the Go anyone writes for a string; `pretty` / `escapeHtml` are Kotlin-only names (a class) |
| `json.fromJson<User>()`, reified class | B | reject for classes; adapt to `text.decodeJson(User())` | 0.5: Go's zero value of a class is a nil pointer, `new(User)` skips defaults and `init`; B's own `data class User(val name: String, ...)` cannot be a decode target at all (`val` without defaults, P-152) |
| `decodeJson<T>()` for collections and scalars | A | adopt, later (X5) | `var v []string`, `var n float64` are real Go zero values |
| `decodeJson(target)` fills and returns the given object | A (Q-JSON2) | adopt | the only form that keeps Kotlin defaults; same as `r.json(target)` |
| `jsonArrayFromJson<User>(text)` | B | reject | the `List<E>` overload, `text.decodeJson(mutableListOf<User>())`. Elements of a list or map of classes are made by `encoding/json` (`new(User)`), so their Kotlin defaults do not apply: documented on the page |
| `json.decodeAll<User>(reader)` | B | adapt: `r.forEachJson({ User() }) { }` | reads a stream without holding it; a list is two lines on top, and a stream is the case where a list is the wrong default |
| `json.encode(writer, user)` | B | adapt: `w.jsonEncoder { }.encode(user)` (stub member `encode`) | `json` as a namespace object is forbidden (all-inline rule) and the name `json` is taken by `gokotlin.http` (P-162) |
| `@GoTags` reuse, per-property `@GoTag("json", "user_name", "omitempty")` | B | already there | `GoTag`, `GoTag.Json(name, omitEmpty, omitZero, string, skip)` (S5-09, P-20, ADR-0016); the json page links them |
| Keep Go's JSON behaviour, raw API reachable | B | adopt | goal above |
| `isValidJson`, `GoError.jsonSyntaxOffset` | A | adopt | `json.Valid`, `*json.SyntaxError.Offset` |
| Tree helpers in `rt` | A (Q-JSON1) | reject for now | no user; non-goal above |

API (probe P11 for `decodeJson` with class, `Map`, `List` targets):

```kotlin
inline fun Any?.toJson(): String = marshal(this).decodeToString()
inline fun Any?.toJsonIndented(indent: String = "  "): String = marshalIndent(this, "", indent).decodeToString()
inline fun <T : Any> String.decodeJson(target: T): T { unmarshal(toByteArray(), target); return target }
inline fun <K, V> String.decodeJson(target: Map<K, V>): Map<K, V> { var m = target; unmarshal(toByteArray(), ptr(m)); return m }
inline fun <T : Any> Reader.forEachJson(make: () -> T, block: (T) -> Unit) {
    val dec = newDecoder(this)
    while (dec.more()) { val v = make(); dec.decode(v); block(v) }
}
inline fun Writer.jsonEncoder(configure: Encoder.() -> Unit = {}): Encoder { val enc = newEncoder(this); enc.configure(); return enc }
```

- `value.toJson()`, `value.toJsonIndented(indent = "  ")`.
- `String.decodeJson(target)` and `ByteArray.decodeJson(target)`, overloads for a class (`T : Any`, passed as the pointer), `Map<K, V>`, `List<E>` (`&m`). The given object is filled and returned.
- `decodeJson<T>(text)` for collections and scalars without a target (X5); a class `T` is a diagnostic.
- `Reader.forEachJson(make) { v -> }`; `Reader.jsonDecoder { disallowUnknownFields() }`; `Writer.jsonEncoder { setIndent("", "  ") }`.
- `String.isValidJson()` (`json.Valid`), `GoError.jsonSyntaxOffset: Long?` (`*json.SyntaxError`).

### 2.2 Before and after

Before (`genki/.../runs/Triggers.kt:81-90`, `protocol/Codec.kt:14-30`, trimmed):

```kotlin
fun parseSeen(json: String): Map<String, String> {
    if (json == "") return mapOf()
    var m: Map<String, String> = mapOf()
    try {
        go.encoding.json.unmarshal(json.toByteArray(), ptr(m))
    } catch (e: Exception) {
        return mapOf()
    }
    return m
}

fun encodeBody(m: Message): String = marshal(m).decodeToString()

fun decodeEnvelope(line: String): Envelope {
    val env = Envelope()
    try {
        unmarshal(line.toByteArray(), env)
    } catch (e: Exception) {
        throw ProtocolException("invalid JSON: " + e.message)
    }
    return env
}
```

After (probed as P11 for `parseSeen`; the rest not probed):

```kotlin
import gokotlin.json.*

fun parseSeen(text: String): Map<String, String> {
    if (text == "") return mapOf()
    return try { text.decodeJson(mapOf<String, String>()) } catch (e: GoError) { mapOf() }
}

fun encodeBody(m: Message): String = m.toJson()

fun decodeEnvelope(line: String): Envelope =
    try { line.decodeJson(Envelope()) } catch (e: GoError) { throw ProtocolException("invalid JSON: " + e.message) }

fun readEvents(r: Reader, sink: (Event) -> Unit) = r.forEachJson({ Event() }) { sink(it) }

fun writeEvent(w: Writer, e: Event) = w.jsonEncoder { setEscapeHTML(false) }.encode(e)
```

### 2.3 Expected Go (hand-written target)

```go
func ParseSeen(text string) map[string]string {
	if text == "" {
		return map[string]string{}
	}
	// today: _t2 := map[string]string{}; m := _t2 (GK-054 rest, won't fix)
	m := map[string]string{}
	// P-246/P-248 error check; P11 (before P-248) gave a defer/recover closure
	if err := json.Unmarshal([]byte(text), &m); err != nil {
		rt.Catch[rt.GoError](err)
		return map[string]string{}
	}
	return m
}

func EncodeBody(m *Message) string {
	return string(rt.Must(json.Marshal(m))) // X8 (done, P-291)
}

func ReadEvents(r io.Reader, sink func(*Event)) {
	dec := json.NewDecoder(r)
	for dec.More() {
		v := NewEvent()
		rt.Check(dec.Decode(v))
		sink(v)
	}
}

func WriteEvent(w io.Writer, e *Event) {
	enc := json.NewEncoder(w)
	enc.SetEscapeHTML(false)
	rt.Check(enc.Encode(e))
}
```

The parameter `json` of the before snippet is renamed `json_` in Go (Q161); the after snippet calls it `text`.

### 2.4 API surface

```mermaid
classDiagram
  class JsonTopLevel {
    <<gokotlin.json>>
    +decodeJson(text) T
  }
  class AnyValue {
    <<Any? receiver>>
    +toJson() String
    +toJsonIndented(indent) String
  }
  class StringExt {
    <<String and ByteArray>>
    +decodeJson(target) T
    +decodeJson(targetMap) Map
    +decodeJson(targetList) List~E~
    +isValidJson() Boolean
  }
  class Reader {
    <<Go io.Reader>>
    +forEachJson(make, block) Unit
    +jsonDecoder(configure) Decoder
  }
  class Writer {
    <<Go io.Writer>>
    +jsonEncoder(configure) Encoder
  }
  class Decoder {
    <<Go json.Decoder>>
    +decode(v) Unit
  }
  class Encoder {
    <<Go json.Encoder>>
    +encode(v) Unit
  }
  class GoError {
    <<gokotlin>>
    +jsonSyntaxOffset Long?
  }
  Reader ..> Decoder : creates
  Writer ..> Encoder : creates
  StringExt ..> GoError : throws
  AnyValue ..> GoError : throws
  JsonTopLevel ..> GoError : throws
```

### 2.5 Workflow

```mermaid
flowchart TD
  In([JSON text, bytes or stream]) --> Q{target known?}
  Q -->|declared class| C["decodeJson(Order()): Unmarshal into the pointer"]
  Q -->|Map or List| M["decodeJson(mapOf()): Unmarshal into &m"]
  Q -->|scalar or collection, no instance| R["decodeJson with reified T: var v T (X5)"]
  Q -->|stream of values| S["forEachJson: NewDecoder, for More, Decode"]
  Q -->|unknown shape| T["raw stub: unmarshal into a Map of Any?, scalars by as?"]
  C --> E{error?}
  M --> E
  R --> E
  S --> E
  T --> E
  E -->|yes| G["GoError: jsonSyntaxOffset, message"]
  E -->|no| V([typed value])
```

### 2.6 Prerequisites

- Phase 1: none (P11). Readability: P-248 / P-272 (`try` expression around a decode), X8 (`string(b)`).
- `decodeJson<T>`: X5.

### 2.7 Owner questions

None left: Q-JSON1 (tree), Q-JSON2 (target form), Q-JSON3 (extension vs top-level) are answered in the table of 2.1.

### 2.8 Size and tickets

Size **S**. Tickets:
1. `gokotlin.json`: `toJson`, `toJsonIndented`, `decodeJson(target)` overloads, `forEachJson`, `jsonDecoder` / `jsonEncoder`, `isValidJson`, `jsonSyntaxOffset`; page with the `@GoTag` forms and the element-defaults note
2. `decodeJson<T>()` (after X5)

## 3. `os` + `io/fs` → `gokotlin.fs`

Header `// gokt-ext-go: os io/fs path/filepath io bufio`, file `stdlib/ext/fs/Fs.kt`.

### 3.1 Goals and non-goals

Goals:
- Text files in one call (`readText`, `writeText`, `appendText`, `forEachLine`) without `toByteArray()` / `decodeToString()` and open flags. Streaming stays reachable (B): the stubs `open` / `create` / `openFile` with `use { }`, and `forEachLine`.
- Directories with Go's default mode: `mkdirAll(path)` (`os.MkdirAll(path, 0o755)`).
- Lifetimes with a block: atomic replace of a file (`writeAtomic`), temporary directory (`withTempDir`).
- A directory walk with skip control (`walk`), over a path or any `fs.FS` (`os.DirFS`, `embed.FS` from `@GoEmbed`, `os.Root.FS()`), plus a collecting form `walkFiles`.
- Copies: `copyFile`, `copyTree` (= `os.CopyFS`).
- Modes in Go's octal through ADR-0049: defaults are `FileMode("644".toInt(8))` in the DSL source, folded to `fs.FileMode(0o644)` (probe P10). Files `0o644`, directories `0o755`, `writeAtomic` `0o644` (old Q-FS3).

Non-goals: a Kotlin-style `File` or path type, a `/` operator, `**` globs (`filepath.Glob` stays), file watching, a `perm("644")` helper (ADR-0049 rejected such helpers), `move` / `delete` sugar, `os.Root` sandbox sugar (the stub works, probe P8), Windows path rules.

| Idea | From | Verdict | Why |
|---|---|---|---|
| One package for `os` + `io/fs`, no `File` abstraction | both | adopt | |
| `readText`, `writeText`, `appendText`, `forEachLine` | both | adopt | |
| `fileExists(path)` | B | adapt: `exists(path)` | `os.Stat` is true for a directory too; `fileExists` promises a regular file. `ErrNotExist` is false, other errors are thrown |
| `listFiles(dir)` | B | reject | the stub `readDir(dir)` is `os.ReadDir` (non-null elements, P-236) and returns `DirEntry`s with name and type; a list of names drops that |
| `directory("build") { create(); directory("output") { } }` | B | adapt: `mkdirAll(path)` with mode `0o755` | the block's receiver must hold a path (a class); Go is one `os.MkdirAll(path, 0o755)`. The overload of the stub's `mkdirAll(path, perm)` by its parameter list is allowed (P-162) |
| Walk builder: `files()`, `onFile { }`, `onDirectory { }`, `filter { }` | B | reject; adapt to one visitor `walk(dir) { path, entry -> }` returning `null` / `skipDir` / `skipAll` | a builder holds several lambdas and flags until the walk starts (a class or a runtime); one visitor is `fs.WalkDir` 1:1 and covers every builder case with an `if` (old Q-FS2) |
| `walk("src").filter { it.endsWith(".kt") }` | B | adapt: `walkFiles(dir): List<String>` (every entry that is not a directory, lexical order) on a path and an `FS`, then Kotlin's `filter` | B's simple form; one function in the walk ticket |
| `copyFile(source, destination)` | both | adopt | |
| `copyTree` (`os.CopyFS`) | A | adopt | |
| `moveFile` | B | reject (old Q-FS1) | `rename` is the stub; a copy-and-remove fallback across devices hides a slow, non-atomic copy |
| `delete("temp")` | B | reject | B's own rule ("don't make destructive operations look harmless"): the stubs `remove` / `removeAll` say what they do |
| `FS` as the central type, DSL extensions on it | B | adopt: `FS.walk`, `FS.walkFiles`, `FS.readText` | `fs.WalkDir(fsys, ...)`, `fs.ReadFile(fsys, name)` |
| `@GoEmbed("templates/*") object Templates` | B | already there, other form | `@GoEmbed("templates") val templates: FS = embedded()` (P-117, ADR-0041); U2 checks it as an `fs.FS` |
| `writeAtomic`, `withTempDir` | A | adopt | |
| `tempDirUntilReturn` | A | reject | 0.3; tests use `t.tempDir()` (phase 2) or `withTempDir` |
| Close / cleanup errors | both | 0.2: `writeAtomic` and `appendText` check the close; `forEachLine` and temporaries drop it | |

API (not probed except the `FileMode` default, P10):

```kotlin
inline fun writeAtomic(path: String, perm: FileMode = FileMode("644".toInt(8)), content: File.() -> Unit) {
    val tmp = createTemp(dir(path), base(path) + ".*.tmp")
    var done = false
    try {
        tmp.content()
        tmp.chmod(perm)
        tmp.sync()
        tmp.close()
        rename(tmp.name(), path)
        done = true
    } finally {
        if (!done) { tmp.closeResult(); removeResult(tmp.name()) }
    }
}

inline fun mkdirAll(path: String) = mkdirAll(path, FileMode("755".toInt(8)))

inline fun walk(dir: String, crossinline visit: (path: String, entry: DirEntry) -> GoError?) =
    walkDir(dir) { path, entry, err -> if (err != null) err else visit(path, entry!!) } // needs X3
```

`writeAtomic` keeps a `done` flag, unlike `transaction`: after a successful rename the temporary no longer exists, and a `Close` on the closed file would be one more failing call in every success path.

- `readText(path)`, `readTextOrNull(path)` (null only for `fs.ErrNotExist`), `FS.readText(name)`, `writeText(path, text, perm = 0o644)`, `appendText(path, text, perm = 0o644)` (`O_WRONLY|O_CREATE|O_APPEND`; the close is checked).
- `forEachLine(path) { line -> }`: `os.Open`, `defer f.Close()`, `bufio.Scanner`; a line over 64 KiB throws `bufio.ErrTooLong`.
- `mkdirAll(path)`: `os.MkdirAll(path, 0o755)`.
- `writeAtomic(path, perm) { }`: temp file in the same directory, block, chmod, `Sync`, `Close`, `Rename`; on failure the temp file is closed and removed, errors of that cleanup dropped.
- `withTempDir(pattern) { dir -> }`: `os.MkdirTemp("", pattern)`, `os.RemoveAll` on every way out, error dropped.
- `walk(dir) { path, entry -> }` (`filepath.WalkDir`) and `FS.walk(root = ".") { path, entry -> }` (`fs.WalkDir`). The block returns `null` (go on), `skipDir` or `skipAll` (the stub values of `fs.SkipDir` / `fs.SkipAll`), or another error, which ends the walk and is thrown by `walk`. A non-nil `err` argument of Go's callback is returned unchanged, so it is thrown too. The block is `crossinline`: one Go func literal, no non-local `return`. Order is lexical per directory, which is not the byte order of the relative paths (`a/b` before `a.txt`); sort when order matters.
- `walkFiles(dir): List<String>`, `FS.walkFiles(root = "."): List<String>`: every entry that is not a directory, in walk order.
- `copyFile(src, dst, perm = 0o644)`; `copyTree(src, dst)`: `os.CopyFS(dst, os.DirFS(src))`, no overwrite (`fs.ErrExist`), files `0o666` plus the execute bits, directories `0o777`, before umask (go doc).
- `exists(path)`: `os.Stat`; `ErrNotExist` is false, other errors are thrown.

### 3.2 Before and after

Before (`genki/.../agents/TreeHash.kt:24-53` and `AgentRegistry.kt:101-126`, trimmed):

```kotlin
private fun walkInto(root: String, rel: String, skipTop: Set<String>, out: MutableList<TreeEntry>) {
    val dir = if (rel == "") root else root + "/" + rel
    for (e in readDir(dir)) {
        val name = e.name()
        if (rel == "" && skipTop.contains(name)) continue
        val childRel = if (rel == "") name else rel + "/" + name
        if (e.isDir()) {
            walkInto(root, childRel, skipTop, out)
            continue
        }
        out.add(TreeEntry(childRel, root + "/" + childRel, e.type().isRegular()))
    }
}

fun storeConfig(dir: String, text: String) {
    val tmp = createTemp(dir, "config-*.tmp")
    val tmpPath = tmp.name()
    try {
        tmp.writeString(text)
        tmp.close()
        chmod(tmpPath, FileMode("600".toInt(8)))
        rename(tmpPath, dir + "/config")
    } catch (e: Exception) {
        removeQuietly(tmpPath)
        throw e
    }
}
```

After (not probed: `walk` needs X3):

```kotlin
import gokotlin.fs.*

fun walkTree(root: String, skipTop: Set<String>): List<TreeEntry> {
    val out = mutableListOf<TreeEntry>()
    walk(root) { abs, e ->
        val rel = abs.removePrefix("$root/")
        if (abs != root && "/" !in rel && rel in skipTop) {
            if (e.isDir()) skipDir else null
        } else {
            if (!e.isDir()) out.add(TreeEntry(rel, abs, e.type().isRegular()))
            null
        }
    }
    return out.sortedBy { it.rel }
}

fun storeConfig(dir: String, text: String) =
    writeAtomic("$dir/config", FileMode("600".toInt(8))) { writeString(text) }

// B's simple walk: the Kotlin sources of a tree
fun kotlinFiles(dir: String): List<String> = walkFiles(dir).filter { it.endsWith(".kt") }
```

### 3.3 Expected Go (hand-written target)

```go
func WalkTree(root string, skipTop map[string]struct{}) []*TreeEntry {
	out := []*TreeEntry{}
	rt.Check(filepath.WalkDir(root, func(abs string, e fs.DirEntry, err error) error { // X3
		if err != nil {
			return err
		}
		rel := strings.TrimPrefix(abs, root+"/")
		if _, skip := skipTop[rel]; abs != root && !strings.Contains(rel, "/") && skip {
			if e.IsDir() {
				return fs.SkipDir
			}
			return nil
		}
		if !e.IsDir() {
			out = append(out, NewTreeEntry(rel, abs, e.Type().IsRegular()))
		}
		return nil
	}))
	sorted := slices.Clone(out) // sortedBy: a stable sort of a copy
	slices.SortStableFunc(sorted, func(a, b *TreeEntry) int { return strings.Compare(a.Rel, b.Rel) })
	return sorted
}

func StoreConfig(dir string, text string) {
	perm := fs.FileMode(0o600) // P10: the folded argument lands in a temporary
	path := dir + "/config"
	tmp := rt.Must(os.CreateTemp(filepath.Dir(path), filepath.Base(path)+".*.tmp"))
	done := false
	defer func() { // P-248: the inlined try ends the function
		if !done {
			_ = tmp.Close() // X8 (done, P-291)
			_ = os.Remove(tmp.Name())
		}
	}()
	rt.Must(tmp.WriteString(text))
	rt.Check(tmp.Chmod(perm))
	rt.Check(tmp.Sync())
	rt.Check(tmp.Close())
	rt.Check(os.Rename(tmp.Name(), path))
	done = true
}
```

### 3.4 API surface

```mermaid
classDiagram
  class FsTopLevel {
    <<gokotlin.fs>>
    +readText(path) String
    +readTextOrNull(path) String?
    +writeText(path, text, perm) Unit
    +appendText(path, text, perm) Unit
    +forEachLine(path, block) Unit
    +mkdirAll(path) Unit
    +writeAtomic(path, perm, content) Unit
    +withTempDir(pattern, block) T
    +walk(dir, visit) Unit
    +walkFiles(dir) List~String~
    +copyFile(src, dst, perm) Unit
    +copyTree(src, dst) Unit
    +exists(path) Boolean
  }
  class FS {
    <<Go fs.FS>>
    +walk(root, visit) Unit
    +walkFiles(root) List~String~
    +readText(name) String
  }
  class EmbedFS {
    <<Go embed.FS, from GoEmbed>>
  }
  class File {
    <<Go os.File>>
    +writeString(s) Int
  }
  class DirEntry {
    <<Go fs.DirEntry>>
    +isDir() Boolean
    +type() FileMode
  }
  class FileMode {
    <<Go fs.FileMode>>
  }
  EmbedFS ..|> FS : implements (U2)
  FsTopLevel ..> File : writeAtomic block receiver
  FsTopLevel ..> DirEntry : walk visitor argument
  FS ..> DirEntry : walk visitor argument
  FsTopLevel ..> FileMode : perm, default 0o644 or 0o755
```

### 3.5 Workflow

```mermaid
stateDiagram-v2
  state "writeAtomic" as WA {
    [*] --> TempCreated : CreateTemp in the target directory
    TempCreated --> Written : content block
    Written --> Synced : Chmod, Sync, Close
    Synced --> Renamed : Rename over the target
    TempCreated --> Removed : exception or non-local return
    Written --> Removed : exception or non-local return
    Synced --> Removed : Rename error
    Renamed --> [*]
    Removed --> [*]
  }
  state "withTempDir" as TD {
    [*] --> DirCreated : MkdirTemp
    DirCreated --> InUse : block
    InUse --> DirRemoved : RemoveAll on any exit of the block
    DirRemoved --> [*]
  }
```

### 3.6 Prerequisites

- X3 for `walk` and `walkFiles` (both forms). Everything else needs no compiler change.
- P-248 (done): `defer` in the function instead of a func literal when `writeAtomic` / `withTempDir` ends it. X8: `string(b)` for `readText`, `_ = f()` for cleanups.
- ADR-0049 fold verified through an inline default and argument (P10).
- U2 (`embed.FS` as `fs.FS`) in ticket 1, with `FS.readText`.

### 3.7 Owner questions

None left: Q-FS1 (`move`), Q-FS2 (walk result type), Q-FS3 (default modes) are answered in the table of 3.1.

### 3.8 Size and tickets

Size **M**. Tickets:
1. `gokotlin.fs` files: `readText(OrNull)`, `FS.readText`, `writeText`, `appendText`, `forEachLine`, `mkdirAll(path)`, `exists`, `copyFile`, `copyTree`, plus the lifetimes `writeAtomic`, `withTempDir`
2. X3: a lambda as a named Go func type with an `error` result (compiler)
3. `gokotlin.fs` `walk` and `walkFiles` over a path and an `fs.FS` (after X3)

## 4. `log/slog` → `gokotlin.slog`

Header `// gokt-ext-go: log/slog io context`, file `stdlib/ext/slog/Slog.kt`.

### 4.1 Goals and non-goals

Goals:
- A configured logger in one expression: `jsonLogger(w) { level = LevelDebug }`, `textLogger(w) { }`; the receiver is the bound `slog.HandlerOptions` (0.1).
- One overloaded `attr(key, value)` for the typed constructors (`slog.String`, `Int`, `Int64`, `Bool`, `Float64`, `Duration`, `Time`, `Any`).
- Level-guarded expensive logging: `log.ifEnabled(LevelDebug) { debug(...) }`.
- The docs page teaches Go's own key-value form, which works today: `log.info("user logged in", "userId", id, "username", name)` is `log.Info("user logged in", "userId", id, "username", name)`.

Non-goals: own levels, logger names or a logging backend (B agrees), a logger carried in a `Context`, custom handlers (implementing `slog.Handler` is plain interop, `slog.New(handler)`), rotation, `SetDefault` / `With` / `WithGroup` sugar (stub members), `slog.GroupAttrs` (stub, typed), a typed `Logger.info(msg, vararg Attr)` (the member `info(msg, vararg Any?)` always wins over an extension).

| Idea | From | Verdict | Why |
|---|---|---|---|
| Package `gokotlin.logging` | B | reject | 0.1 naming rule |
| `jsonLogger(w) { level = LevelDebug }`, `textLogger` | A | adopt | the bound `HandlerOptions` as receiver (P10) |
| `logger { json { level = LogLevel.Info; output = SystemOutput.Stdout } }` | B | reject | nested builder and two new types; B itself says "don't create your own logging levels". `jsonLogger(stdout) { level = LevelInfo }` is the same in Go's terms |
| `logger("app")` | B | reject | slog has no logger names; the Go form is `log.With("logger", "app")`, the stub member `log.with("logger", "app")` |
| `log.info("msg", "userId" to 123)` | B | reject | `info(msg, vararg args: Any?)` is a stub member and wins over any extension, so a Kotlin `Pair` goes into Go's `...any` as a struct: slog prints `!BADKEY`, `go vet` fails (U6). Go's own idiom `log.info("msg", "userId", 123)` needs nothing; `attr("userId", 123)` is the typed form |
| `attributes { "service" to "api" }` in the logger block | B | reject | the same pair problem plus builder state; `jsonLogger(w) { }.with("service", "api", "version", "1.0")` is `Logger.With` |
| `log.with("requestId" to id)` | B | adapt: the stub member `log.with("requestId", id)` | nothing to build |
| `log.group("database") { info(..) }` | B | reject | `log.withGroup("database").run { info(..) }` is the stub's `WithGroup` plus Kotlin's `run`; a DSL function would only rename it |
| `attr(key, value)` overloads | A (Q-SLOG2) | adopt | one name for eight Go constructors; the Go names stay usable |
| `ifEnabled(level) { }` | A | adopt | |
| Custom `slog.Handler` stays possible | B | adopt | already plain interop |
| A slog package at all | A (Q-SLOG1) | adopt, small | most of the value was P-270 (done) and X4; four functions and a page |

API (not probed as a whole; P10 probed `level = LevelDebug` and a Kotlin `LogValuer`):

```kotlin
inline fun jsonLogger(w: Writer, configure: HandlerOptions.() -> Unit = {}): Logger {
    val opts = HandlerOptions()
    opts.configure()
    return new(newJSONHandler(w, opts)) // X4: today Logger? and JSONHandler?
}
inline fun attr(key: String, value: String): Attr = string(key, value)
inline fun attr(key: String, value: Long): Attr = int64(key, value)
inline fun Logger.ifEnabled(level: Level, block: Logger.() -> Unit) { if (enabled(background(), level)) block() }
```

- `jsonLogger(w) { }`, `textLogger(w) { }`.
- `attr(key, v)` for `String`, `Int`, `Long`, `Boolean`, `Double`, `Duration`, `Time`, `Any?`; Kotlin picks the most specific overload, `Any?` is `slog.Any` (also for a `LogValuer`, P10).
- `Logger.ifEnabled(level) { }` and `Logger.ifEnabled(ctx, level) { }` (explicit ctx, 0.4).

### 4.2 Before and after

Before (no slog use in genki; the stub form of probes P1, P3, P10):

```kotlin
val opts = HandlerOptions()
opts.level = LevelDebug
val log = new(newJSONHandler(stdout, opts)!!)!!
log.logAttrs(background(), LevelInfo, "run started", string("repo", repo), int64("run", id))
if (log.enabled(background(), LevelDebug)) {
    log.logAttrs(background(), LevelDebug, "tree", string("hash", treeHash(dir)))
}
```

After (not probed; `info` with an `Attr` is correct since P-270):

```kotlin
import gokotlin.slog.*

val log = jsonLogger(stdout) { level = LevelDebug }.with("service", "sentinel")
log.info("run started", attr("repo", repo), attr("run", id))
log.info("run queued", "repo", repo, "run", id) // Go's key-value form, no DSL needed
log.ifEnabled(LevelDebug) { debug("tree", attr("hash", treeHash(dir))) }
```

### 4.3 Expected Go (hand-written target)

```go
	opts := &slog.HandlerOptions{}
	opts.Level = slog.LevelDebug // P10
	// X4: today rt.NotNil around slog.New and slog.NewJSONHandler
	log := slog.New(slog.NewJSONHandler(rt.NonNil(os.Stdout, "os.Stdout"), opts)).With("service", "sentinel")
	log.Info("run started", slog.String("repo", repo), slog.Int64("run", id)) // P-270
	log.Info("run queued", "repo", repo, "run", id)
	if log.Enabled(context.Background(), slog.LevelDebug) {
		log.Debug("tree", slog.String("hash", TreeHash(dir)))
	}
```

A Go developer writes `&slog.HandlerOptions{Level: slog.LevelDebug}`; configuration blocks are field assignments, as in `gokotlin.http`.

### 4.4 API surface

```mermaid
classDiagram
  class SlogTopLevel {
    <<gokotlin.slog>>
    +jsonLogger(w, configure) Logger
    +textLogger(w, configure) Logger
    +attr(key, value) Attr
  }
  class HandlerOptions {
    <<Go slog.HandlerOptions>>
    +level Leveler
    +addSource Boolean
    +replaceAttr func
  }
  class Logger {
    <<Go slog.Logger>>
    +ifEnabled(level, block) Unit
    +ifEnabled(ctx, level, block) Unit
    +info(msg, args) Unit
    +debug(msg, args) Unit
    +with(args) Logger
    +withGroup(name) Logger
    +logAttrs(ctx, level, msg, attrs) Unit
  }
  class Attr {
    <<Go slog.Attr>>
  }
  class Level {
    <<Go slog.Level>>
  }
  SlogTopLevel ..> HandlerOptions : configure receiver
  SlogTopLevel ..> Logger : creates
  SlogTopLevel ..> Attr : creates
  Logger ..> Attr : args, P-270
  HandlerOptions ..> Level : level
```

### 4.5 Workflow

```mermaid
sequenceDiagram
  participant K as caller (inlined DSL)
  participant O as slog.HandlerOptions
  participant H as slog.JSONHandler
  participant L as slog.Logger
  K->>O: new, configure block sets fields
  K->>H: NewJSONHandler(w, opts)
  K->>L: New(handler)
  K->>L: Info(msg, key-value pairs or attrs...)
  L->>H: Enabled(ctx, level)
  H-->>L: true or false
  L->>H: Handle(ctx, record) when enabled
```

### 4.6 Prerequisites

- P-270 (X2): done.
- X4: non-null `slog.New`, `NewJSONHandler`, `NewTextHandler`.
- No X1 (no DSL function has a vararg).

### 4.7 Owner questions

None left: Q-SLOG1 (worth it) and Q-SLOG2 (`attr`) are answered in the table of 4.1.

### 4.8 Size and tickets

Size **S**. Ticket:
1. `gokotlin.slog`: `jsonLogger`, `textLogger`, `attr`, `ifEnabled`; page with the key-value form and the `Pair` warning (U6) (after X4)

## 5. `os/exec` → `gokotlin.exec`

Header `// gokt-ext-go: os/exec os io strings bufio syscall time context`, file `stdlib/ext/exec/Exec.kt`.

### 5.1 Goals and non-goals

Goals:
- A command built and configured in one block, receiver the bound `exec.Cmd` (0.1); the `Cmd` stays visible and every stub member (`run`, `start`, `wait`, `output`) works on it.
- Results without `Buffer` plumbing: `outputText()`, `combinedText()`, `runExitCode()` (no catch for a non-zero exit).
- Error details on `GoError`: `exitCode`, `stderrText` (`ExitError.Stderr`, filled by `Output`, probe P6).
- Environment: `inheritEnv(...)` = `append(os.Environ(), kv...)`; terminal: `inheritIO()`.
- Streaming: `forEachOutputLine { }`; cancellation: `terminateGracefully(grace)` (SIGTERM, then `WaitDelay`).
- Arguments are never run through a shell (A and B): a shell is `command("sh", "-c", script)`, written out.

Non-goals: shell parsing or quoting, pseudo-terminals, process groups / `SysProcAttr` (plain interop, genki `AgentProcess.kt`), supervision of long-running processes, pipelines (A and B: later; when they come, pipefail as `set -o pipefail`, old Q-EXEC1).

| Idea | From | Verdict | Why |
|---|---|---|---|
| Package `gokotlin.process` | B | reject | 0.1 naming rule |
| `command(name, args) { }`, receiver `Cmd` | both | adopt | |
| `workingDirectory = "./backend"` | B | reject | a Kotlin-only name needs a class; the Go field is `dir`, already a property of the bound `Cmd` (B's rule 3) |
| `environment { "GOOS" to "linux" }` | B | adapt: `inheritEnv("GOOS=linux", "GOARCH=amd64")` | B's own expected Go is `cmd.Env = append(os.Environ(), "GOOS=linux", "GOARCH=amd64")`; an infix `to` in a block needs a receiver class |
| `timeout = 30.seconds` | B | reject | `exec.Cmd` has no timeout; Go's form is `CommandContext` with a context whose `cancel` runs after `Wait`: `val (ctx, cancel) = parent.withTimeout(30.seconds); defer { cancel() }; command(ctx, ..)`. A property would hide the context and its cancel |
| `command(..).run().stdout`, a result object | B | reject; adapt to `outputText()` / `combinedText()` | `run()` is a stub member (it wins) and a result type is a class; the two functions mirror Go's `Output()` / `CombinedOutput()` |
| A's `Cmd.exitCode()` | A | adapt: `runExitCode()` | B: "do not conceal that a process is launched". In Go `ExitCode()` is a getter of `ProcessState` that runs nothing |
| `onStdout { }.onStderr { }.run()` | B | adapt: `forEachOutputLine { }` for stdout | two line callbacks at once need two goroutines on two pipes, or a line-splitting `io.Writer` type in `rt`; stderr goes to `stderr = ...` as in Go. A second callback is a later ticket if a program needs it |
| `inheritIO()` | B | adopt | `c.Stdin = os.Stdin`, `c.Stdout = os.Stdout`, `c.Stderr = os.Stderr`: what `go test ./...` from a build tool wants |
| `output()`, `start()`, `wait()` | B | nothing to build | stub members |
| Never through a shell; no `shell()` helper | B | adopt | `sh -c` is platform-specific and one line |
| Pipelines later | both | adopt: not planned now | |
| `outputText()` untrimmed | A (Q-EXEC2) | adopt | as Go and `readText`; callers write `.trimEnd()` |
| Writer error after the process exited is thrown | A (Q-EXEC3) | adopt | lost output is an error; genki's `hostShell` changes behaviour (5.2) |
| `GoError.exitCode`, `GoError.stderrText`, `stdinText`, `terminateGracefully` | A | adopt | |

API (not probed as a whole; P6 probed `ExitError` through `e.err is ExitError` and `Output` with stderr):

```kotlin
inline fun command(name: String, vararg args: String, configure: Cmd.() -> Unit): Cmd {
    val c = go.os.exec.command(name, *args)
    c.configure()
    return c
}

inline fun Cmd.runExitCode(): Int {
    var code = 0
    try {
        run()
    } catch (e: GoError) {
        val ee = e.err
        code = if (ee is ExitError) ee.exitCode()
            else if (`is`(e, errWaitDelay)) processState!!.exitCode()
            else throw e
    }
    return code
}

inline fun Cmd.inheritIO() {
    stdin = go.os.stdin
    stdout = go.os.stdout
    stderr = go.os.stderr
}
```

- `command(name, vararg args) { }`, `command(ctx, name, vararg args) { }` (`CommandContext`). The block is required, so a call without it is the stub's `command`.
- `Cmd.inheritEnv(vararg kv: String)`, `Cmd.inheritEnv(kv: List<String>)`; `Cmd.inheritIO()`; `Cmd.stdinText(text)` (`strings.NewReader`).
- `Cmd.outputText()`, `Cmd.combinedText()`: the output as `String`, untrimmed.
- `Cmd.runExitCode()`: runs; the status of an `ExitError` (-1 when killed by a signal), the `ProcessState` code for `exec.ErrWaitDelay`; any other error (not found, start failure, a writer error) is thrown.
- `GoError.exitCode: Int?`, `GoError.stderrText: String` (empty when stderr was not captured).
- `Cmd.forEachOutputLine { line -> }`: `StdoutPipe`, `Start`, `bufio.Scanner` loop, `Wait`; when the block throws, `Process.Kill()` and `Wait()` before the rethrow. Not named `forEachLine`: that name is in `gokotlin.fs` (P-162).
- `Cmd.terminateGracefully(grace)`: `c.Cancel = func() error { return c.Process.Signal(syscall.SIGTERM) }`, `c.WaitDelay = grace`; for ctx commands (U4).

### 5.2 Before and after

Before (`genki/.../dsl/Engine.kt:231-256`, `dsl/LocalSources.kt:31-43`, trimmed):

```kotlin
fun hostShell(ctx: Context, rt: RunRuntime, stage: String, cmd: String, env: List<String>): Int {
    val c = commandContext(ctx, "sh", "-c", cmd)
    c.dir = rt.opts.workspace
    if (env.isNotEmpty()) {
        val all = environ().toMutableList()
        all.addAll(env)
        c.env = all
    }
    c.waitDelay = 2.seconds
    val out = LineWriter("stdout", { s, l -> rt.log(stage, s, l) })
    val err = LineWriter("stderr", { s, l -> rt.log(stage, s, l) })
    c.stdout = out
    c.stderr = err
    var code = 0
    try {
        c.run()
    } catch (e: Exception) {
        val ps = c.processState ?: throw e
        code = ps.exitCode()
    }
    out.flush()
    err.flush()
    return code
}

fun action(name: String, args: Map<String, String>): String {
    val cmd = command(workspace + "/.genki/actions/" + name)
    cmd.dir = workspace
    val env = environ().toMutableList()
    for ((k, v) in args) env.add("GENKI_ARG_" + k.uppercase() + "=" + v)
    cmd.env = env
    try {
        return cmd.combinedOutput().decodeToString()
    } catch (e: Exception) {
        throw GenkiRequestError("action " + name + " failed: " + e.message)
    }
}
```

After (not probed: needs X1):

```kotlin
import gokotlin.concurrent.seconds
import gokotlin.exec.*

fun hostShell(ctx: Context, rt: RunRuntime, stage: String, cmd: String, env: List<String>): Int {
    val out = LineWriter("stdout") { s, l -> rt.log(stage, s, l) }
    val errOut = LineWriter("stderr") { s, l -> rt.log(stage, s, l) }
    val code = command(ctx, "sh", "-c", cmd) {
        dir = rt.opts.workspace
        if (env.isNotEmpty()) inheritEnv(env)
        waitDelay = 2.seconds
        stdout = out
        stderr = errOut
    }.runExitCode()
    out.flush()
    errOut.flush()
    return code
}

fun action(name: String, args: Map<String, String>): String =
    try {
        command("$workspace/.genki/actions/$name") {
            dir = workspace
            inheritEnv(args.map { (k, v) -> "GENKI_ARG_${k.uppercase()}=$v" })
        }.combinedText()
    } catch (e: GoError) {
        throw GenkiRequestError("action $name failed: ${e.message}")
    }

// B's example: a build step on the terminal
fun goTest(dir: String) = command("go", "test", "./...") { this.dir = dir; inheritIO() }.run()
```

Behaviour change for `hostShell`: an I/O error of a writer after the process exited is thrown, genki returned the exit code.

### 5.3 Expected Go (hand-written target)

```go
func HostShell(ctx context.Context, rt_ *RunRuntime, stage string, cmd string, env []string) int {
	out := NewLineWriter("stdout", func(s string, l string) { rt_.Log(stage, s, l) })
	errOut := NewLineWriter("stderr", func(s string, l string) { rt_.Log(stage, s, l) })
	c := exec.CommandContext(ctx, "sh", "-c", cmd) // X1
	c.Dir = rt_.Opts.Workspace
	if len(env) > 0 {
		c.Env = append(os.Environ(), env...)
	}
	c.WaitDelay = 2 * time.Second
	c.Stdout = out
	c.Stderr = errOut
	code := 0
	if err := c.Run(); err != nil { // P-246 error check (probe P6)
		var ee *exec.ExitError
		switch {
		case errors.As(err, &ee): // today rt.Catch[rt.GoError](err) and rt.StructOf[exec.ExitError] (P6)
			code = ee.ExitCode()
		case errors.Is(err, exec.ErrWaitDelay):
			code = c.ProcessState.ExitCode()
		default:
			rt.Check(err) // rethrown
		}
	}
	out.Flush()
	errOut.Flush()
	return code
}

func GoTest(dir string) {
	c := exec.Command("go", "test", "./...")
	c.Dir = dir
	c.Stdin = os.Stdin
	c.Stdout = os.Stdout
	c.Stderr = os.Stderr
	rt.Check(c.Run())
}
```

The Kotlin parameter `rt` is `rt_` in Go (Q161).

### 5.4 API surface

```mermaid
classDiagram
  class ExecTopLevel {
    <<gokotlin.exec>>
    +command(name, args, configure) Cmd
    +command(ctx, name, args, configure) Cmd
  }
  class Cmd {
    <<Go exec.Cmd>>
    +dir String
    +env List
    +stdout Writer
    +stderr Writer
    +waitDelay Duration
    +run() Unit
    +start() Unit
    +wait() Unit
    +inheritEnv(kv) Unit
    +inheritIO() Unit
    +stdinText(text) Unit
    +outputText() String
    +combinedText() String
    +runExitCode() Int
    +forEachOutputLine(block) Unit
    +terminateGracefully(grace) Unit
  }
  class GoError {
    <<gokotlin>>
    +exitCode Int?
    +stderrText String
  }
  class ExitError {
    <<Go exec.ExitError>>
    +exitCode() Int
  }
  ExecTopLevel ..> Cmd : creates, configure receiver
  Cmd ..> GoError : throws
  GoError ..> ExitError : err
```

### 5.5 Workflow

```mermaid
stateDiagram-v2
  [*] --> Built : command { }
  Built --> StartFailed : Start error (not found, ctx already done)
  Built --> Running : Start
  Running --> Exited : process ends, Wait returns
  Running --> Cancelling : ctx done
  Cancelling --> Exited : Cancel (Kill, or SIGTERM with terminateGracefully), WaitDelay bounds the pipe wait
  Exited --> [*] : runExitCode() gives the status, -1 when signaled
  StartFailed --> [*] : GoError thrown
```

```mermaid
sequenceDiagram
  participant K as caller (forEachOutputLine)
  participant C as exec.Cmd
  participant P as child process
  K->>C: StdoutPipe()
  K->>C: Start()
  C->>P: fork and exec
  loop scanner.Scan()
    P-->>K: one line
    K->>K: block(line)
  end
  K->>C: Wait() after EOF (or Kill, then Wait, when the block threw)
  C-->>K: nil, or ExitError thrown
```

### 5.6 Prerequisites

- **P-271 (X1)**, blocking: `command(name, vararg args)`, `inheritEnv(vararg kv)`.
- X8: `string(out)` for `outputText` / `combinedText`.
- U4 before ticket 2: a lambda assigned to `Cmd.Cancel` (`func() error`), possibly X3.
- Genki findings GK-066 and GK-067 (positive): process control already works through plain interop; this DSL is convenience, not a fix.

### 5.7 Owner questions

None left: Q-EXEC1 (pipelines), Q-EXEC2 (trim), Q-EXEC3 (writer error) are answered in the table of 5.1.

### 5.8 Size and tickets

Size **M** (core S). Tickets:
1. `gokotlin.exec`: `command { }` (+ ctx), `inheritEnv`, `inheritIO`, `stdinText`, `outputText`, `combinedText`, `runExitCode`, `GoError.exitCode` / `stderrText` (after P-271)
2. `gokotlin.exec`: `forEachOutputLine`, `terminateGracefully` (U4)

## 6. `testing` + `net/http/httptest` → `gokotlin.httptest` and `gokotlin.testing`

Two packages (merge, from B's split and the naming rule):
- `gokotlin.httptest`, header `// gokt-ext-go: net/http/httptest net/http testing io strings bytes encoding/json`, file `stdlib/ext/httptest/Httptest.kt`. Phase 1 is library-only and works with today's `@Test fun x()` (kotlin.test, ADR-0031).
- `gokotlin.testing`, header `// gokt-ext-go: testing`, file `stdlib/ext/testing/Testing.kt`. Phase 2, after X7.

### 6.1 Goals and non-goals

Goals:
- Phase 1: call a handler in-process (`handler.serve("GET", "/x") { }`, `httptest.NewRecorder`, no listening socket), with a JSON body (`serveJson`); a test server with a guaranteed `Close` (`withTestServer`); bodies as text (`bodyText()`). Middleware is tested the same way: `serve` takes any `Handler`, also a `Server.handler` after `use { }`.
- Phase 2 (X7): the Go `*testing.T` in Kotlin tests (`@Test fun x(t: T)`), subtests that survive a failing assertion (`t.subtest(name) { st -> }`), table-driven tests as a plain `for`, a test server closed by `t.Cleanup` (`t.testServer(h)`), and the stub calls that already compile (`t.cleanup { }`, `t.tempDir()`, `t.setenv`, `t.chdir`, `t.parallel()`, `t.skip(..)`, `t.helper()`, probes P6, P7).

Non-goals: an assertion library (kotlin.test stays, ADR-0031), mocking, benchmarks (`b.Loop()`) and fuzzing (later), golden-file helpers, an HTTP client DSL (OQ2), a test database. Temp directories come from `gokotlin.fs` (`withTempDir`) or `t.tempDir()`.

| Idea | From | Verdict | Why |
|---|---|---|---|
| `test("addition works") { }` at the top level | B | reject | Kotlin has no top-level statements, and `go test` finds `func TestXxx(t *testing.T)` statically: the compiler would have to invent Go names from strings, or a runtime registry would replace `go test`'s discovery. `@Test fun additionWorks()` (ADR-0031) is the form |
| `expect(x).toBe(5)`, `toBeGreaterThan`, `toContain`, `expect { }.toThrow<T>()` | B | reject | kotlin.test is the stdlib's assertion API (ADR-0031): `assertEquals`, `assertTrue`, `assertFailsWith<T> { }`. `expect()` returns a wrapper object (a class); B's Go uses `t.Errorf`, which goes on after a failure, while an assertion stops the test: two vocabularies with different semantics |
| Table-driven `cases(case(1, 2, 3)) { a, b, expected -> }` | B | reject; adapt to a `for` over a list of a data class with `t.subtest(c.name)` | `case` / `cases` need one generic type per arity; the plain loop is Go's `for _, tt := range tests` |
| Nested `test { test { } }` subtests | B | adapt: `t.subtest(name) { st -> }` | maps to `t.Run` (both) |
| `cleanup { }`, `temporaryDirectory()`, `parallel()`, `skip("..")` | B | adopt as the stub calls on `t` (phase 2) | `t.cleanup { }`, `t.tempDir()`, `t.parallel()`, `t.skip(..)` compile today (P6, P7); no DSL functions |
| `gokotlin.http.testing` | B | adapt: `gokotlin.httptest` | 0.1 naming rule; ADR-0038 #1; it needs nothing of `gokotlin.http` |
| `app.request { get("/hello/Alice"); header(..) }` | B | adapt: `app.serve("GET", "/hello/Alice") { header.set(..) }` | the block configures the bound `http.Request` (B's rules 2 and 3); a builder needs state before the request exists (a class); `get` is the route function of `gokotlin.http` |
| `json(mapOf(..))` in the request block | B | adapt: `serveJson(method, target, value) { }` | sets `Content-Type: application/json` and the marshalled body |
| `response.status`, `response.body` | B | adapt: `rec.code` (Go field), `rec.bodyText()` | the recorder stays the Go `*httptest.ResponseRecorder` |
| `expect(response) { status(201); header(..) { }; json<User> { field("name").toBe(..) } }` | B | reject | an assertion DSL plus reified class decoding (0.5); `assertEquals(201, rec.code)`, `rec.bodyText().decodeJson(User())` with `gokotlin.json` |
| Middleware tests | B | adopt (no new function) | `server { routes { .. }; use { w, r, next -> .. } }.handler!!.serve(..)`; note that `use` is on `Server`, not on `ServeMux` |
| `testServer { get(..) }` with cleanup through `t.Cleanup` | B | adapt: phase 1 `withTestServer(handler) { srv -> }`; phase 2 `t.testServer(handler)` | B's `t.Cleanup` is the Go-owned shape of 0.3 and replaces A's `testServerUntilReturn` |
| `httptest.NewTLSServer` | B | nothing to build | the stub `newTLSServer(h)` and `srv.client()` |
| `apiClient { baseUrl = .. }`, `client.get<List<User>>("/users")` | B | reject here | an HTTP client DSL is `gokotlin.http` scope (OQ2); `get<List<User>>` is reified decoding (0.5) |
| `testDatabase()` | B | reject | 1.1 |
| `rt.Subtest` in `rt`, not a compiler special case | A (Q-TEST2) | adopt | a plain `t.run` stays plain (documented: a failing assertion in it ends the test binary) |
| `@Test fun x(t: T)`, explicit parameter | A (Q-TEST1) | open: OQ1 | an ADR-0031 amendment and a compiler change |

API (phase 1 not probed as a whole; P8 ran `newRecorder`, `newRequest`, `newServer(HandlerFunc { })` under `gokt test`):

```kotlin
inline fun Handler.serve(method: String, target: String, body: String, configure: Request.() -> Unit = {}): ResponseRecorder {
    val req = newRequest(method, target, go.strings.newReader(body))
    req.configure()
    val rec = newRecorder()
    serveHTTP(rec, req)
    return rec
}
inline fun Handler.serveJson(method: String, target: String, value: Any?, configure: Request.() -> Unit = {}): ResponseRecorder {
    val req = newRequest(method, target, go.bytes.newReader(go.encoding.json.marshal(value)))
    req.header.set("Content-Type", "application/json")
    req.configure()
    val rec = newRecorder()
    serveHTTP(rec, req)
    return rec
}
inline fun ResponseRecorder.bodyText(): String = body!!.string()
inline fun <R> withTestServer(handler: Handler, block: (Server) -> R): R {
    val srv = newServer(handler)
    val result = try { block(srv) } finally { srv.close() }
    return result
}
```

- `Handler.serve(method, target) { }` (no body: `nil` reader), `Handler.serve(method, target, body) { }`, `Handler.serveJson(method, target, value) { }`; the block configures the request (headers).
- `ResponseRecorder.bodyText()`; `Response.bodyText()` (`io.ReadAll` + `Body.Close()`, the close dropped, 0.2). Not `text`: `gokotlin.http` has `ResponseWriter.text` (P-162).
- `withTestServer(handler) { srv -> }` (`httptest.NewServer`, `srv.Close()` on every way out).
- Phase 2, in `gokotlin.httptest`: `T.testServer(handler): Server` = `srv := httptest.NewServer(h); t.Cleanup(srv.Close)`.
- Phase 2, in `gokotlin.testing`: `T.subtest(name) { st -> }` over a new `rt.Subtest(t, name, f)`, which runs `t.Run(name, func(st *testing.T) { defer rt.TestRecover(st); f(st) })`. A Kotlin `defer { }` in the lambda cannot do it: `recover` works only in the directly deferred call (`rt/testing.go:22`). Declared `external` with an inline extension wrapper, as `contextWithCancel` / `Context.withCancel` in `gokotlin.concurrent`.

### 6.2 Before and after

Before (`genki/src/test/.../api/ApiTestSupport.kt:44-74`, trimmed):

```kotlin
fun withApi(block: (ApiEnv) -> Unit) {
    val dir = mkdirTemp("", "genki-api-")
    try {
        val store = openStore(dir + "/genki.db")
        val srv = newServer(apiMux(store, dir))
        try {
            block(ApiEnv(store, dir, srv))
        } finally {
            srv.close()
            store.close()
        }
    } finally {
        removeAll(dir)
    }
}

fun call(method: String, url: String, token: String, body: String): HttpReply {
    val req = newRequest(method, url, newReader(body.toByteArray()))
    req.header.set("Authorization", "Bearer " + token)
    req.header.set("Content-Type", "application/json")
    val resp = Client().`do`(req)
    val text = readAll(resp.body).decodeToString()
    return HttpReply(resp.statusCode, text)
}
```

`call` never closes `resp.body`.

After, phase 1 (not probed):

```kotlin
import gokotlin.fs.withTempDir
import gokotlin.httptest.*

fun withApi(block: (ApiEnv) -> Unit) = withTempDir("genki-api-") { dir ->
    val store = openStore("$dir/genki.db")
    try {
        withTestServer(apiMux(store, dir)) { srv -> block(ApiEnv(store, dir, srv)) }
    } finally {
        store.close()
    }
}

// most API tests need no server: the mux is called in-process
fun callMux(mux: Handler, method: String, target: String, token: String, body: String): HttpReply {
    val rec = mux.serve(method, target, body) {
        header.set("Authorization", "Bearer $token")
        header.set("Content-Type", "application/json")
    }
    return HttpReply(rec.code, rec.bodyText())
}

// B's example in phase 1 terms
@Test
fun greeting() {
    val app = newServeMux { get("/hello/{name}") { w, r -> w.text("Hello ${r.pathValue("name")}") } }
    val rec = app.serve("GET", "/hello/Alice")
    assertEquals(200, rec.code)
    assertEquals("Hello Alice", rec.bodyText())
}
```

After, phase 2 (not probed: needs X7 and `rt.Subtest`; the Go model is `tests/e2e/http_dsl/game_test.go`):

```kotlin
import gokotlin.testing.*

class Case(val name: String, val hits: Int, val want: Int)

@Test
fun scoring(t: T) {
    for (c in listOf(Case("hit", 3, 30), Case("miss", 0, 0))) {
        t.subtest(c.name) { st ->
            st.parallel()
            assertEquals(c.want, score(c.hits))
        }
    }
}
```

### 6.3 Expected Go (hand-written target)

```go
func CallMux(mux http.Handler, method string, target string, token string, body string) *HttpReply {
	req := httptest.NewRequest(method, target, strings.NewReader(body))
	req.Header.Set("Authorization", "Bearer "+token)
	req.Header.Set("Content-Type", "application/json")
	rec := httptest.NewRecorder()
	mux.ServeHTTP(rec, req)
	return NewHttpReply(rec.Code, rec.Body.String())
}

func Scoring(t *testing.T) { // X7
	for _, c := range []*Case{NewCase("hit", 3, 30), NewCase("miss", 0, 0)} {
		rt.Subtest(t, c.Name, func(st *testing.T) {
			st.Parallel()
			if _t1 := Score(c.Hits); c.Want != _t1 {
				panic(rt.NewAssertionError(rt.Ptr("expected:<"+strconv.Itoa(c.Want)+"> but was:<"+strconv.Itoa(_t1)+">"), nil))
			}
		})
	}
}

func TestScoring(t *testing.T) { // generated wrapper, as golden test_hooks
	defer rt.TestRecover(t)
	Scoring(t)
}
```

### 6.4 API surface

```mermaid
classDiagram
  class HttptestTopLevel {
    <<gokotlin.httptest>>
    +withTestServer(handler, block) R
  }
  class Handler {
    <<Go http.Handler>>
    +serve(method, target, configure) ResponseRecorder
    +serve(method, target, body, configure) ResponseRecorder
    +serveJson(method, target, value, configure) ResponseRecorder
  }
  class ResponseRecorder {
    <<Go httptest.ResponseRecorder>>
    +code Int
    +bodyText() String
  }
  class Response {
    <<Go http.Response>>
    +bodyText() String
  }
  class Server {
    <<Go httptest.Server>>
    +url String
    +close() Unit
  }
  class T {
    <<Go testing.T, phase 2>>
    +subtest(name, block) Boolean
    +testServer(handler) Server
    +cleanup(f) Unit
    +tempDir() String
    +context() Context
  }
  Handler ..> ResponseRecorder : serve
  HttptestTopLevel ..> Server : creates, closes
  T ..> Server : testServer, closed by t.Cleanup
  Server ..> Response : http client call
```

### 6.5 Workflow

```mermaid
sequenceDiagram
  participant G as go test
  participant W as TestScoring (generated)
  participant F as Scoring(t)
  participant S as rt.Subtest
  participant R as t.Run goroutine
  G->>W: t
  W->>W: defer rt.TestRecover(t)
  W->>F: Scoring(t)
  loop each case
    F->>S: rt.Subtest(t, name, f)
    S->>R: t.Run(name, ...)
    R->>R: defer rt.TestRecover(st), f(st)
    R-->>S: AssertionError panic becomes st failure, not a crash
  end
  F-->>W: return
  W-->>G: pass or fail
```

### 6.6 Prerequisites

- Phase 1: none; `gokotlin.fs` for temp directories in the example (the user imports it; an extension does not depend on another).
- Phase 2: **X7** (`@Test fun x(t: T)`, ADR-0031 amendment, OQ1), a new `rt.Subtest`, X4 (`T.Context` non-null).

### 6.7 Owner questions

- **OQ1** (was Q-TEST1) and **OQ2** (was Q-TEST3), see the end of the spec. Q-TEST2 is answered in the table of 6.1.

### 6.8 Size and tickets

Size **M** (phase 1 S, phase 2 M). Tickets:
1. `gokotlin.httptest` phase 1: `serve`, `serveJson`, `bodyText` (recorder and response), `withTestServer`; page with the middleware example
2. X7: `@Test fun x(t: T)` (ADR-0031 amendment, after OQ1)
3. `gokotlin.testing`: `rt.Subtest` and `T.subtest`; `gokotlin.httptest`: `T.testServer` (after 2)

## 7. Summary

### 7.1 Table

| Item | Value | Size | Prerequisites | Order |
|---|---|---|---|---|
| P-270 (X2) | high: silently wrong Go for a struct into `...any` | M | - | done |
| P-248 (X6) | readability of every block-scoped DSL | - | - | done |
| P-271 (X1) | high: unblocks every DSL function with `vararg` (sql, exec) | M | - | in progress |
| json (2.8 #1) | high: every JSON site loses `ptr` / bytes noise; probed, no compiler work | S | none | 1 |
| httptest phase 1 (6.8 #1) | high: every API test, in-process `serve` without a socket | S | none | 2 |
| X4 non-null entries, one ticket | med: removes `!!` on sql, slog, testing calls | S | - | 3 |
| sql (1.8 #1, #2) | high: genki's store layer, `NullXxx` and transaction boilerplate; fixes the open tx on a non-local return | M | P-271, X4 | 4 |
| fs files and lifetimes (3.8 #1) | med: text, atomic write, temp dirs, `mkdirAll`; plain interop already works | S | none | 5 |
| exec core (5.8 #1) | high for genki: four sites, exit code and stderr plumbing | S | P-271 | 6 |
| slog (4.8 #1) | low-med: no genki use; P-270 gave most of the value | S | X4 | 7 |
| X7 + testing phase 2 (6.8 #2, #3) | high: `*testing.T`, crash-safe subtests, table tests, `t.testServer` | M | OQ1, X4 | 8 |
| exec streaming (5.8 #2) | med: `forEachOutputLine`, graceful stop | S | U4 | 9 |
| X3 + fs walk (3.8 #2, #3) | med: genki's hand-rolled recursive walk | M | X3 | 10 |
| X5 + `decodeJson<T>`, `queryValue<T>` (2.8 #2, 1.8 #3) | med: sugar over the target forms | M | X5 | 11 |
| X8 polish | readability only | S | - | any time |
| not planned | pipelines, JSON tree helpers, caller-scoped names, a second exec line callback, an HTTP client DSL (OQ2) | - | a program that needs them | - |

### 7.2 Order and reasons

1. **json**, then **httptest phase 1**: B's first priorities, both without any compiler prerequisite; json is probed (P11) and exercises the ticket template for a new ext package.
2. **X4**: small, removes `!!` noise before sql, slog and testing freeze their signatures.
3. **sql**, once P-271 lands: the highest value for genki (A); B rated it medium only because of the design risk, which this spec resolves (scan stays explicit, B's transaction Go).
4. **fs files and lifetimes**, then **exec core**: fs has no prerequisite; exec waits on P-271 like sql.
5. **slog**: small, low value now that P-270 is done; mostly a docs page.
6. **X7 + testing phase 2**: a compiler change and an ADR amendment, after the owner answers OQ1 and after phase 1 has shown what tests need.
7. **exec streaming**, **X3 + walk**, **X5**: features with one user each, or sugar over working forms.

### 7.3 Decisions taken in the merge

1. Package names follow the last element of the Go path (`gokotlin.slog`, `gokotlin.exec`, `gokotlin.httptest`); B's topic names are rejected (old Q-S1). Only a rename if the owner prefers topics.
2. No caller-scoped names (`closeAtReturn`, `tempDirUntilReturn`, `testServerUntilReturn`); block scope plus P-248 tails plus `t.Cleanup` (old Q-S2).
3. Cleanup that only releases drops its error (Go's `defer x.Close()`); a close that completes a write is checked (old Q-S3, Q-SQL2).
4. `transaction { }` is block-scoped with B's Go: `defer tx.Rollback()` after `Begin`, no `done` flag (old Q-SQL1).
5. Row mapping stays `scan(ptr(x))`; by-name column access is rejected (B's `row.long("id")`).
6. `queryFirst` / `queryFirstOrNull` over `Rows`, not `queryOne` and not a catch of `ErrNoRows` around the user's block.
7. sql tests run on `modernc.org/sqlite` in e2e, as `gin_sqlite` (old Q-SQL3).
8. `value.toJson()` is an extension (old Q-JSON3); `decodeJson(target)` fills the target (old Q-JSON2); `fromJson<T>()` for classes is rejected (0.5).
9. JSON tree helpers are not planned (old Q-JSON1).
10. fs: no `move` (old Q-FS1), the walk visitor returns `GoError?` (old Q-FS2), modes `0o644` / `0o755` (old Q-FS3); `mkdirAll(path)` and `walkFiles` are added from B.
11. slog: a small package with `attr` (old Q-SLOG1, Q-SLOG2); Go's key-value form instead of B's `Pair`s.
12. exec: `runExitCode()` instead of `exitCode()`; `inheritIO()` from B; output untrimmed (old Q-EXEC2); a writer error after exit is thrown (old Q-EXEC3); pipelines later with pipefail (old Q-EXEC1).
13. testing: no assertion library and no `test("name") { }`; httptest is its own package and ships first; `rt.Subtest` instead of a compiler special case (old Q-TEST2).
14. The X4 entries are one ticket.

## Owner questions (answered 2026-12-13)

The owner accepted the recommendations when the spec was turned into tickets P-276..P-293 (2026-12-13): OQ1 explicit parameter `@Test fun x(t: T)` (P-284), OQ2 yes, an HTTP client as its own ticket after json and httptest (P-292), OQ3 the order of 7.2 (the index section "Stdlib workflow DSLs" in `tickets/README.md`). The original questions follow.

- **OQ1** (was Q-TEST1) Phase 2 of testing needs the Go `*testing.T` in Kotlin: `@Test fun x(t: T)` (explicit parameter, ADR-0031 amendment, compiler change X7), a receiver `fun T.x()`, or no `T` at all (kotlin.test only, no subtests)? Recommendation: explicit parameter; ADR-0031 rejected only a hidden one, and the Go signature is the same.
- **OQ2** (was Q-TEST3, plus B's `apiClient { baseUrl }`) Should `gokotlin.http` get a client part (`client { baseUrl = .. }.get(path)`, a body as text or JSON target)? It is outside the six packages of this spec. Recommendation: yes, as its own ticket after json and httptest, with the target form `get(path, User())` instead of B's `get<List<User>>()`.
- **OQ3** (new: A and B ordered the work differently) Is the order of 7.2 right: json and httptest first (no compiler work, B), sql and exec as soon as P-271 lands (genki value, A)? Recommendation: yes.

Answered by the merge (see 7.3): Q-S1, Q-S2, Q-S3, Q-SQL1, Q-SQL2, Q-SQL3, Q-SQL4, Q-JSON1, Q-JSON2, Q-JSON3, Q-FS1, Q-FS2, Q-FS3, Q-SLOG1, Q-SLOG2, Q-EXEC1, Q-EXEC2, Q-EXEC3, Q-TEST2.
