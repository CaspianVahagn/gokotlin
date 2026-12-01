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
- [x] Golden `chan_select` passes: producer goroutine, buffered and unbuffered, select with default, send case, closed channel
- [x] Golden `chan_basic` passes: range over channel, close
- [x] `go vet` ok and `go run -race` clean for all goroutine-using cases (runner or case flag runs with -race)
- [x] Output deterministic (cases synchronize, no sleep-based ordering)
- [x] `./gradlew goldenTest` passes
- [x] Definition of Done (CLAUDE.md) satisfied: goldens green, `gofmt -l` empty, `go vet` ok, readable Go, `//line` mappings, `docs/dialect.md` updated if user-visible

## Notes
- Pitfalls: select expression value as statement vs expression (S1-02 temporaries); `v -> ...` binding scope per case; nil channel semantics; send on closed channel panics (trace mapping); zero value from closed receive.
- Same `Chan<T>` is used by S5-04 stubs for Go chan types: types must be declared in stdlib before stubs compile.
- Add to docs/dialect.md.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-02
- Summary: `stdlib/src/gokotlin/Chan.kt` (package `kotlin`) declares the marker types `RecvChan<T>`, `SendChan<T>`, `Chan<T> : RecvChan<T>, SendChan<T>` (constructors `make($R)` / `make($R, n)`), the extension operations `send` (a statement), `receive`, `receiveOk` (`rt.RecvOk`, a `Pair<T, Boolean>`), `close`, the `iterator()` that `for (x in ch)` needs, and the `select { }` DSL (`SelectScope.onReceive`, `onReceiveOk`, `onSend`, `default`). `TypeMapper.chanType` maps them to `chan T` / `<-chan T` / `chan<- T` (`isChan` makes a nullable one `nil`); `ForLoopsLowering` turns `for (x in ch)` into the existing `RANGE_KEY` loop (`for x := range ch`); `IrToGo.sendStatement` emits `ch <- v` and `IrToGo.selectStatement` emits the Go `Select` (goast already had `Select`, `CommClause`, `Send`, `<-`): each case lambda's parameters are the `case v := <-ch` variables (an unread one is dropped), the lambda body is the case body in the enclosing function; anything but a `SelectScope` call with a lambda literal, a second `default`, `return@case` before the end of a case, and `send`/`select` as a value are diagnostics. `rt/chan.go` has `RecvOk`. The golden runner got a `<name>.race` marker (`go run -race`, Q150 resolved): `chan_basic`, `chan_select`, `go_block` carry it.
- Deviations from ticket/spec (+ ADR link): the operations are extension functions of the direction type (not members), so `RecvChan` cannot send and only a `SendChan` (or `Chan`) closes, as in Go; `onReceiveOk` and `receiveOk` added for the ticket's "receive-with-ok variant". No ADR (spec table unchanged).
- Findings / open questions added to docs/open-questions.md: Q153 (no `return`/`break` out of a select case; flag instead), Q154 (no variance, markers only); Q150 resolved, Q31 note stays accurate.
- Verification: `./gradlew check :stdlib:checkStdlib` (134 golden cases incl. chan_basic, chan_select, chan_unsupported; all run with `-race` where marked), `(cd rt && gofmt -l . && go vet ./... && go test -race ./...)`, `(cd bind && go vet ./... && go test ./...)`: green.
