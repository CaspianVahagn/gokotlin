# P-135 · Coroutine papercuts left by P-27..P-36

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 (split from P-134) |
| Depends on | — |
| Route | scout |
| Priority | low (owner 2026-12-08): pick up only when nothing else is open |
| Spec | docs/open-questions.md (Q248, Q251, Q253, Q254, Q256, Q259, Q261, Q263, Q264, Q267, Q269, Q279), [ADR-0029](docs/adr/0029-coroutines-on-goroutines.md) |

## Goal
Close the small coroutine gaps that the P-27..P-36 completion notes recorded as "post-POC", one by one, or keep each one as a documented diagnostic.

## Scope
- in: the rows listed above. Each row ends as a fix with a golden, or as `drop (<reason>)` in the open-questions table with the reason in dialect.md.
- out: the scheduler and cancellation design of ADR-0029 (a new ADR if it changes).

## Acceptance criteria
- [x] every listed Q row is `resolved (P-135)` or `drop (<reason>)`; none is left as `post-POC`
- [x] each fix has a golden case or a diagnostic golden
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Q253: Unit twins of generic builders. Q254: package-level `ctx` and `context` names. Q256: no widening adapter for suspend function values. Q259: `joinAll` of a list of `Deferred`. Q261: `kotlin.coroutines.cancellation` alias. Q263/Q264: `delay` and timeouts. Q267/Q269: `Mutex` and `Channel` details. Q279: `async { throw }` of `Deferred<Nothing>`.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: fixed with golden `coroutines_papercuts`: Q254 (`GoNames`: unexported package-level `ctx` / `context` are `ctx_` / `context_`), Q256 (`IrToGo.funcAdapter` handles suspend function types, forwards `ctx`), Q259 (`Collection<Job>.joinAll()` inline Kotlin; the spread form stays a diagnostic), Q261 (typealias `kotlin.coroutines.cancellation.CancellationException`), Q264 (`currentCoroutineContext()` template `ctx`), Q267 (`Mutex(locked)`, `rt.NewMutexLocked`; `owner` dropped), Q279 (`TypeMapper.typeArgument`: `Nothing` is `struct{}`). Already done earlier: Q248 (P-28, rt tests), Q253 (Unit twins exist for every builder). Dropped with reason: Q251 (no JVM artifact on the classpath), Q263 (no `kotlin.time.Duration`), Q269 (cancellable Mutex = ADR-0029 Open decision 7 (b)); in the CHANGELOG Won't fix list and dialect.md.
- Deviations from ticket/spec (+ ADR link): none. Q267's `owner` parameters are dropped (reentrancy check not in the subset).
- Findings / open questions added to docs/open-questions.md: none. The 12 rows moved to docs/close_questions.md.
- Verification: see the scout report (goldenTest, backend tests, checkStdlib, rt go test).
