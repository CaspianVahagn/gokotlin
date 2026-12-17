# P-372 · `rt.Must` (a Go `(T, error)` call used as a value) costs 86 and is not inlined (goktmark profile)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368) |
| Depends on | P-368 |
| Route | drone |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 4) |

## Goal
`rt.Must`, `rt.Check` and the other success-path helpers of Go calls are inlined: the check is a compare, the throw is a call that is not part of the inlined body.

## Scope
- in: `rt/gocall.go` (`Must`, `Must2`, `Must3`, `Check`, and any helper of the same shape: `if err != nil { panic(goThrowable(err)) }`): move the throw into a `//go:noinline` function (`throwGo(err)`), so that the helper's cost is under 80.
- out: the error-to-exception conversion itself.

## Current Go
```kotlin
import go.bytes.Buffer
import go.io.Writer
class Upper(val b: Buffer) : Writer { override fun write(p: ByteArray): Int { b.write(p); return p.size } }
```
```go
func (u *Upper) Write_(p []int8) int {
	rt.Must(u.B.Write(rt.Bytes(p)))    // "cannot inline rt.Must[go.shape.int]: function too complex: cost 86 exceeds budget 80"
	return len(p)
}
```
In goktmark `bytesBufferWriter.Write_` (`rt.Must(b.b.Write(rt.Bytes(p)))`) runs for every write of the HTML output.

## Wished Go
`Must` inlined to `v, err := b.Write(p); if err != nil { rt.ThrowGo(err) }` (the `bytes.Buffer.Write` itself stays a call).

## Expected gain
goktmark: `rt.Must[int]` flat 1.3 % of the CPU on both inputs (0.15 s of 11.2 s, 0.09 s of 7.0 s; the call, the dictionary argument and the result copy); expect 1 %. 30 sites in goktmark.

## Acceptance criteria
- [ ] `go build -gcflags=-m=2` over an `rt` consumer: `can inline rt.Must[...]`, `rt.Check`, `rt.Must2`; the escape baseline (`.escape` pins, P-358) unchanged.
- [ ] a Go error still throws the same exception (existing goldens).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
`rt.NotNilPtr` and `rt.Some` are already inlined; `AsOrNil` and `Is` are at cost 81 (P-369).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: `rt.Must`, `Must2`, `Must3`, `Check`, `Rethrow` throw through the `//go:noinline` `rt.throwGo`. `-gcflags=-m=2` over golden `go_must_inlined`: `can inline rt.Must[go.shape.int] with cost 66`, `inlining call to rt.Must[go.shape.int]` x4; `can inline Check with cost 64` in rt. Pinned by `go_must_inlined.escape`.
- Deviations from ticket/spec (+ ADR link): none
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest` 617 passed; `:compiler:backend:test`; `(cd rt && go vet ./... && go test -race ./...)` green. goktmark CPU / allocs measurements need an idle machine: open.
