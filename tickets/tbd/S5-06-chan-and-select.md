# S5-06 · `Chan<T>` + `select`

| Field | Value |
|---|---|
| Stage / WP | S5.4 (plan) |
| Depends on | S5-05, S3-13 |
| Route | scout |
| Spec | docs/spec/06-go-interop.md#interop-intrinsics-s5-05-s5-06, #stub-mapping (chan types) |

## Goal
Provide `Chan<T>`, `RecvChan<T>`, `SendChan<T>` and a `select {}` DSL lowering to Go channels and select.

## Scope
- in: `Chan<T>(cap)` -> `make(chan T, cap)`; `send` -> `ch <- v`; `receive()` -> `<-ch`; `close()`; `for (x in ch)` -> `for x := range ch`; receive-with-ok variant
- in: `select { onReceive(ch) { v -> }; onSend(ch, v) { }; default { } }` -> `select { case v := <-ch: ...; case ch <- v: ...; default: ... }`
- in: direction-narrowing `Chan<T>` to `RecvChan`/`SendChan` (subtyping)
- out: Kotlin coroutine `Channel` / `produce` (S7); timeouts via `time.After` just use stubs

## Deliverables
- stdlib `Chan` declarations and lowering for send/receive/close/range/select
- `tests/golden/chan_select.kt`, `.out`, `.go`; `tests/golden/chan_basic.kt`, `.out`

## Acceptance criteria
- [ ] Golden `chan_select` passes: producer goroutine, buffered and unbuffered, select with default, send case, closed channel
- [ ] Golden `chan_basic` passes: range over channel, close
- [ ] `go vet` ok and `go run -race` clean for all goroutine-using cases (runner or case flag runs with -race)
- [ ] Output deterministic (cases synchronize, no sleep-based ordering)
- [ ] `./gradlew goldenTest` passes
- [ ] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: select expression value as statement vs expression (S1-02 temporaries); `v -> ...` binding scope per case; nil channel semantics; send on closed channel panics (trace mapping); zero value from closed receive.
- Same `Chan<T>` is used by S5-04 stubs for Go chan types: types must be declared in stdlib before stubs compile.
- Add to docs/dialect.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
