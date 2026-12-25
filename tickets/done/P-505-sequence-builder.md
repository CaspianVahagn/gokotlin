# P-505 · `sequence { yield(x) }` and `iterator { }`

| Field | Value |
|---|---|
| Stage / WP | S6 (stdlib) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md; `docs/research/2026-12-stdlib-audit/README.md` |

Decided by the owner on 2026-12-25: ADR-0023 and ADR-0029, amendments.

## Goal
A sequence can be written with `yield` / `yieldAll` (closes Q214 for sequences).

## Notes
Research: `docs/research/2026-12-stdlib-audit/adr-sequences.md` (A1-A4, experiments E1-E4). A Go `iter.Seq` is a push function: `sequence { yield(1) }` is `func(yield func(int) bool) { if !yield(1) { return } }`, without a coroutine and without a `ctx`. The reason in ADR-0023 (no suspend lambdas) is out of date.

## Scope
- in: `yield` in loops, branches, `try`, lambdas of inline functions; `yieldAll` of a collection, a sequence and an iterator; infinite sequences; an early end by the consumer (`take`, `first`): code behind the last `yield` does not run
- in: a `catch` around a `yield` never sees an exception of the consumer (also `use { }` and `runCatching`)
- in: `@RestrictsSuspension` on `SequenceScope`, so that `delay()` in the block is Kotlin's own error
- in: helper functions on `SequenceScope` (A2), `finally` on an early stop (A3); a `yield` in a `finally` is a diagnostic
- out: `iterator { }`, `seq.iterator()`, `asIterable()` (A4: they need `iter.Pull`, and nobody would call `stop`); their message names a way out and no longer says that the dialect has no suspend functions

## Acceptance criteria
- [x] The probes below give the result of JVM Kotlin (`docs/research/2026-12-stdlib-audit/audit.py`), except where the ticket names a documented difference; a golden holds them, with empty input, the failing case and its exception
- [x] Generated Go is readable: inline loops or a `slices` / `maps` / `strings` call, no leftover calls of inlined functions, no reflection
- [x] `docs/dialect.md` tables, `not-supported.md` and the guide pages of the docs site list what exists now
- [x] Docs site pages brought up to date, limits that no longer hold removed, examples run (owner request 2026-12-25): `../gokotlinDocs/src/content/docs/guide/sequences.mdx`
- [x] Definition of Done (CLAUDE.md) satisfied

## Probes that fail with 0.19.0-alpha (2)
```kotlin
sequence { yield(1); yieldAll(listOf(2, 3)) }.toList()
iterator { yield(1) }.next()
```

## Completion note

2026-12-25. `lower/SequenceScopeLowering.kt` (after the full inliner) turns the block of `sequence { }` into the Go function of its `iter.Seq`: `SequenceScope<T>` is Go's `yield func(T) bool`, every `yield` / `yieldAll` / helper call ends the function when it gives false. Helpers on `SequenceScope` return `bool`, with a result `(R, bool)`, without `ctx`; a block that is a value goes through `rt.SeqOfBlock`. A `catch` around a `yield` is served by `away` / `emit` and a test at the start of the handler. `SequenceScope` is `@RestrictsSuspension`. `iterator { }`, `seq.iterator()` and `asIterable()` stay errors with a message that names the ways out.

Also fixed: a `flow` stopped by `take` / `first` through a `catch` that throws on (`use { emit(x) }`) ended with `RuntimeException: &{0}`; the stop keeps its identity now (`rt/flow.go`, `rt.ToThrowable`).

Goldens: `sequence_builder`, `_helpers`, `_exceptions`, `_use`, `_packages`, `_order`, `_sources`, `_places`, `_catch`, `_errors`, `sequence_iterator_errors` (new), `sequences_unsupported` (messages). `inline_lambda_param_names` got a case: the parameter of a callee's lambda is renamed when it would hide a name of the user's code. Unit tests: `TestSeqOfBlock`, `TestFlowStopThrownOnByACatch` in `rt`. Compared with JVM Kotlin, in dev and prod; differences: `finally` runs on an early stop (documented, ADR-0023) and exception text without the `java.lang.` prefix.

Limits: `yield` in a `finally` is a diagnostic (ADR-0023); a lambda with a `SequenceScope` as a parameter is reported (write it as the receiver); helpers keep the existing limits of overrides (no covariant result). Docs: dialect.md, `guide/sequences.mdx` (three new examples, run), `decisions/sequences.mdx`, `decisions/coroutines.mdx`, `reference/not-supported.md`, `reference/agents.mdx`; Q214 (1) and Q275 updated. The docs site is not published (batch end).

Verification: a full `./gradlew goldenTest` (892 pass, 1 fail: `inline_lambda_param_names`, an unnecessary rename, fixed after it); then 223 related cases again in dev, all pass, and 43 sequence and nullable-type-parameter cases as `--prod`. The full run after the last compiler change is the sentinel's. `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:checkStdlib` pass; `:compiler:frontend-bridge:test` has one failure that is not from here (`ImportDiagnosticsTest`, `onTimeout in a select names onAfter`: `select` has a type parameter since P-541). `rt`: gofmt, go vet, go test pass. Docs examples compiled and run, docs site built into a scratch folder.
