# P-373 · The `Write(p []byte) (int, error)` bridge of a Kotlin member allocates a closure and calls `recover` per call (goktmark profile)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368; S5-08 bridge) |
| Depends on | P-368 |
| Route | drone |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 5), S5-08 |

## Goal
The Go-facing method that implements a Go interface method (`io.Writer.Write`) around a Kotlin member costs one open-coded `defer`, no closure and no generic dictionary.

## Scope
- in: the bridge emitter (`rt.TryImpl`, `TryImpl2`, `TryImpl3`, `TryImplErr`); `rt/gocall.go` (`caughtGo` as a function that is itself the deferred call).
- out: skipping the bridge for a body that provably cannot throw (needs a throws analysis; separate decision).

## Current Go
```go
func (t *textWriter) Write(p []byte) (int, error) {
	return rt.TryImpl(func() int {          // closure + generic call (cannot inline: "unhandled op DEFER")
		return t.Write_(rt.Int8s(p))
	})
}
// rt.TryImpl: defer caughtGo(&err); return body(), nil      (caughtGo calls recover() on every normal return)
```
Every call through the `io.Writer` interface (`Lines.WriteTo`, `SingleLineValue.WriteTo`, `DefaultDecoder.decodeTo` of goktmark) pays: the closure call, `TryImpl[int]`'s frame and dictionary, the deferred `caughtGo`, `runtime.gorecover`.

## Wished Go
```go
func (t *textWriter) Write(p []byte) (n int, err error) {
	defer rt.CatchGo(&err)                  // the deferred function calls recover itself: open-coded defer
	return t.Write_(rt.Int8s(p)), nil
}
```
(`recover()` only works directly inside the deferred function: `rt.CatchGo` is that function.) Optionally `if r := recover(); r != nil` as the first line so that the normal return does one `gorecover` that returns nil quickly (as today), but without `TryImpl`'s frame.

## Minimal Kotlin repro
```kotlin
import go.bytes.Buffer
import go.io.Writer
class Upper(val b: Buffer) : Writer { override fun write(p: ByteArray): Int { b.write(p); return p.size } }
```

## Expected gain
goktmark: `rt.TryImpl` flat 0.7 % + `caughtGo` / `gorecover` 0.8 % + the closure 0.2 % + `Write` 0.3 % = about 2 % of the `_data.md` CPU (cum 11.7 %, the rest is the `Write_` body that upstream also runs), about 1 % on README `-gfm`. Removing the closure and frame saves roughly half: 1 % / 0.5 %.

## Acceptance criteria
- [ ] goldens of the bridge (S5-08 cases) unchanged in behaviour: a thrown Kotlin exception is the returned error, a `GoError` the Go error it wraps (P-329), EOF handling of `Read`.
- [ ] the bridge has no `func()` literal; `go build -gcflags=-m` shows no escaping closure.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
The remaining cost is the part of the profile that is inherent to a bridge; an owner decision is whether a bridge may be omitted for a member that cannot throw (the research note lists it).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: The Go method of a Kotlin member implementing a Go interface method has named results (`_r1 int, err error`; `_err` when a parameter is named `err`), `defer rt.CatchGo(&err)` and no closure; `rt.TryImpl*` stay in rt for already generated code. Golden `go_bridge_catch` (Writer that throws, Reader with GoError EOF, Closer, RuneReader with two results plus error, parameter named `err`); existing bridge goldens unchanged.
- Deviations from ticket/spec (+ ADR link): none
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest` 617 passed; `:compiler:backend:test`; `(cd rt && go vet ./... && go test -race ./...)` green. goktmark CPU / allocs measurements need an idle machine: open.
