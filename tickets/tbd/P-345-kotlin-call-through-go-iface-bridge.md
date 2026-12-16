# P-345 · A Kotlin call through a Kotlin interface that extends a Go interface skips the Go bridge (MK-34)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark GM-08) |
| Depends on | P-334 |
| Route | major (codegen of interface calls, `rt.TryImpl`) |
| Spec | docs/dialect.md (Calling Go, Kotlin implementing Go interfaces), ADR-0038 and its P-329 amendment |

## Goal
`w.write(p)` on `interface BufWriter : go.io.Writer`, where every implementation is Kotlin, costs no more than a plain Kotlin interface call.

## Scope
- in: since P-334 the call is `rt.Must(w.Write(rt.Bytes(p)))` and each Kotlin implementation's Go `Write` is `rt.TryImpl(func() int { ... })` with a `defer`: two deferred bridges per write in goktmark's renderer (indicative: 7.8 % slower on `_data.md`, 3.5 % on README `-gfm`, busy machine, goktmark GM-08 handoff). Options: give a Kotlin class that implements a Go interface method an unbridged Kotlin method (`write`) next to the Go one (`Write` wraps it) and call that from Kotlin when the static receiver type is a Kotlin interface that declares/extends it; or make `rt.TryImpl` cheaper (no closure). Keep the Go-facing behaviour of P-329 (a thrown `GoError` returns its Go error) and P-334's semantics (an exception from the implementer comes back as the same exception).
- out: Go implementations of the Go interface passed in as the Kotlin interface type (they must keep the bridged call; decide by static type only if that case cannot reach the Kotlin interface type, else keep a type switch / dynamic check and measure).

## Acceptance criteria
- [ ] golden `iface_extends_go_writer` extended / new `iface_go_writer_direct_call`: the Kotlin-to-Kotlin call has no `rt.Must` / `rt.TryImpl` on the path; a Go writer passed as the interface still works.
- [ ] allocs/op equal, and a Go benchmark in the golden or rt shows the call cost; goktmark's `writeBytes` workaround can go (sentinel verifies after a release, bench on an idle machine).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
goktmark README rows MK-08 / MK-34, `docs/handoff/GM-08.md` (steps to switch the 4 sites).
