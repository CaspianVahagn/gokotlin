# P-824 · `close()` while a sender waits loses its element

| Field | Value |
|---|---|
| Stage / WP | S7, 0.22.2 |
| Depends on | P-787 |
| Route | major |
| Spec | ADR-0029 section 6, docs/dialect.md (channels) |

## Goal
**Silently wrong.** An element whose `send` waits when the channel is closed is still received, as on the JVM.

```kotlin
val ch = Channel<Int>()
launch { try { ch.send(7); println("sent") } catch (e: ClosedSendChannelException) { println("send threw") } }
delay(50); ch.close(); println("received ${ch.receiveCatching().getOrNull()}") // JVM: received 7, sent. Ours: received null, send threw
```

## Scope
- in: `close()`, `close(cause)`, a rendezvous and a full buffered channel, several waiting senders
- in: a Go `close` makes a waiting send panic, and `Channel` is the bare `chan T` (ADR-0029). If it cannot be done without a cost on the open channel, the way out is documentation: write the options down and ask the owner

## Acceptance criteria
- [ ] Same output as the JVM, or an ADR amendment and an entry in `docs/dialect.md`
- [ ] Channel micro benchmark (`rt/channel_bench_test.go`) within ±0.05
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-787 (2026-12-29); old, also in 0.22.0-alpha.

## Analysis (2026-12-29): the owner decides
Not implemented. The behaviour is documented in `docs/dialect.md`. The JVM (kotlinx.coroutines 1.11.0) delivers the element of every sender that waits when `close()` is called, in order, then the end; `close(cause)` the same:

| Channel | JVM | ours |
|---|---|---|
| rendezvous, 3 senders wait | 0, 1, 2, closed; all sent | closed; three `ClosedSendChannelException` |
| buffer of 2, 2 more senders wait | 0, 1, 2, 3, closed; all sent | 0, 1, closed; two exceptions |

The sender always learns of it (its `send` throws). Only the receiver sees an end that is too early.

**What a correct solution needs.** Go's `close` throws the waiting senders out, so it has to come after they are served: `close()` marks the channel as closing, new sends fail, and whoever finds that no sender waits any more does the Go `close`. All elements go through the Go channel, so the order holds and `asGo()` receivers see everything. The one thing that is missing is the question "does a sender wait on this channel?". Go has no API for it (`len` counts the buffer only).

| Option | Cost | Risk |
|---|---|---|
| **A. Look into Go's channel**: read `hchan.sendq.first` with `unsafe`, as the runtime itself does without the lock (`empty`) | one atomic load for `send` and `tryReceive`, one more when it waits. Operations that need not wait: 0.97 to 1.09. A rendezvous: 1.07 and 1.10 on one thread, 0.94 and 1.02 on 8 | the offset (80 on 64 bit) is private to Go. It is the same in 1.26.0 and 1.27.5; a later Go may move it, and then the read is wrong without a word. Needs a check at the first `close`, with today's behaviour when it fails, and a test for each Go version. The offset for 32 bit is another one |
| **B. Count the waiting senders** in a lock-free table by the address of the channel | operations that need not wait 1.00 to 1.26 (they have the same load as A and no more, so part of it is noise), a rendezvous 1.27 and 1.08 on one thread, 1.00 and 1.01 on 8 | only public API, but more code; a program with more waiting channels than slots needs a second path; a second `close()` beside a late `send` needs a list of all closed channels (the prototype failed there) |
| **C. The same with a map and a lock** | a rendezvous 1.45 on one thread, 1.16 on 8 (one run) | simplest, too slow |
| **D. `Channel` is a struct** around the Go channel | every operation one indirection more | `asGo()` and `asChannel()` are not the identity any more; rejected in ADR-0029 |
| **E. Documentation** (now) | none | the difference stays. Way out: `senders.joinAll(); ch.close()`, or `produce`, which closes after its children |

The costs are medians of prototypes against the code after P-823, from two runs (10 and 16 rounds, alternating) with a load average of 16 to 25 on 16 threads. The rounds of one benchmark differ by up to a factor of 2, so the limit of 0.05 is **not shown to hold for A**: measure it on a quiet machine first. P-823 made a rendezvous 0.76 to 0.92 and the other operations about 0.3 to 0.6 of 0.22.0-alpha, so A is below the last release in every benchmark.

Designs that do not work: `close()` that takes the waiting elements out and keeps them beside the channel (a receiver that runs at that moment gets a later element first, an `asGo()` receiver never gets them); that sends them again (they go to the end of the queue); that lets the thrown-out senders deliver later (nobody knows how many there are, and Go wakes them in any order).

**With A, B or C** a program that closes a channel while a sender waits and never receives again waits for ever, as on the JVM; today the sender gets the exception.

**Prototype of A** (`docs/research/2026-12-p824-close-prototype.patch`, against `rt` after P-823; `closeWaiting` is not wired to `close()`): 200 rounds for each of 12 cases with senders that wait (`testing/synctest`), and random senders, receivers, cancellations and closes at the same time: every element whose `send` returned was received once, in the order of its sender, one `close()` was true, nothing hung. 277,000 rounds on 1, 2 and 16 threads, Go 1.27.5 and 1.26.0. Not covered: `close(cause)`, `-race`, 32 bit. Traps found on the way:
- `tryReceive` has to look at "some channel is closing" *before* it tries the channel, else the last sender may finish the close in between and an ended channel is a failure, not closed.
- A receiver that finds a closing channel empty has to try it again after it has seen the mark, and only then finish the close.
- A raw Go sender (`ch.asGo().send`) that waits does not finish the close, so a raw receiver would wait for ever.
- `-race` reports a `send` beside a `close` as a data race, with the present code too.

Recommendation: E, unless a real program needs it; then A with the check.

## Completion note
2026-12-29. Closed as won't fix: the owner chose option E, documentation. No code changed. Documented in `docs/dialect.md`, ADR-0029, the docs site (coroutines, agent reference) and the won't-fix list in `CHANGELOG.md`; Q1493 closed with it. The prototype of option A stays in `docs/research/2026-12-p824-close-prototype.patch`.
