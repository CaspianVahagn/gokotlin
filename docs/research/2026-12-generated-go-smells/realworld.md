# Smells in the generated Go of gokt-realword (gen/, 0.18.0-alpha, 4000 lines, 1288 of them `//line`)

No wrong result found. Counts: `gen/**/*.go` (there are no `_test.go`), go/ast script (scan/main.go) plus grep/regex. Line numbers: current `gen/`.
Verification: hand edits for findings 4, 5 (map) and 7 in a copy (`realworld/e`): gofmt clean, `go build` + `go vet` pass. No tests exist in `gen/`, so behaviour was argued, not tested. Benchmarks: `realworld/b` (-count=6, 1 core).

| # | smell | count (sites / funcs) | kind | gain | id |
|---|---|---|---|---|---|
| 1 | `joinToString` is a `+=` loop, not `strings.Join` | 3 / 3 | speed, allocs | 20 elements: 1465 -> 278 ns, 39 -> 2 allocs; 3: 162 -> 89 ns, 5 -> 2 | new |
| 2 | inline parameters bound to temporaries used once (`_t1 := q.tx`, const string, `r.Context()`) | 91 of 196 temp definitions (56 q.tx/q.ctx, 15 const strings, 20 Context) | readability | readability only | new (family of Q675, P-450) |
| 3 | `transaction { }` as value: IIFE + `var _t` + `result :=` + `_t = result` + `response := _t` | 16 value sites + 2 Unit, 18 handlers | readability | readability only | new |
| 4 | `?: ""` / `?: 0` is 7 lines with a temporary; `map[k] ?: zero` is comma-ok + if/else | 16 `*p ?: ""` + 3 other pointer / 8+2 funcs; 3 map sites / 1 | readability | readability only (same lookups) | new |
| 5 | inlined nullable chains build and re-test one pointer per step | `request_page` 89 lines for 3; 3 `query() ?: ""` in one handler | readability, size | readability only: boxes stay on the stack (-m) | partly Q604, Q601 |
| 6 | `val v = f() ?: jump` is `_t := f(); if _t == nil {..}; v := _t` | 13 | readability | readability only | new |
| 7 | `removePrefix` not `strings.TrimPrefix`; `trim('-')` is `strings.Trim(s, string([]rune{'-'}))` | 2 + 1 | readability, speed (trim) | trim 10.8 -> 3.9 ns, 0 allocs both | new |
| 8 | Go struct result boxed and dereferenced at once: `_t3 := rt.Ptr(slog.String(..))` ... `*_t3` | 11 / 2 (accesslog, recovery), about 22 temporaries | readability | readability only: no heap escape (-m) | new (near Q669, Q790) |
| 9 | copy loops and `listOf(x) + ys` through a temporary slice | 3 sites (Main drop(1), 2 in Queries) | readability, allocs (1 slice each) | not measured | new; the spread copy is Q765 |
| 10 | dead control flow around `return@wrap` inside `catch`: `for {..; if _t1 {break}; break}`, one-case type switch `case rt.Throwable:`, `_t1 = nil` in recover | 1 + 1 + 1 | readability | readability only | left of P-450; near Q611 |
| 11 | `x in '0'..'9'` in `while (a && ..)` breaks the condition into `for { var _t1 bool; if .. else ..; if !_t1 {break} }` | 1 | readability | measured same speed (7.7 vs 7.9 ns, 17 digits) | near Q830 |

## 1. joinToString -> strings.Join
Kotlin `sqlite/Queries.kt:81` `List(n) { "?" }.joinToString(", ")`, `:354` `where.joinToString(" AND ")`, `User.kt:23`.
Go `sqlite/Queries.go:162-174` (also `User.go:58-70`, ListArticlesWithFilters):
```go
result_1 := ""; _t1 := len(result)
for i := 0; i < _t1; i++ { if i > 0 { result_1 += ", " }; result_1 += result[i] }
return result_1
```
Wanted `return strings.Join(result, ", ")` (with prefix/postfix: `prefix + strings.Join(..) + postfix`).
Condition: element type is exactly `String` (not null, not CharSequence), no transform. Counterexample: `List<String?>` must print "null"; `List<Int>` needs conversion. With a transform: `strings.Builder` (not measured). Emitter: `stdlib/src/kotlin/collections/Join.kt:8` and `Iterables.kt:169` (a `List<String>` intrinsic/overload, or a backend rewrite). Size S.

## 2. Temporaries for inline parameters
Kotlin `Queries.kt` `tx.queryFirstOrNull(ctx, "SELECT $USER_COLUMNS ..", email) { user() }`; `Article.kt` `db.transaction(r.context()) {`.
Go `Queries.go` (every query method):
```go
_t1 := q.tx
_t2 := q.ctx
_t3 := "SELECT " + userColumns + " FROM users WHERE email = ?"
rows := rt.NonNil(rt.Must(_t1.QueryContext(_t2, _t3, email)), "sql.Tx.QueryContext")
```
and `_t1 := r.Context(); tx := rt.Must(db.BeginTx(_t1, nil))`.
Wanted `q.tx.QueryContext(q.ctx, "SELECT ..", email)`, `db.BeginTx(r.Context(), nil)`.
Condition: argument is a constant expression, or a `val` field / never-reassigned local or parameter reached through stable receivers, and the parameter is read once, outside lambdas/loops. A call (`r.context()`) only if it is the first thing with effects at the use site and every value read before it there is stable. Counterexample: `var t = a.tx; f(t) { a.tx = other }`; `inline fun g(x: Int) { log(); use(x) }; g(next())` must run `next()` first. Emitter: `lower/InlinePhase.kt` / `codegen/GoTidy.kt`, `TempNames.kt` (not traced). Size M.

## 3. transaction { } value
Kotlin `Article.kt:131` `val response = db.transaction(r.context()) { ...; article.response(..) }`.
Go `Article.go:367-396`:
```go
var _t2 *ArticleResponseBody
func() {
    defer tx.Rollback()
    ...
    result := ArticleRow_response(..)
    rt.Check(tx.Commit())
    _t2 = result
}()
response := _t2
```
Wanted
```go
response := func() *ArticleResponseBody {
    defer tx.Rollback()
    ...
    result := ArticleRow_response(..)
    rt.Check(tx.Commit())
    return result
}()
```
Condition: try/finally initialises a declaration, no `return`/`break`/`continue` leaves the try body (in an IIFE `return` would only leave the closure), no catch that needs a named result. If the block is the last statement of a function, no IIFE at all. Related sites: the `{ }` around a Unit transaction (`Article.go:558`, `Comment.go`), and `ListArticlesWithFilters` (`Queries.go:~980-999`, IIFE with `_t9 = out` around `queryAll`). Emitter: `lower/ExpressionToStatementLowering.kt` / `codegen/TryShapes.kt`. Size M.

## 4. Elvis with a constant default
Kotlin `Article.kt:77` `authorBio ?: ""`; `:218-221` `tagsMap[it.id] ?: emptyList()`, `favoritedMap[it.id] ?: false`.
Go `Article.go:171-198`, `:766-806`:
```go
_t10, ok := favoritedMap[it.Id]
var _t11 bool
if !ok { _t11 = false } else { _t11 = _t10 }
```
Wanted for the map: `favorited := favoritedMap[it.Id]`. For pointers: `var bio string; if a.AuthorBio != nil { bio = *a.AuthorBio }`, or one inlinable rt helper `rt.OrElse(a.AuthorBio, "")`. The helper also removes the hoisting this forces on earlier arguments (`_t5`/`_t6 := article.CreatedAt.Format(..)` in PostArticles/PutArticles).
Condition: map form only if the default is Go's zero value of V and V is non-nullable (not `-0.0`; a nil slice is not `emptyList()`). Helper only for constants / side-effect free reads, because it evaluates the default eagerly. Counterexample: `?: compute()`, `?: error(..)`. Emitter: `ExpressionToStatementLowering.kt`, `codegen/OptReads.kt` (not traced). Size M (map case S).

## 5. Nullable chains
Kotlin `Article.kt:197` `query("limit")?.let { parseInt64(it) }?.takeIf { it > 0 } ?: 20L`.
Go `Article.go:594-682`: `_t1 *string` -> `_t2 *int64` -> `_t4 *int64` (`else { _t4 = nil }`, `_t5 > int64(0)`) -> `limit`, then `*_t4`.
Wanted
```go
var limit int64 = 20
if q.Has("limit") { if n := ParseInt64(q.Get("limit")); n != nil && *n > 0 { limit = *n } }
```
Condition: each intermediate has one consumer which is the next `?.` / `?:`, so the nil tests can be threaded into one nest; default constant (else emit it on every null path through a flag). Counterexample: an intermediate that is also stored or captured; a default with effects duplicated into several branches. Also `conv-of-literal` `int64(0)` (4 sites) is noise. Emitter: inline + ExpressionToStatement. Size L. `else = nil` is Q604.

## 6. Elvis-jump copy
Kotlin `val article = queries.getArticleBySlug(slug) ?: apiError(404, ..)`.
Go `_t3 := queries.GetArticleBySlug(slug); if _t3 == nil {..}; article := _t3` -> `article := ...; if article == nil {..}`.
Condition: the jump branch is Nothing and reads no outer variable named like the new one. Counterexample: `val x = f() ?: return x` with an outer `x` (same class of bug as P-366). The `*_t1` form (14 sites) needs its temporary. Size S.

## 7. removePrefix / trim
Kotlin `Main.kt:272` `header.removePrefix(TOKEN_PREFIX)`, `Article.kt:36`, `:21` `.trim('-')`.
Go `Main.go:597-606`: `text := header; var _t2 string; if strings.HasPrefix(text, tokenPrefix) { _t2 = text[len(tokenPrefix):] } else { _t2 = text }` (the line just above already proved the prefix).
Wanted `auth.ParseToken(strings.TrimPrefix(header, tokenPrefix), jwtSecret)`; `strings.Trim(s, "-")`.
`removeSuffix` -> `strings.TrimSuffix` likewise. TrimPrefix is equivalent for every input. Trim: only when all vararg chars are constants; a spread array stays. Emitter: `stdlib/src/kotlin/text/Strings.kt:278` (the body is written for constant receivers, an intrinsic does not have that problem), `:428` trim. Size S.

## 8. Boxed Go struct that is dereferenced at once
Kotlin `Main.kt` `log.infoContext(.., attr("latency", ..), ..)`.
Go `Main.go:427`: `_t3 := rt.Ptr(slog.String("latency", _t2))` ... `log.InfoContext(_t1, "accessed", *_t3, *_t5, ..)`; the last argument is already unboxed (`slog.Int("bytes", _t14)`), so the form exists.
Wanted `log.InfoContext(r.Context(), "accessed", slog.String("latency", ..), slog.String("method", r.Method), ..)`.
Condition: the pointer's only use is the dereference for a by-value Go parameter; then hold the value, keeping evaluation order. Counterexample: the Attr stored in a val that is also compared by identity or passed as pointer. Emitter: `codegen/GoCalls.kt`. Size M.

## 9. Copy loops
`Main.go:~80-95` `args.drop(1)`: 14 lines, `for i := start; i < _t1; i++ { result = append(result, args[i]) }` -> `append(result, args[start:]...)`.
`Queries.go:429-447`, `:839-857` `listOf<Any?>(followerId) + followedIds`: `_t1 := []any{followerId}; for _, x := range _t1 { args = append(args, x) }` -> `args = append(args, followerId)` (identical element type: `append(args, _t1...)`; different types keep the loop).
Condition: keep a fresh backing array (never `append` onto the source). Size S.

## 10. Recovery middleware
Kotlin `Main.kt:236-250` (`return@wrap` inside `catch`).
Go `Main.go:459-545`: `for { ...; var _t1 bool; func(){..}(); if _t1 { break }; break }` -> no loop and no flag (the lambda's end follows the try, so a `return` out of the recover closure is enough). `switch e := rt.ToThrowable(_t2).(type) { case rt.Throwable:` -> `e := rt.ToThrowable(_t2)` (nil cannot occur after `!= nil` on recover). `AuthenticateOptional` `Main.go:650`: `_t1 = nil` in the recover branch: the result is still zero because the only assignment is the statement that panicked (keep it if the try body assigns more than once). Emitter: `lower/ReturnableBlocks.kt`, `codegen/TryShapes.kt`. Size S.

## 11. Range test inside &&
Kotlin `Article.kt:34` `while (i < s.length && s[i] in '0'..'9') i++`. Go `Article.go:50-70`.
Wanted `for i < len(s) && strutil.CharAt(s, i) >= '0' && strutil.CharAt(s, i) <= '9' { i++ }` or a short helper. Condition: the operand is cheap and pure (an index read of an immutable String is; its panic is excluded by the left operand). Counterexample: `next() in 1..9`. Emitter: `lower/RangeContainsLowering.kt`. Size S.

## Known, seen again (no new ticket)
- `try { dec.decode(..) } catch (e: GoError)` is an IIFE with defer/recover instead of `if err := ..; err != nil` (`User.go` Request_decodeBody): Q679.
- `rt.NonNil(rt.Must(..QueryContext..))`, `rt.NotNil(rt.WrapError(sql.ErrNoRows))` (7 sites, WrapError of a sentinel is never nil): checked boundary, Q691.
- `createdAt := &time.Time{}` + `&createdAt` in scans: Won't fix P-399. `tagsMap map[int64]*[]string`: Q817.
- `append([]any{}, args...)` for `*args.toTypedArray()` (4 sites): Q765.

## Checked and fine
Data classes: none in this app, so no unused equals/hashCode/toString/copy. No unused top-level functions. Handlers are otherwise shorter than the Go reference (its `if err != nil` + encodeErrorResponse blocks become one `Guarded` recover). `guarded`/`Guarded` type switch reads well. `for range` / range loops over slices are used; `map` chains have preallocated capacity. `rt.Ptr` in request_page and slog attrs does not escape. `NewX` constructor functions and `rt.RegisterClassName` inits (7, private request classes, probably never observed but not provable through `any`): small, not worth a ticket. ResponseRecorder `Write`/`Write_` twin with `defer rt.CatchGo`: the price of an io.Writer override, not measured.

## Not checked
Run-time behaviour and allocations under load (no tests in gen/, no server run), Kotlin test sources, `rt` internals (stack capture per ApiException in InitThrowable, `AsPtrOrNil` box per request in `Request_getUserId`), PGO/inlining budgets, `//line` accuracy.

App note (not a compiler finding): `query()` parses `r.URL.Query()` anew on every call (5 times in the article list).
