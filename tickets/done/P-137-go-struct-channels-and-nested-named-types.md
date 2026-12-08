# P-137 · Channels of Go structs by value and aliased named types in nested positions

| Field | Value |
|---|---|
| Stage / WP | post-POC, split from P-131 |
| Depends on | P-131 |
| Route | scout |
| Spec | docs/open-questions.md (Q441, Q201), ADR-0009 |

## Goal
`time.After(d)` and `Timer.C` / `Ticker.C` are usable with `onReceive`, and a Kotlin-built value of an aliased named Go type (`gin.H`) is converted to the Go type wherever it reaches Go.

## Scope
- in: a channel whose Go element is a struct by value (`<-chan time.Time`) has a Kotlin form that holds the pointer element (`RecvChan<Time>`): the element conversion cannot be a bridge goroutine (`time.After` never closes its channel, so a bridge per call would leak); decide between a lazy receive conversion in the `select` / receive lowering and a typed channel wrapper (Q441). The `@GoNamedType` conversion of `gin.H` in nested positions: an element of a `List<H>` / `Map<String, H>`, a result of a function typed `Any`, a literal passed to a Go `any` parameter (Q201).
- out: per-function annotations

## Acceptance criteria
- [x] e2e with `time.After` in a `select` / `onReceive` and a `Ticker.C`, and `c.xml(200, ...)` of gin with a nested `H`
- [x] ADR-0009 amended, `docs/dialect.md` and docs site `interop/` updated
- [x] Q441 and Q201 set to `resolved` or `drop` with the reason
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: Q441: a receive-only Go channel of a struct by value is the Kotlin type `RecvValChan<T>` (new marker in `stdlib/src/gokotlin/Chan.kt`; stubgen `TypeMapper` emits it and gives the channel an empty conversion token, so `time.After`, `Timer.C`, `Ticker.C` have normal stubs). `RecvValChan<Time>` maps to `<-chan time.Time`; the element is converted at the receive site, no bridge goroutine: `receive()` is `rt.Ptr(<-ch)`, `receiveOk()` is `rt.RecvOkPtr(ch)` (new, tested), `select { onReceive(ch) { t -> } }` is `case _t1 := <-ch:` + `t := &_t1` (`IrToGo.selectClauses`). Q201: `GoCalls.aliasAsAny` (the old `aliasConverted` generalised) converts a value of the `@GoNamedType` alias to the named type wherever it goes where an `Any` is expected (`exprAs`, the values of a `mapOf` literal in `varargHole`), and a read-only `List<H>` / `Map<K, H>` element-wise (`rt.ConvertAll` / new `rt.ConvertValues`, tested). Binding cache `DATA_REVISION` 11. e2e: new `go_time_channels` (`time.After` in a `select`, `receive()`, `receiveOk()`, `Ticker.C`), `gin_sqlite` `GET /todos/:id/xml` with a nested `H` and a `List<H>` (counts the four `<map>` elements). Docs: ADR-0009 amendment, `docs/dialect.md` (channels, stubs/alias), docs site `interop/channels.mdx`, `bindings.mdx` (not published: the sentinel publishes).
- Deviations from ticket/spec (+ ADR link): chose the typed channel marker with a lazy receive conversion (the ticket left the choice open); ADR-0009 amendment (P-137). Not covered, documented: `for (t in ch)` over a `RecvValChan`, a bidirectional / send channel of structs (still reported), a `mapOf(...)` passed directly as the `any` argument (declared type still decides; Q201 text). Channel results are nullable like every Go channel, so the e2e writes `after(d)!!`.
- Findings / open questions added to docs/open-questions.md: none new; Q441 and Q201 resolved (P-137).
- Verification: `(cd bind && go vet ./... && go test ./...)` pass; `(cd rt && gofmt -l . && go vet ./... && go test ./...)` pass; `./gradlew e2eTest` 21 passed (go_time_channels, gin_sqlite new); `./gradlew :compiler:driver:test :compiler:backend:test :cli:test` pass; `./gradlew goldenTest` 354 passed, 5 failed (dead_local_read, nullability, timeout_nested, widen_nullable_primitive_list, debugger_tour: local-variable naming / temporaries of the parallel P-138 lowering work, none involves channels, aliases or `@Throws`).
