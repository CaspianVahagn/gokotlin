# P-272 · Several Go calls in one error-checked `try`, `defer c.Unlock()` on a user receiver (the shapes P-248 left out)

| Field | Value |
|---|---|
| Stage / WP | readable Go output (after P-248) |
| Depends on | P-248 |
| Route | major |
| Spec | docs/adr/0006-exception-hierarchy.md (amendment P-246, extension P-248), docs/dialect.md#try-without-the-closure-p-246-adr-0006-amendment |

## Goal
The two `try` shapes of P-248's list that P-248 did not do, because each needs a decision and a measurement first: a body with several Go calls that
return an `error`, and a `finally` that calls a method on a user variable.

## Scope
- in: an error check (shape A) whose body has several Go calls with an `error` and safe statements between them: one `if err != nil` per call, the catch
  duplicated or moved into a local func (`handle := func(err error) T { ... }`): measure both on the goldens and genki (lines of Go, readability) and pick
  one; the catch must see the same exception, and a `return` / `break` / `continue` in it must stay a plain jump (a local func cannot `break` the caller's
  loop: such a catch keeps the closure or is duplicated).
- in: `defer c.Unlock()` (no `func() { ... }()`) for a `finally` that is one call of a method without arguments on a user `val` or a parameter (P-246 does it
  for the lowering's `_t<n>` temporaries and `this` only). `defer` evaluates the receiver and the method value when it is registered, so the rule needs:
  a receiver no code can change between the `defer` and the end (a `val`, a parameter; not a `var`, not a field `c.mu`), a Go type whose method value
  cannot panic at registration (a pointer to a struct of the program or of a Go package with the method declared on it, not an interface that may be nil,
  not a method promoted through an embedded pointer), and a value receiver only when nothing can change the struct in between.
- out: anything that changes which exceptions a catch sees (ADR-0006 amendment rules stay).

## Deliverables
- `compiler/backend` (TryShapes, IrToGo)
- goldens per shape plus negatives; the ADR-0006 amendment extended

## Acceptance criteria
- [x] golden `try_error_checks` extended with a two-call body (and negatives: an unsafe statement between the calls, a jump in the catch); every `.out` unchanged
- [x] a golden with `defer c.Unlock()` on a parameter / `val`, and negatives (a `var` receiver, a field receiver, an interface receiver)
- [x] the measurement (goldens, genki) in the completion note
- [x] Definition of Done (CLAUDE.md) satisfied (docs site: edits listed below, not made in this tree)

## Notes
Split out of P-248 (2026-12-13). The P-248 completion note lists what P-248 did (inlined `try`s, nested tails, `val n = try { f() } catch` without the copy).

## Completion note
- Date: 2026-12-13
- Summary:
  - **Shape A, several Go calls.** `TryShapes.errorCheck` accepts a body with several statements that hold a Go call with a thrown `error` (`ErrorCheck.sites`);
    every other statement is still `safeStatement` (the P-246 predicate, unchanged). `IrToGo.checkSite` prints one check per call, recursively: a catch
    that cannot complete gives flat checks one after the other; a catch that completes puts the rest after a call into the `else` of its check, the next
    check is an `else if`. **Decision: the catch is copied, not moved into `handle := func(err error) ...`** (measurement below): the copy is the Go idiom,
    keeps `return` / `break` / `continue` plain jumps in every copy, and on the goldens it is as short or shorter; the local func is shorter only for long
    catches, cannot `break` / `continue` the caller, and has no form for a catch that returns on some paths only. Limits (`copyable`, `hides`): the copies add
    at most 4 statements (`(calls - 1) * size`, an `if` / `when` = 1 + its branches); no loop (one Go label per function), `try`, lambda, local function or
    class in the catch; no declaration of the body before the last call whose Go name is a local the catch uses (a later copy would be in its scope). Otherwise
    the closure stays (or shape B where the `try` ends a function).
  - **Shape B, `defer c.M()`.** `TryShapes.deferredCall` replaces P-125's rule on the Go name (`_t...` / `this`) in `IrToGo.deferFinally`: one call of a
    method without arguments (no extension receiver, type arguments, `suspend`, accessor, `super`, fake override) on a `val` (not `lateinit`) or a parameter
    read as it is and not stored into in the `try`; the method declared with a pointer receiver on the struct the value points to (final class of the
    program, Go stub struct with `recv = "pointer"`, no `via`, no `error`; stdlib classes that `TypeMapper.mapFq` maps to a pointer). IrToGo still checks
    the Go: one statement `x.M()` without arguments. Negatives: `var`, field, interface, inherited method, value receiver (golden `try_defer_receiver`).
  - **Silently wrong before, fixed:** the old name rule took a user `var` whose Go name starts with `_t`: `var _tag = Gate("tag-1"); try { _tag = Gate("tag-2") }
    finally { _tag.leave() }` printed `leave tag-1` with the compiler before this change (this tree's CLI, built before the edit; the rule dates from P-125); Kotlin prints `leave tag-2`.
    Golden `try_defer_receiver` `underscored`; CHANGELOG "Fixed".
- Changed golden `.go` (every pre-existing `.out` unchanged): `try_error_checks` (`TwoCalls`: two checks instead of the tail handler; new functions after
  `main`, `.kt` / `.out` extended at the end, so the old lines and `//line`s stay), `try_tail` (`defer c.Unlock()` x2), `mutex` (`defer m.Unlock()` x3),
  `concurrent_sync` (`defer mu.Unlock()`), `concurrent_named_imports` (`defer mu.Unlock()`, `defer rw.Unlock()`, `defer rw.RUnlock()`), `go_field_writes`
  (`defer server.Close()` on a `*httptest.Server`). New golden
  `try_defer_receiver` (`.out` written by hand from Kotlin semantics before the first run; the Go matched it).
- Measurement (`/tmp/p272/scripts/count.sh`: lines, closures called at once, deferred func literals; the extended `.kt` built with this tree's CLI before
  and after the change):

  | Golden / project | lines | closures called at once | `defer func() {` | `err != nil` checks |
  |---|---|---|---|---|
  | `try_error_checks` (extended `.kt`) | 707 -> 696 (505 -> 484 without `//line`) | 7 -> 3 | 18 -> 11 | 10 -> 25 |
  | `try_defer_receiver` | 335 -> 323 | 7 -> 7 | 10 -> 7 | 0 |
  | `try_tail`, `mutex`, `concurrent_sync`, `concurrent_named_imports`, `go_field_writes` | -8, -12, -4, -12, -4 | 0 | -2, -3, -1, -3, -1 | 0 |
  | genki (copy, `gokt-jvm build --no-cache`) | 30346 -> 30322 | 81 -> 81 | 196 -> 190 (6 x `defer x.Close()`) | 14 -> 14 |

  Copy vs local func, per multi-call check of `try_error_checks` (Go lines without `//line`, catch of C lines, k calls: copy k(C+2), local func
  (C+2)+3k): `TwoCalls` 8 vs 10, `SumThree` 12 vs 13, `Pair` 4 vs 6, `Digits` 4 vs 6 and `SameNames` 2 x (4 vs 6) (catch lines in the `if` chain), `SumPairs` 16 vs no form (its
  catch has `break` / `continue`). The copy is shorter whenever (k-1)(C+2) < 3k, which the size limit keeps true for nearly every accepted catch. genki has
  no `try` with several Go calls whose other statements are safe (its multi-call bodies call Kotlin code), so shape A changes nothing there; shape B turns
  6 deferred func literals into `defer d.Close()` / `defer store_.Close()` / `defer docker_.Close()`; the genki copy `go build ./...` passes.
- Deviations: the acceptance's negative "a jump in the catch" is a positive here: with the copy a `break` / `continue` / `return` stays a plain jump in
  every copy (`sumPairs`); the negatives of the golden are an unsafe statement between the calls (`unsafeBetween`), a catch too long to copy (`bigCatch`), a
  loop in the catch (`loopInCatch`) and a body declaration that hides a local of the catch (`shadowedTwo`, which keeps shape B); `sameNames` shows that a
  name shared with another `try` of the function only moves the declaration into the `else` of its check. ADR-0006 section "Extension (P-272, 2026-12-13)".
- Docs site (not edited in this tree): `guide/exceptions.mdx` (the error-check section: several calls, the `sumPairs` example; the `finally` section:
  `defer g.Leave()` and its conditions), `decisions/exceptions.mdx` (P-272 next to P-246 / P-248). `docs/dialect.md` and the ADR are updated here.
- Findings: none new (no `Q` rows).
- `gokt/`: `launcherSync` rewrote `Aot.go` and `Delegate.go` only, with P-248's `code` alias of the error-check value (`var code int` for `var _t4 int`),
  which this copy had not synced yet; nothing of P-272 changes the launcher's Go (its `finally` blocks close Go values whose `Close` returns an `error`, or
  fields).
- Verification (agent, in the copy `gokotlin-P-272`, one case per `goldenTest -Pcase=` invocation): every golden / debug case whose `.kt` has `try`,
  `finally`, `use`, `withLock`, `withRLock` or `runCatching` (113 cases, including the brief's list and `try_defer_receiver`) -> all pass after
  `-PupdateGolden` of the six changed cases above (re-run without it: pass); `debugger_tour` debug stage pass. `launcherSync` as above. genki copy
  (`/tmp/p272/genki-after`, `gokt-jvm build --no-cache`): `go build ./...` and `go vet ./gen/...` pass. Not run (sentinel's gate): full `goldenTest`,
  `e2eTest`, `build`, `launcherCheck`. The brief's `try_finally` golden does not exist (no such case directory).

