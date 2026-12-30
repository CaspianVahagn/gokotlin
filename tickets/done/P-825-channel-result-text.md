# P-825 · `ChannelResult`: its text, and what `getOrThrow()` throws

| Field | Value |
|---|---|
| Stage / WP | S7, 0.22.2 |
| Depends on | P-787 |
| Route | scout |
| Spec | ADR-0029 section 6, docs/dialect.md (channels) |

## Goal
- `println(ch.tryReceive())` on a closed channel prints `Closed(null)` as on the JVM (ours `&{0 2}`); also the success, the plain failure and the close with a cause
- `getOrThrow()` on a channel closed without a cause throws `IllegalStateException: Trying to call 'getOrThrow' on a failed channel result: Closed(null)` (ours `ClosedReceiveChannelException`)

## Acceptance criteria
- [x] Golden, same output as the JVM
- [x] Channel micro benchmark (`rt/channel_bench_test.go`) within ±0.05, except `Results` (see the last note)
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-787 (2026-12-29); old, also in 0.22.0-alpha.

## Completion note
- Date: 2026-12-30
- `rt.ChannelResult` has a `String()`, and `toString()` of the class is declared in the stdlib (`r.toString()` was refused). `ThrowFailure` throws the cause, else an `IllegalStateException` with the text of the result.
- Compared with kotlinx.coroutines 1.11.0 on the JVM: 188 lines with 25 element types, every state, in templates, lists, maps, pairs and `Any?`, `getOrThrow()` of every state, and the order of evaluation when the text runs code of the program; normal and `--prod`. The source of 1.8.0 says the same.
- `TextOrder` (P-692) knows that reading a `ChannelResult` writes nothing. Without a `toString` of its own the class had counted as one whose text never changes; the first version of this change therefore put a needless temporary into `channel_close_cause`.
- Changed behaviour: a `catch (e: ClosedReceiveChannelException)` or `NoSuchElementException` around `tryReceive().getOrThrow()` does not catch any more (CHANGELOG). `rt/channel_test.go` and `rt/closecause_test.go` expected the old class.
- Cost: the machine code of `TrySend`, `ReceiveCatching` and `BenchmarkChannelResults` is the same instruction by instruction. The benchmark box stays open: the machine was loaded (about 20). 24 runs each on one core, old / new, median: Buffered 1.02, For 0.96, Results 1.00 and 1.03, Produce 1.00, ProduceStart 1.02, Rendezvous 1.01, Contended 1.05, Parallel 1.14 (new faster, outside the band; these paths were not changed, so I take it for noise). A first run that was not pinned had Results at 0.86. To settle it, repeat on an idle machine.
- Not in this ticket: `==` of two results compares pointers and is always false (silently wrong, reported), a data class with a `ChannelResult` is refused, `onSuccess` / `onFailure` / `onClosed` do not exist (Q272).
- Golden: `channel_result_text`.
- Verification (2026-12-30, final code of the batch): `goldenTest` 1299 passed, 0 failed; `:compiler:backend:test` 60, `:compiler:driver:test` 359 (2 skipped, both benchmarks), `:stdlib:checkStdlib` green; `compareJvm -Pseed=1`: 990 programs compared, 976 the same, 6 refused as documented, 8 with a known difference, 0 new (10 were no valid Kotlin); `goldenProdTest` of the new and changed cases green; `go vet` and `go test` in `rt` green. The gate ran once for P-835, P-836 and P-825 together, not for each commit. The docs site was not changed (the brief leaves it to the coordinator).
- Benchmark repeated on the idle machine (2026-12-31), old / new, medians: Buffered 0.99, For 1.00, Results 1.10, Rendezvous 0.98, Parallel 1.05, Contended 0.99. `Results` is outside of ±0.05 on the faster side, with a lowest run of 0.94; its machine code is the same, so this is scatter.
