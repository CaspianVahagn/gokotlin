# P-14 · e2e: multi-package REST app on gin + modernc.org/sqlite

| Field | Value |
|---|---|
| Stage / WP | S5 (plan), post-POC goal |
| Depends on | R-01, S8-02 (multi-package output), S5-10 (e2e runner) |
| Route | research → scout |
| Spec | docs/spec/00-decisions.md; docs/dialect.md "Calling Go (S5-07)", "Go packages and stubs"; docs/adr/0009-go-binding-stubs.md; tickets/done/S5-10-*.md, tickets/done/S8-02-*.md |

## Goal
A realistic gokotlin program, spread over several Kotlin packages and directories, serves a JSON REST API with **gin** (`github.com/gin-gonic/gin`) backed by **SQLite** through `database/sql` and the pure-Go driver **`modernc.org/sqlite`**, and is tested end to end. Where gokotlin cannot do this today, this ticket is the goal: the missing pieces are found, fixed or split into tickets, until the e2e test passes.

Owner request 2026-12-02.

## Scope
- in: `tests/e2e/gin_sqlite/` (new) Go module project, picked up by `./gradlew e2eTest` (S5-10 runner, offline: `GOPROXY=off`, SKIP when a module is not in the module cache). Versions already in the local module cache: gin **v1.12.0**, modernc.org/sqlite **v1.60.1**
- in: sources in **several directories and Kotlin packages**, more than one file per package where natural, e.g.
  - `src/main/kotlin/app/Main.kt` - `fun main`: open the DB (`DB_PATH` env, default `:memory:`), migrate, start gin on `PORT` (default 8080)
  - `src/main/kotlin/app/model/Todo.kt`, `.../model/Errors.kt` - data class `Todo(id: Long, title: String, done: Boolean)`, a sealed result/error type
  - `src/main/kotlin/app/store/TodoStore.kt`, `.../store/Schema.kt` - `database/sql` over the sqlite driver: create table, insert (returning the id), list, get by id, update `done`, delete; `rows.Scan` into locals; errors from Go (`sql.ErrNoRows`) mapped to Kotlin
  - `src/main/kotlin/app/web/Router.kt`, `.../web/Handlers.kt` - `fun newRouter(store: TodoStore): *gin.Engine` with `GET /todos`, `GET /todos/:id`, `POST /todos` (JSON body bound with `ShouldBindJSON` into a `@GoTag` class), `PATCH /todos/:id`, `DELETE /todos/:id`; 404 / 400 with a JSON error body; a middleware (e.g. a request counter or header) to cover `gin.HandlerFunc` / `c.Next()`
- in: `tests/e2e/gin_sqlite/app_test.go` (Go, like `tests/e2e/http_server/server_test.go`): builds the router from the generated package (`example.com/gin_sqlite/gen/app/web`, in-memory DB), drives it with `httptest`, asserts status codes and JSON bodies of a create → list → get → update → delete → 404 flow and a bad-request case; `go test -race ./...`
- in: every gap found on the way. For each one, in this order of preference:
  1. small and inside existing interop machinery (a stub/binding case, a conversion, a naming case): fix it here, with a golden case or a stub test
  2. larger (a new language/interop feature, e.g. a Go blank import for the driver, generic Go APIs, function-typed parameters such as `gin.HandlerFunc`, `map[string]any` as `gin.H`, variadic `...any` with pointers for `Scan`): an ADR if it is a dialect decision, a `docs/dialect.md` entry, and either the fix here (if it is needed for the goal and fits) or a new ticket `P-<n>` in `tickets/tbd/` linked from this one
  Never work around a gap in the e2e sources by dropping the feature it needs, unless the workaround is what a gokotlin user would idiomatically write anyway; record any workaround.
- out: CGO (`mattn/go-sqlite3`), ORMs, gin's HTML templates, TLS, the IntelliJ plugin

## Deliverables
- `tests/e2e/gin_sqlite/` (new): `go.mod` (+ `go.sum`), sources as above, `app_test.go`
- compiler / stubgen / rt / bind changes needed for the gaps fixed here, each with a golden case or unit test
- `docs/dialect.md` sections for every user-visible capability added (e.g. side-effect imports of Go packages)
- ADR(s) (next free number) for dialect decisions
- new tickets for gaps not fixed here; `docs/open-questions.md` rows for findings

## Acceptance criteria
- [x] `./gradlew e2eTest -Pcase=gin_sqlite` passes (`go test -race ./...` green), offline with the cached modules
- [x] the sources use at least three Kotlin packages in separate directories, and at least one package has two or more files
- [x] the generated Go: `gofmt -l` empty, `go vet ./...` clean, readable (CLAUDE.md DoD 3), `//line` mappings present
- [x] `gokt run` in `tests/e2e/gin_sqlite` starts the server (manual check: `curl localhost:8080/todos` returns `[]`); documented in the ticket's completion note
- [x] every gap met is fixed (with tests) or has its own ticket in `tickets/tbd/` and a row in `tickets/README.md`; the completion note lists them
- [x] `./gradlew check :cli:test e2eTest` green (the other e2e projects and all golden cases unchanged unless a fix intentionally changes them, then `-PupdateGolden` with a reviewed diff)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Start with a spike: write the app in idiomatic gokotlin, run `gokt build`, and catalogue every diagnostic and wrong output before fixing anything. Put the catalogue into this ticket (a "Gap catalogue" section) so the owner sees what blocked.
- The database/sql driver registers itself in an `init` of `modernc.org/sqlite`; Go needs `import _ "modernc.org/sqlite"`. gokotlin has no blank import yet: likely a dialect addition (e.g. a file annotation naming Go packages to import for side effects) - ADR.
- Related open interop limits: P-11 (Q145, Q152, Q156-Q166, Q168), docs/dialect.md "Not yet" list under Calling Go (generic Go functions/types, function values that return `error`, `[][]byte`).
- gokt-bind binds only the packages the sources import; modernc.org/sqlite itself should not need a stub beyond what the side-effect import requires. Watch the bind cache size and time for gin's dependency graph (transitive packages: Q-rows of P-11).

## Gap catalogue (phase 1 spike, 2026-12-02)

Phase 1 state (before the phase 2 fixes marked in the table): the app (`tests/e2e/gin_sqlite/`, packages `app`, `app.model` (2 files), `app.store` (2 files), `app.web` (2 files)) compiles with `gokt build`, the generated Go is `gofmt`-clean and `go vet`-clean, `./gradlew e2eTest -Pcase=gin_sqlite` passes (`go test -race`). **One thing was still a workaround in phase 1**: `app_test.go` imported `_ "modernc.org/sqlite"` itself (gap 1); without it `gokt run` fails at the first request with `sql: unknown driver "sqlite"`. Bind of gin (+ transitive packages `net/http`, `html/template`, `crypto/tls`, `encoding/xml`, `mime/multipart`, ...) takes about 7 s cold, 736 KB of cache, 12 stub files, no omissions that the app needs.

`go.mod` note: `go mod tidy` cannot run offline (gin's tests need `google.golang.org/protobuf` v1.36.10 that is not cached): use `GOWORK=off GOFLAGS=-mod=mod GOPROXY=off go mod tidy -e`, then re-add the `rt` require that `-e` drops and `require google.golang.org/protobuf v1.36.11 // indirect` so that `go list -m all` (used by the binder) resolves offline.

| # | Problem (diagnostic / wrong Go) | Kotlin construct | Go API | Size | Status / proposed fix |
|---|---|---|---|---|---|
| 1 | `sql: unknown driver "sqlite" (forgotten import?)` at run time; Kotlin cannot write `import _ "modernc.org/sqlite"` | `openDb` calls `sql.open("sqlite", path)` | `database/sql` driver registration in `init` | **large** (dialect decision, ADR) | **fixed (phase 2)**: `@file:GoBlankImport`, ADR-0013, golden `blank_import`, `CliTest` |
| 2 | `Unresolved reference 'go'` for `import go.github.com.gin-gonic.gin.*`: the stub package is `go.github.com.gin_gonic.gin` (`-` is sanitized to `_`) and the import resolver compared the unsanitized module path | `import go.github.com.gin_gonic.gin.*` | modules with `-` in the path | small | **fixed**: `GoBindings.requiredModule` compares the sanitized names and falls back to `go list -e <module>/...` for a package below the module; documented in dialect.md |
| 3 | `Argument type mismatch: actual type is '(Context) -> Unit', but 'HandlerFunc' was expected`, `Passing value as a vararg is allowed only inside a parenthesized argument list`; the stub wrote `external class HandlerFunc { operator fun invoke(c: Context) }` | `r.get("/todos", { c -> ... })`, `r.use({ c -> ... c.next() })` | `gin.HandlerFunc` (`func(*Context)`), `...HandlerFunc` | small | **fixed**: stubgen writes a named func type without methods (and with a conversion-free, error-free signature) as `typealias HandlerFunc = (Context) -> Unit`; Go takes the func literal as is. Tests: `StubGeneratorTest` (two cases). A trailing lambda for a `vararg` is a Kotlin rule: write `r.get(path, { c -> ... })`, or a function reference `::listTodos` |
| 4 | **wrong Go, silently**: `val id = idOf(c) ?: return fail(c, 400, "bad id")` and `if (x) return fail(...)` in a `Unit` function generated a bare `return`; the `fail` call vanished (the handler answered nothing) | `return unitCall()` | any | small | **fixed** in `IrToGo.ret` (the call is emitted as a statement before the `return`); golden `return_unit_call` |
| 5 | `unsupported: operator kotlin.Long.toString is not supported on kotlin.Long` | `counter.n.toString()` | - | small | **fixed**: `Operators.member` handles `toString()` of Int/Long/Short/Byte/Boolean/Char/Double/Float like a string template; golden `primitive_to_string` |
| 6 | `case *model.missing:` in another package (does not compile): the Go type of an `object` is unexported (S3-03) | `when (r) { is Missing -> ... }` over a sealed type of another Kotlin package | - | medium | **fixed (phase 2)**: the Go type of a public object is exported (`MissingType`) in multi-package projects; the diagnostic is gone; `CliTest` cross-package `is` / `->` runs; the e2e uses `object Missing : Lookup` |
| 7 | `unsupported: nested class in Lookup (a class inside a class is not supported yet)` | `sealed class Lookup { class Found(...) : Lookup() }` | - | medium/large | open: ticket P-15 (Q184); the e2e uses top-level subclasses of a `sealed interface` |
| 8 | `unsupported: object Missing that extends a class (S3-06 follow-up)` | `object Missing : Lookup()` | - | medium | open: ticket P-16 (Q185); the e2e uses `sealed interface` |
| 9 | `unsupported: @GoIntrinsic of mapOf: no Go type for the result of mapOf` | `mapOf("error" to msg, "n" to 1)` (value type is the intersection `Comparable<*> & Serializable`) | `gin.H` / `map[string]any` as `c.JSON(code, obj any)` | small/medium | **fixed (phase 2)**: `Comparable<*>` is `any` in `backend/TypeMapper`; golden `mixed_map_literal`; the e2e error body is `mapOf("error" to message, "status" to status)` |
| 10 | `Initializer type mismatch: expected 'H', actual 'Map<String, Int>'`: `gin.H` (a named map type with a method `MarshalXML`) is an opaque `external class H` | `val h: H = mapOf(...)`, a parameter of type `H` | `gin.H` | medium | **fixed (phase 2)**: stubgen writes `typealias H = Map<String, Any?>` (Go-side hook methods dropped, rule in ADR-0013); `StubGeneratorTest`; the e2e uses `val body: H` |
| 11 | none: `rows.Scan(dest ...any)` with `ptr(id)`, `ptr(title)` works (`rows.Scan(&id, &title, &done)`), `db.QueryRow(...).Scan`, `res.LastInsertId()`, `res.RowsAffected()`, `defer { rows.close() }` | - | `database/sql` | - | works unchanged |
| 12 | none: `sql.ErrNoRows` + `errors.Is`: ``import go.errors.`is` `` and `` `is`(e, errNoRows) `` in a `catch (e: GoError)` gives `errors.Is(rt.ErrorOf(e), sql.ErrNoRows)` | - | `errors.Is` | - | works unchanged |
| 13 | none: `c.shouldBindJSONResult(body)` (`ShouldBindJSON` into a `@GoTag` class), `c.param`, `c.json(code, obj)`, `c.header`, `c.next()`, `c.status`, `new()`, `Engine.run(addr)`, `StatusOK` constants (`go.net.http`, keep the Go case) | - | gin | - | work unchanged; `e.message` of a `GoError` is `String?` (Kotlin rule) |
| 14 | tooling: `go list -m all` in the binder needs `GOWORK=off` (tools set it) and, offline, a resolvable module graph (see the `go.mod` note above) | - | - | small | documented here; `go mod tidy` is not usable offline for gin (its tests need protobuf) |
| 15 | pre-existing, not P-14: `./gradlew :compiler:driver:test` has 4 failing tests (`DriverTest`, `ExpressionLoweringTest`, `IsolationTest`, `LineCoverageTest`) that read `tests/golden/<case>.kt` (S8-04 moved the cases into `tests/golden/<case>/`); `check` stops at that task | - | - | small | fixed by S8-12 (not by this ticket) |

### Proposed designs for the open large gaps

**D1 - side-effect import of a Go package (gap 1; ADR-0013, `docs/dialect.md`)**
- Surface: a file annotation `@file:GoBlankImport("modernc.org/sqlite")` (class `GoBlankImport` in package `gokotlin` next to `GoTag`, `@Target(FILE)`, repeatable). The file that opens the database carries it (`store/Schema.kt`); one annotation per Go package.
- Go: `import _ "modernc.org/sqlite"` in the Go file generated from that Kotlin file (`gen/app/store/Schema.go`); Go runs the package `init` once per program, so which file carries it is irrelevant as long as the package is linked.
- Compiler: the annotation text is read from `IrFile.annotations` in `IrToGo` (IR API, allowed in `backend`); `ImportRegistry` gets `blank(path)` (a `GoImport(path, "_")`, always printed, never dropped by the "unused qualifier" filter, sorted with the others). The driver checks the path before codegen: it must be a standard package or inside a module of `go.mod` (`go list <path>`), else a `GoktDiagnostic` `.kt:line:col`. No bind of the package (nothing to call).
- Tests: golden `blank_import` with a std package that needs no module (`@file:GoBlankImport("time/tzdata")`, then `time.loadLocation`-free program), a `CliTest` case for an unknown path (diagnostic, no `gen/`), and the e2e (`app_test.go` loses its own `_ "modernc.org/sqlite"`; `gokt run` serves `/todos`).
- Alternatives rejected: an unused `import go.modernc.org.sqlite.*` (Kotlin drops unused imports, and a bound stub of the driver package would be generated for nothing); a `sql.register`-style helper (the driver is registered in its own `init`).
- Size: medium (about 1 day: annotation + registry + driver check + docs + ADR).

**D2 - testing for an `object` of another package (gap 6, Q180)**
- Today an object is a Go type `none` plus the exported accessor/variable `None`. The type switch needs the type.
- Option A (preferred): in a `when` over a sealed type, an object branch becomes `case *model.NoneType` where the type of a public object is exported in a multi-package project (`type NoneType struct{}`; golden output for single-package projects stays unchanged). Option B: lower `is None` to the equality `x == model.None` (the object is a singleton) and keep the type switch only for classes: needs `whenStmt` to emit an `if`-chain mixing both. Decide A vs B in the ADR; the diagnostic stays until then.
- Tests: golden multi-package case (needs a `tests/cli/` fixture, goldens are single-package) and the existing `CliTest` negative case turned positive.

**D3 - `gin.H`, `mapOf` with mixed values (gaps 9, 10)**
- `mapOf("a" to "x", "n" to 1)`: in `TypeMapper` map an intersection / `Comparable<*>` / `java.io.Serializable` upper bound of a type argument to Go `any` (Kotlin's inferred supertype of a mixed list or map), and make the diagnostic name the type (`no Go type for Map<String, Comparable<*> & Serializable>; write mapOf<String, Any>`). Size: small, in `backend/TypeMapper`; golden `mixed_map_literal`.
- `gin.H`: stubgen writes a named map type as `typealias H = Map<String, Any?>` when its methods are dropped from the stub (the methods stay callable through Go only: `MarshalXML`), i.e. an alias for a named map/slice type whose methods are not needed by Kotlin callers; open point for the ADR: dropping methods silently vs. listing them in an `// omitted:` comment. Size: small once the rule is decided. With it `val h: H = mapOf(...)` and `fun f(h: H)` work and the Go conversion is the identity (a `map[string]any` literal is assignable to `gin.H`).

**Sizing of the language gaps (gaps 7, 8)** - nested classes: a class inside a class is the Go type `Outer_Inner` with the same constructor rules; most of `ClassCodegen` keys on top-level `IrFile.declarations` (`GoNames` entries, `isUserClass`), so this touches the naming table and sealed-subclass discovery: medium/large, own ticket (post-POC), not needed for P-14. An object that extends a sealed class (gap 8) needs the base-struct embedding of S3-06 for objects: medium, own ticket.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: `tests/e2e/gin_sqlite/` is a multi-package REST app (Kotlin packages `app`, `app.model`, `app.store`, `app.web`; two files each in model, store and web) on gin v1.12.0 and `database/sql` + `modernc.org/sqlite` v1.60.1, with `app_test.go` (httptest: create, list, get, patch, delete, 404, bad requests, middleware counter; `go test -race`). Fixed on the way: hyphenated module paths in `import go.…`, named func / map / slice types as typealiases (`HandlerFunc`, `gin.H`), `return unitCall()` dropping the call (wrong Go), `Long.toString()`, `Comparable<*>` as `any` for mixed `mapOf`, exported object types across packages, and the new `@file:GoBlankImport` for the driver import.
- Manual `gokt run` check: in `tests/e2e/gin_sqlite`, `PORT=18080 gokt run` (the default port is 8080; 18080 only avoided a clash) then `curl localhost:18080/todos` returned `[]`; a `POST /todos {"title":"a"}` returned `{"id":1,"title":"a","done":false}` and the next `GET /todos` listed it.
- Deviations from ticket/spec (+ ADR link): [ADR-0013](../../docs/adr/0013-go-blank-import-and-plain-named-types.md) (blank import annotation, object type export, plain named types as typealiases, `Comparable<*>` as `any`). Workarounds that remain in the e2e sources, because the features are separate tickets: the subclasses of the sealed `Lookup` are top-level classes of a `sealed interface` ([P-15](P-15-nested-classes.md), nested classes) and `Missing` is an object of a `sealed interface`, not of a sealed class ([P-16](P-16-object-extends-class.md)). Handlers are passed as `{ c -> … }` in the parentheses (a Kotlin rule for a `vararg`).
- Findings / open questions added to docs/open-questions.md: Q180-Q185 (all with dispositions: Q180-Q183 resolved here, Q184 P-15, Q185 P-16).
- Verification: `./gradlew check :cli:test e2eTest --rerun-tasks --no-build-cache` green (147 golden cases, 5 e2e projects incl. `gin_sqlite`); `git diff --stat tests/golden` empty (no existing golden changed; two new cases `blank_import`, `mixed_map_literal`, plus phase 1 `return_unit_call`, `primitive_to_string`); `gofmt -l gen` empty and `GOWORK=off go vet ./...` clean in `tests/e2e/gin_sqlite`.
