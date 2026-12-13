# P-308 · Small redundancies in the Go of the inlined DSLs (GK-116)

| Field | Value |
|---|---|
| Stage / WP | genki findings (gokotlin-findings.md, v0.8.0-alpha) |
| Depends on | — |
| Route | major |
| Spec | docs/spec/08-stdlib-dsls.md (expected Go, §x.3); P-291 |

## Goal
The three patterns read as hand-written Go.

## Scope
- in:
  1. spread into an inline `vararg`: `command(ctx, "git", *args.toTypedArray()) { }` gives `_t1 := slices.Clone(append([]string{}, args...))` then `exec.CommandContext(ctx, name, _t1...)` and a `name := "git"` temporary. Expected `exec.CommandContext(ctx, "git", args...)` (one copy at most: `toTypedArray` copies, the spread copies again; the inline parameter `name` is a constant and needs no local)
  2. `inheritEnv("K=V")` gives `all := rt.Ptr(append([]string{}, os.Environ()...)); *all = append(*all, _t2...); cmd.Env = *all` (golden `exec_dsl.go:63`). Expected `cmd.Env = append(os.Environ(), "K=V")`, by a simpler `inheritEnv` body in `stdlib/ext/exec/Exec.kt` or by the lowering
  3. `forEachRow` / `queryAll` / `queryFirstOrNull`: `rows.err()?.let { throw it }` (`stdlib/ext/sql/Sql.kt:27,41,56`) gives `_t1 := rt.WrapError(rows.Err()); if _t1 != nil { panic(_t1) }` (golden `sql_dsl.go`) where the other DSL calls use `rt.Check(rows.Err())`
- out: behaviour changes (each rewrite keeps the same copies where Kotlin semantics need them: a spread of an array the callee may keep)

## Acceptance criteria
- [x] goldens `exec_dsl`, `sql_dsl` rewritten with the shorter Go; a case for the spread of `toTypedArray()` into an inline vararg
- [x] no `rt.WrapError(...)` + `panic` pair left in the DSL goldens where `rt.Check` fits
- [x] Definition of Done (CLAUDE.md) satisfied (item 3: no dead code from lowerings)

## Notes
Patterns 2 and 3 are visible in the current goldens; pattern 1 is from the genki report. Fix in the stdlib source first (cheapest), in the lowering only where the pattern is general.

## Completion note (2026-12-13)
- Summary:
  1. Spread into an inline `vararg` (`compiler/backend` `ReturnableBlocks`, `IrToGo`): the vararg argument whose one element is the spread of a new copy of a `val` / parameter (`*args.toTypedArray()`, `*arr.copyOf()`: an intrinsic whose template is `append($R{}, $0...)`) is spliced into the inner call like the stable elements of P-291 (`freshSpread`), but only where the copy runs before anything else of the body (`spreadFirst`: the statements before the call declare effect-free values, the call's receiver / earlier arguments / earlier elements are effect-free, the read is no loop / lambda / branch, and a Go variadic takes the spread alone). `IrToGo.newSlice`: a slice the expression makes itself (literal, `make`, `append` to a literal) gets no `slices.Clone` (vararg value, spread into a Kotlin function that writes), and a non-leading spread of `append([]T{}, xs...)` inside `append` is `xs` (`copiedFrom`). The `name := "git"` / `args := _t3` locals: an inlined parameter of the callee aliasing an inliner temporary (`tmp2`) was blocked by a nested inlined call's own `tmp2` (`declares`), though a temporary's Go name is its own `_t<n>` (`goTemporary`); a parameter that a user lambda names (`preferred`) or a lambda parameter keeps its name. Go: `exec.CommandContext(ctx, "git", append([]string{}, args...)...)`, one copy (Kotlin's `toTypedArray`; Go may keep the slice it is given).
  2. `inheritEnv` (`stdlib/ext/exec/Exec.kt`): `env = gokotlin.internal.appendToFresh(go.os.environ(), *kv)` / `appendAllToFresh(environ(), kv)`, two new internal intrinsics (`stdlib/src/gokotlin/InternalHelpers.kt`, `&append($0, $1)` / `&append($0, $1...)`, for a list nothing else holds). The template engine (`IntrinsicCodegen`, `IntrinsicHoles.spread`) takes a vararg with a spread as the last argument of a builtin `append(...)` (`append(x, xs...)`, no copy: append copies), and `append(f())` of no element is `f()` (go vet's appends check). Go: `c.Env = append(os.Environ(), "GOKT_EXEC_K=v1")`; `rt.Ptr` of the old body was ADR-0004 (a `MutableList` local stored into a `MutableList` property is shared, Q767).
  3. `rows.err()?.let { throw it }` (`stdlib/ext/sql/Sql.kt`, 25 sites) and `forEachLine`'s `scanner.err()` check (`stdlib/ext/fs/Fs.kt`) are `gokotlin.internal.checkGoError(x.err())`, one `external` binding of `rt.Check` with an `error` parameter in `stdlib/src/gokotlin/InternalHelpers.kt` (review: a top-level `rtCheck` in both `Fs.kt` and `Sql.kt` broke the P-162 check `StdlibExtCheckTest`, two star-imported extensions with one name): `rt.Check(rows.Err())`. Same exception as before for a Go error (`NewGoError`) and for a `GoError`; a Kotlin exception that a driver written in Kotlin returns as the error is now thrown as it is (as `rt.Check(rows.Scan(..))` already did), not wrapped in a `GoError`. No general `x?.let { throw it }` lowering: for user code that would change the thrown object (`catch (e: GoError)`).
- Deviations: the spread keeps the copy of `toTypedArray` (`append([]string{}, args...)...`, not `args...` of the ticket; Q765 for the owner). The mixed form `command(ctx, "git", "-C", repo, *args.toTypedArray())` keeps `_t1 := append([]string{"-C", repo}, args...)` (a Go variadic takes no mix; the copy of the copy is gone). `exec_stream`'s `scanError` (stored, thrown after the `finally`) keeps `rt.WrapError` + `panic`: `rt.Check` does not fit there.
- Findings: Q765 (copy of `toTypedArray` into a Go variadic), Q766 (`*&c.Args` reads), Q767 (`rt.Ptr` box of a `MutableList` stored into a Go slice field), Q768 (`slices.Clone(kv)` / list-literal locals that `append` makes redundant).
- Tests: new golden `inline_vararg_fresh_spread` (`git` / `goArgs` / `copied` spliced; negatives: mixed elements, a caller's array, a body that changes the list first (`addThenCount` prints 2 and `[p, q, late]`), a read in a loop, a Kotlin callee that writes its vararg (`zeroFirstOf` leaves `nums` as is); `inheritEnv` with constants, a spread, a mix, a list, none); unit test `IntrinsicSpreadTest` (5 cases). Goldens rewritten: `exec_dsl`, `sql_dsl`, `fs_dsl`, `fs_walk`, `httptest_dsl`, `slog_dsl`, `inline_unit_nonlocal_return`, `sync_withlock_readable`, `inline_member_generic_reified_safe_cast` (every diff reviewed, no `.out` changed); `gokt/` re-synced (5 files, `this := x` locals gone).
- Docs: `docs/dialect.md` (spread of a new array, inline vararg paragraph, sql `rt.Check(rows.Err())`, `forEachLine` row). Docs site left to the sentinel.
- Verification (review round): `:compiler:driver:checkStdlibExt` PASS; `goldenTest -Pcase=` sql_dsl, fs_dsl, fs_walk, inline_unit_nonlocal_return PASS, `.go` byte-identical.
- Verification: `goldenTest` on 110 targeted cases (DSL, vararg, inline, scope-function, sequence, stdlib, alias-pattern cases) PASS after `-PupdateGolden`; `:compiler:backend:test` PASS; `e2eTest -Pcase=sql_dsl` PASS; `launcherSync` (diff reviewed). Not run: full `goldenTest`, `launcherCheck`, `build` (sentinel gate).
