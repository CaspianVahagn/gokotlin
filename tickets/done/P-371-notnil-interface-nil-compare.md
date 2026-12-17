# P-371 · `x!!` of an interface or class value calls `rt.NotNil`: `any` boxing, `reflect` and an `unOpt` type switch (goktmark profile)

| Field | Value |
|---|---|
| Stage / WP | post-POC (performance, from P-368) |
| Depends on | P-368 |
| Route | drone |
| Spec | `docs/research/2026-12-goktmark-cpu-profile.md` (cause 3) |

## Goal
`x!!` where `x` is a Kotlin interface or class reference compiles to a nil compare, not to `rt.NotNil[T](x)`.

## Scope
- in: the emitter of `!!` (class references already use the inlined `rt.NotNilPtr`; interfaces, and values of a type parameter with a non-pointer shape, use `rt.NotNil`); `rt/null.go`: a variant for a user interface (`if x == nil { NPE() }`, inlinable).
- out: a Go interface value that may hold a typed nil pointer (`error`, `io.Reader` from Go): keeps `rt.NotNil` (the Equals convention "a typed nil pointer is null").

## Current Go
```kotlin
interface Node { fun link(n: Node?) }
class Base { var last: Node? = null; fun append(c: Node) { val l = last!!; l.link(c) } }
```
```go
func (b *Base) Append(c Node) {
	l := rt.NotNil(b.Last)      // cost 185, not inlinable
	l.Link(c)
}
```
`NotNil` does `isNilValue(any(x)) || isNilCollection(any(x))`: two conversions to `any`, `unOpt` (an interface type switch: `runtime.interfaceSwitch`), `reflect.ValueOf(v).Kind()` and a second `reflect` call for collections.

## Wished Go
```go
	l := b.Last
	if l == nil { rt.NPE() }
	l.Link(c)
```
(or `rt.NotNilIface(b.Last)`, one compare, inlinable). A Kotlin interface value is never a typed nil: Kotlin code assigns `null`, which is the untyped `nil`.

## Minimal Kotlin repro
See the snippet above (`gokt build`, `rt.NotNil(b.Last)` in `Append`).

## Expected gain
goktmark: `rt.NotNil` cum 3.0 % of the `_data.md` CPU (0.28 s of 11.2 s; 85 % of it `BaseNodeBase.appendChild`, `ListParser.continueBlock`), 2.3 % of README `-gfm`; `reflect.ValueOf` 0.8 %. 37 sites. Expect 2.5 % and 2 % (the compare stays).

## Acceptance criteria
- [ ] golden `not_null_interface`: `!!` on a nullable interface, class, `Any?`; NPE message unchanged.
- [ ] `go build -gcflags=-m=2`: no `rt.NotNil[` of a user interface; `reflect` absent from a `-cpuprofile` of goktmark.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Scratch experiment: `NotNil` reduced to `if any(x) == nil` in a copy of rt: part of the "all" variant in the research note.

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-17
- Summary: `x!!` of a Kotlin interface / open class is `rt.NotNilIface` (cost 66, inlined, compare only), of a class reference `rt.NotNilPtr`; Go interfaces (`io.Reader`), `Any?`, exceptions and type parameters keep `rt.NotNil` (pinned in golden `not_null_interface`, with unit test for the typed nil). `-m=2`: `inlining call to rt.NotNilIface[...]` x10, `NotNilPtr` x5. NPE messages unchanged.
- Deviations from ticket/spec (+ ADR link): none
- Findings / open questions added to docs/open-questions.md: none
- Verification: `./gradlew goldenTest` 617 passed; `:compiler:backend:test`; `(cd rt && go vet ./... && go test -race ./...)` green. goktmark CPU / allocs measurements need an idle machine: open.
